package com.maislog.nextpad;

import com.maislog.nextpad.core.config.AppPaths;
import com.maislog.nextpad.core.config.Settings;
import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.document.Language;
import com.maislog.nextpad.core.security.KeyChain;
import com.maislog.nextpad.core.security.KeyChainFile;
import com.maislog.nextpad.core.security.PasswordTools;
import com.maislog.nextpad.core.security.SecureNote;
import com.maislog.nextpad.ui.dialog.AppDialog;
import com.maislog.nextpad.ui.dialog.Toast;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.secure.LockView;
import com.maislog.nextpad.ui.secure.PasswordPrompts;
import com.maislog.nextpad.ui.statusbar.StatusBar;
import com.maislog.nextpad.ui.tabs.EditorTabPane;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tab;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.input.Clipboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Secure notes: encrypted text notes ({@link SecureNote}) that feel like any other tab.
 * <ul>
 *   <li>A locked note shows a lock screen in its tab; one password unlocks it, and every other locked note
 *       that uses the same password, for the rest of the session.</li>
 *   <li>Any text tab can be protected in place; a new secure note is one menu item away.</li>
 *   <li>Notes lock after some idle minutes and when the window is minimised; they blur while NextPad is not
 *       the active window; copied text is cleared from the clipboard after 30 seconds.</li>
 *   <li>Pasting or typing something that looks like a password in an ordinary note offers to protect it.</li>
 * </ul>
 * The text is only in memory while a note is unlocked. On disk (the file and the session backup) it is
 * always encrypted.
 */
final class SecureNotes {

    /** What the application does for us. */
    interface Host {
        /** Saves a tab to its file (or asks for one). Returns true if saved. */
        boolean saveTab(Tab tab);

        /** A new untitled text tab. */
        Tab newTextTab();

        /** An editor was created for an unlocked note (e.g. to wire up the status bar). */
        void editorReady(CodeEditor editor);

        /** The session and backups should be written now (e.g. to replace a plain-text backup at once). */
        void saveSessionNow();

        /** Something about the active tab changed (locked, unlocked, protected). */
        void activeTabChanged();

        /** Writes settings.json (e.g. after the key chain moved). */
        void saveSettings();
    }

    private static final Duration CLIPBOARD_CLEAR_AFTER = Duration.seconds(30);
    private static final Duration IDLE_CHECK_EVERY = Duration.seconds(1);
    /** The badge counts down for the last seconds before a note locks. */
    private static final int COUNTDOWN_SECONDS = 10;

    private final Stage stage;
    private final EditorTabPane tabPane;
    private final StatusBar statusBar;
    private final Supplier<Settings> settings;
    private final Host host;

    /** Passwords that opened or protected a note this session, most recent first. Forgotten when notes lock. */
    private final List<String> passwords = new ArrayList<>();
    /**
     * This computer's key chain, unlocked with its NextPad password this session (both forgotten when notes lock).
     * It opens notes saved under this password and every earlier one. On disk there is only {@code keychain.json}.
     */
    private KeyChain.Unlocked chain;
    private String devicePassword;
    /** NextPad 0.9's password marker; becomes a key chain the next time the password is used. */
    private final Path legacyCheckFile;
    private boolean warnedUnavailable;
    private boolean warnedUnreadable;
    private boolean pointedOutConflict;
    /** The "create a recovery key" tip comes once per session. */
    private boolean suggestedRecovery;
    private final ExecutorService crypto = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "nextpad-secure-notes");
        thread.setDaemon(true);
        return thread;
    });
    /** Wrong passwords per tab, so the lock screen can slow down repeated guessing. */
    private final Map<Tab, Integer> failures = new WeakHashMap<>();
    /** Where the caret and scroll were when a note was locked, to put them back when it unlocks. */
    private final Map<Tab, double[]> viewMemory = new WeakHashMap<>();
    /** Tabs already offered "protect this note", so the offer comes once. */
    private final Set<Tab> offered = Collections.newSetFromMap(new WeakHashMap<>());

    private long lastActivity = System.currentTimeMillis();
    private PauseTransition clipboardTimer;
    private String clipboardSecret;

    SecureNotes(Stage stage, EditorTabPane tabPane, StatusBar statusBar, Supplier<Settings> settings, Host host) {
        this.stage = stage;
        this.tabPane = tabPane;
        this.statusBar = statusBar;
        this.settings = settings;
        this.host = host;
        this.legacyCheckFile = AppPaths.configDir().resolve("password-check.json");
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, old, now) -> refreshStatus());
    }

    /** Hooks into the window: idle and minimise locking, privacy blur, copy and paste. Call once it has a scene. */
    void install(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKeyPressed);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> lastActivity = System.currentTimeMillis());
        scene.addEventFilter(ScrollEvent.SCROLL, e -> lastActivity = System.currentTimeMillis());

        Timeline idleCheck = new Timeline(new KeyFrame(IDLE_CHECK_EVERY, e -> lockIfIdle()));
        idleCheck.setCycleCount(Timeline.INDEFINITE);
        idleCheck.play();

        stage.iconifiedProperty().addListener((obs, was, minimised) -> {
            if (minimised && settings.get().secureLockSeconds() > 0) {
                lockAll(false);
            }
        });
        stage.focusedProperty().addListener((obs, was, focused) -> refreshBlur());
    }

    // ------------------------------------------------------------------ opening

    /**
     * A tab for a secure note read from a file or a backup (the document is locked). If a password from
     * this session opens it, it unlocks by itself.
     */
    Tab openLocked(Document doc) {
        LockView view = lockView(doc);
        Tab tab = tabPane.createLockedTab(doc, view);
        wireLockView(tab, view);
        refreshStatus();
        tryRememberedPasswords(tab, view);
        return tab;
    }

    private LockView lockView(Document doc) {
        String subtitle = "Encrypted note";
        Path path = doc.getFilePath();
        if (path != null) {
            try {
                subtitle += " · edited " + ago(Files.getLastModifiedTime(path).toMillis());
            } catch (Exception ignored) {
                // no date then
            }
        }
        if (doc.isModified()) {
            subtitle += " · unsaved changes";
        }
        return new LockView(doc.getFileName(), subtitle);
    }

    private void wireLockView(Tab tab, LockView view) {
        view.setOnUnlock(password -> unlockWith(tab, view, password));
        view.setOnRecovery(() -> unlockWithRecovery(tab));
    }

    private void unlockWith(Tab tab, LockView view, String password) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isLocked()) {
            return;
        }
        String encrypted = doc.getLockedContent();
        KeyChain.Unlocked known = chain;
        KeyChain stored = known == null ? readChain() : null;
        crypto.submit(() -> {
            try {
                // The key chain first: it also opens notes saved under an earlier NextPad password.
                KeyChain.Unlocked unlocked = known;
                if (unlocked == null && stored != null) {
                    try {
                        unlocked = stored.unlock(password.toCharArray());
                    } catch (SecureNote.WrongPasswordException e) {
                        // not this computer's password: maybe the note's own
                    }
                }
                SecureNote.Opened opened = unlocked != null ? SecureNote.open(encrypted, unlocked) : null;
                if (opened == null) {
                    opened = SecureNote.open(encrypted, password.toCharArray());
                }
                KeyChain.Unlocked fresh = known == null ? unlocked : null;
                SecureNote.Opened result = opened;
                Platform.runLater(() -> {
                    if (fresh != null && chain == null) {
                        useChain(fresh, password);
                    }
                    if (finishUnlock(tab, result, password)) {
                        unlockOthersWith(password);
                        afterUnlock(tab, result, password);
                    }
                });
            } catch (SecureNote.WrongPasswordException e) {
                Platform.runLater(() -> {
                    int count = failures.merge(tab, 1, Integer::sum);
                    view.showWrongPassword(count);
                });
            } catch (RuntimeException e) {
                Platform.runLater(() -> view.showError(e.getMessage()));
            }
        });
    }

    /**
     * Tries the unlocked key chain and this session's passwords on a locked note in the background; quietly leaves
     * it locked if none fits.
     */
    private void tryRememberedPasswords(Tab tab, LockView view) {
        Document doc = tabPane.getDocument(tab);
        List<String> candidates = List.copyOf(passwords);
        KeyChain.Unlocked unlocked = chain;
        if (doc == null || !doc.isLocked() || (candidates.isEmpty() && unlocked == null)) {
            return;
        }
        String encrypted = doc.getLockedContent();
        view.showBusy();
        crypto.submit(() -> {
            try {
                SecureNote.Opened opened = unlocked != null ? SecureNote.open(encrypted, unlocked) : null;
                if (opened != null) {
                    Platform.runLater(() -> {
                        if (finishUnlock(tab, opened, null)) {
                            afterUnlock(tab, opened, null);
                        }
                    });
                    return;
                }
                for (String password : candidates) {
                    try {
                        SecureNote.Opened withPassword = SecureNote.open(encrypted, password.toCharArray());
                        Platform.runLater(() -> {
                            if (finishUnlock(tab, withPassword, password)) {
                                afterUnlock(tab, withPassword, password);
                            }
                        });
                        return;
                    } catch (SecureNote.WrongPasswordException e) {
                        // try the next one
                    }
                }
            } catch (RuntimeException e) {
                Platform.runLater(() -> view.showError(e.getMessage()));
                return;
            }
            Platform.runLater(() -> view.showError(""));
        });
    }

    /** One password, every note: after a note unlocks, other locked notes with the same password follow. */
    private void unlockOthersWith(String password) {
        List<Tab> locked = new ArrayList<>();
        for (Tab tab : tabPane.getTabs()) {
            Document doc = tabPane.getDocument(tab);
            if (doc != null && doc.isLocked()) {
                locked.add(tab);
            }
        }
        if (locked.isEmpty()) {
            return;
        }
        Map<Tab, String> encrypted = new HashMap<>();
        for (Tab tab : locked) {
            encrypted.put(tab, tabPane.getDocument(tab).getLockedContent());
        }
        KeyChain.Unlocked unlocked = chain;
        crypto.submit(() -> {
            int[] count = {0};
            for (Tab tab : locked) {
                try {
                    SecureNote.Opened opened = unlocked != null ? SecureNote.open(encrypted.get(tab), unlocked) : null;
                    if (opened == null) {
                        if (password == null) {
                            continue;
                        }
                        opened = SecureNote.open(encrypted.get(tab), password.toCharArray());
                    }
                    count[0]++;
                    SecureNote.Opened result = opened;
                    Platform.runLater(() -> {
                        if (finishUnlock(tab, result, password)) {
                            afterUnlock(tab, result, password);
                        }
                    });
                } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                    // stays locked: another password, or damaged
                }
            }
            if (count[0] > 0) {
                Platform.runLater(() -> Toast.success(stage, count[0] == 1
                        ? "Also unlocked 1 other note with the same password"
                        : "Also unlocked " + count[0] + " other notes with the same password"));
            }
        });
    }

    /** Shows the unlocked text. Returns false if the tab is gone or was unlocked meanwhile. */
    private boolean finishUnlock(Tab tab, SecureNote.Opened opened, String password) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isLocked() || !tabPane.getTabs().contains(tab)) {
            return false;
        }
        doc.setLineEnding(Document.LineEnding.detectFromContent(opened.text()));
        doc.unlock(opened.key(), opened.text());
        CodeEditor editor = tabPane.showUnlocked(tab);
        double[] view = viewMemory.remove(tab);
        if (view != null) {
            editor.moveTo(Math.max(0, Math.min((int) view[0], editor.getLength())));
            Platform.runLater(() -> Platform.runLater(() -> editor.scrollToLine(view[1])));
        }
        failures.remove(tab);
        remember(password);
        host.editorReady(editor);
        lastActivity = System.currentTimeMillis();
        refreshBlur();
        refreshStatus();
        if (tabPane.getSelectionModel().getSelectedItem() == tab) {
            host.activeTabChanged();
        }
        return true;
    }

    /**
     * After a note unlocked: if it uses an earlier NextPad password (or this computer's password in the older format),
     * it moves to the current password in memory and is written that way on its next save, so viewing a note never
     * changes its file. A note with another password (e.g. from another computer) gets an offer to switch.
     *
     * @param password the password that opened it, or null if the key chain did
     */
    private void afterUnlock(Tab tab, SecureNote.Opened opened, String password) {
        if (chain != null) {
            settleWithChain(tab, opened, password);
            return;
        }
        if (password == null) {
            return;
        }
        KeyChain stored = readChain();
        String check = stored == null ? readLegacyCheck() : null;
        if (stored == null && check == null) {
            return; // no NextPad password on this computer yet: it is chosen the first time a note is protected
        }
        crypto.submit(() -> {
            KeyChain.Unlocked unlocked = null;
            if (stored != null) {
                try {
                    unlocked = stored.unlock(password.toCharArray());
                } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                    // another password than this computer's
                }
            } else if (SecureNote.matchesCheck(check, password.toCharArray())) {
                unlocked = KeyChain.create(password.toCharArray()); // NextPad 0.9's password check becomes a key chain
            }
            KeyChain.Unlocked result = unlocked;
            Platform.runLater(() -> {
                if (result == null) {
                    offerSwitch(tab);
                    return;
                }
                if (chain == null) {
                    if (stored == null && !saveChain(result.chain(), true)) {
                        return;
                    }
                    useChain(result, password);
                }
                settleWithChain(tab, opened, password);
            });
        });
    }

    private void settleWithChain(Tab tab, SecureNote.Opened opened, String password) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isSecure() || doc.isLocked() || doc.getSecureKey() == null
                || doc.getSecureKey().isCurrentFor(chain)) {
            return;
        }
        boolean earlierPassword = opened.keyId() != null && chain.chain().knows(opened.keyId());
        if (earlierPassword || (password != null && password.equals(devicePassword))) {
            doc.setSecureKey(chain.rewrap(doc.getSecureKey())); // written with the current password on the next save
        } else {
            offerSwitch(tab);
        }
    }

    private void offerSwitch(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || doc.isLocked()) {
            return;
        }
        Toast.withAction(stage, "“" + doc.getFileName() + "” uses a different password",
                "Use my NextPad password", () -> switchToDevicePassword(tab));
    }

    /** Moves an open note to this computer's NextPad password (and saves it, unless it has unsaved changes). */
    private void switchToDevicePassword(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isSecure() || doc.isLocked()) {
            return;
        }
        KeyChain.Unlocked unlocked = deviceChain(doc, false);
        if (unlocked == null || doc.getSecureKey() == null) {
            return;
        }
        doc.setSecureKey(unlocked.rewrap(doc.getSecureKey()));
        boolean saved = doc.getFilePath() != null && !doc.isModified() && host.saveTab(tab);
        host.saveSessionNow();
        Toast.success(stage, saved || doc.getFilePath() == null
                ? "“" + doc.getFileName() + "” now uses your NextPad password"
                : "“" + doc.getFileName() + "” uses your NextPad password once you save it");
    }

    /**
     * This computer's key chain, unlocked: known this session, else its password is asked for, else (no NextPad
     * password here yet) one is chosen now. On a computer without one, a password that already opened a note this
     * session becomes it.
     *
     * @param forNewProtection the note is being protected now (the dialogs mention what happens to its file)
     * @return the unlocked key chain, or null if the user cancelled or the key chain isn't available
     */
    private KeyChain.Unlocked deviceChain(Document doc, boolean forNewProtection) {
        if (chain != null) {
            return chain;
        }
        KeyChainFile file = chainFile();
        if (!file.folderAvailable() && !isDefaultLocation()) {
            AppDialog.error(stage, "Your key chain folder isn't available",
                    "NextPad keeps your key chain in " + file.folder() + ", which can't be found (an unplugged drive, "
                            + "or a sync app that isn't running?).\n\nConnect it and try again, or choose another "
                            + "location in Settings.");
            return null;
        }
        KeyChain stored;
        try {
            stored = file.read();
        } catch (Exception e) {
            AppDialog.error(stage, "Your key chain can't be read", e.getMessage() + "\n\nIt was left as it is ("
                    + file.path() + "). The previous version is kept next to it as keychain.json.bak.");
            return null;
        }
        String fileNote = forNewProtection && doc.getFilePath() != null
                ? "The file is saved encrypted right away. Other apps won't be able to read it any more." : null;
        String check = stored == null ? readLegacyCheck() : null;
        KeyChain.Unlocked[] result = {null};
        String password;
        if (stored != null || check != null) {
            password = PasswordPrompts.askPassword(stage, "Enter your NextPad password",
                    "Secure notes on this computer share one password."
                            + (forNewProtection ? " Enter it to protect “" + doc.getFileName() + "”." : "")
                            + (fileNote != null ? "\n\n" + fileNote : ""),
                    forNewProtection ? "Protect" : "OK",
                    typed -> withWaitCursor(() -> {
                        if (stored == null) {
                            return SecureNote.matchesCheck(check, typed.toCharArray());
                        }
                        try {
                            result[0] = stored.unlock(typed.toCharArray());
                            return true;
                        } catch (SecureNote.WrongPasswordException e) {
                            return false;
                        }
                    }));
        } else if (!passwords.isEmpty()) {
            password = passwords.get(0); // the password that opened a note here becomes this computer's password
            Toast.info(stage, "The password you unlocked with is now your NextPad password on this computer");
        } else {
            password = PasswordPrompts.choosePassword(stage, "Choose your NextPad password",
                    "One password for every secure note on this computer. It also opens them on any other computer.",
                    fileNote);
        }
        if (password == null) {
            return null;
        }
        if (stored == null) {
            // A new key chain: for a new password, or NextPad 0.9's password check moving to a key chain.
            result[0] = withWaitCursor(() -> KeyChain.create(password.toCharArray()));
            if (!saveChain(result[0].chain(), true)) {
                return null;
            }
        }
        useChain(result[0], password);
        return chain;
    }

    /** Settings > Change NextPad password: a new password; every earlier one stays in the key chain. */
    void changeDevicePassword() {
        KeyChainFile file = chainFile();
        if (!file.folderAvailable() && !isDefaultLocation()) {
            AppDialog.error(stage, "Your key chain folder isn't available",
                    "NextPad keeps your key chain in " + file.folder() + ", which can't be found. Connect it and try again.");
            return;
        }
        KeyChain stored;
        try {
            stored = file.read();
        } catch (Exception e) {
            AppDialog.error(stage, "Your key chain can't be read", e.getMessage());
            return;
        }
        String check = stored == null ? readLegacyCheck() : null;
        if (stored == null && check == null) {
            AppDialog.info(stage, "No NextPad password yet",
                    "You choose it the first time you protect a note (File > Protect with Password).");
            return;
        }
        KeyChain.Unlocked[] current = {null};
        String old = PasswordPrompts.askPassword(stage, "Change your NextPad password", "Enter your current password first.",
                "Next", typed -> withWaitCursor(() -> {
                    if (stored == null) {
                        return SecureNote.matchesCheck(check, typed.toCharArray());
                    }
                    try {
                        current[0] = stored.unlock(typed.toCharArray());
                        return true;
                    } catch (SecureNote.WrongPasswordException e) {
                        return false;
                    }
                }));
        if (old == null) {
            return;
        }
        boolean hasRecovery = stored != null && stored.hasRecovery();
        String now = PasswordPrompts.choosePassword(stage, "Choose a new NextPad password",
                "Your notes keep working: NextPad keeps your earlier passwords' keys in its key chain, so the new "
                        + "password opens every note. Each note switches to it the next time it is saved.", null,
                hasRecovery ? "If you forget it, your recovery key opens your notes and lets you choose a new one." : null);
        if (now == null) {
            return;
        }
        KeyChain.Unlocked next = withWaitCursor(() -> {
            KeyChain.Unlocked from = current[0] != null ? current[0] : KeyChain.create(old.toCharArray());
            return from.changePassword(now.toCharArray());
        });
        if (!saveChain(next.chain(), stored == null)) {
            return;
        }
        useChain(next, now);
        remember(old); // notes from before key chains still open with it, for this session

        int switched = moveOpenNotesTo(next, old);
        host.saveSessionNow(); // backups of unsaved notes are rewritten with the new password too
        Toast.success(stage, switched == 0 ? "Your NextPad password is changed"
                : "Password changed. " + (switched == 1 ? "1 open note uses" : switched + " open notes use") + " it now");
    }

    /**
     * Moves every open note to the key chain as it is now (new password, new or removed recovery key): open notes get
     * the new key slots, locked ones are opened (through the chain, or with {@code oldPassword}) and sealed again.
     * Notes without unsaved changes are saved right away. Returns how many notes moved.
     */
    private int moveOpenNotesTo(KeyChain.Unlocked next, String oldPassword) {
        int switched = 0;
        Cursor cursor = stage.getScene().getCursor();
        stage.getScene().setCursor(Cursor.WAIT);
        try {
            for (Tab tab : new ArrayList<>(tabPane.getTabs())) {
                Document doc = tabPane.getDocument(tab);
                if (doc == null || !doc.isSecure()) {
                    continue;
                }
                if (doc.isLocked()) {
                    try {
                        SecureNote.Opened opened = SecureNote.open(doc.getLockedContent(), next);
                        if (opened == null && oldPassword != null) {
                            opened = SecureNote.open(doc.getLockedContent(), oldPassword.toCharArray());
                        }
                        if (opened == null) {
                            continue; // a note with another password: left as it is
                        }
                        doc.lock(next.rewrap(opened.key()).seal(opened.text()));
                    } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                        continue; // a note with yet another password: left as it is
                    }
                } else if (doc.getSecureKey() != null) {
                    doc.setSecureKey(next.rewrap(doc.getSecureKey()));
                }
                if (doc.getFilePath() != null && !doc.isModified()) {
                    host.saveTab(tab);
                }
                switched++;
            }
        } finally {
            stage.getScene().setCursor(cursor);
        }
        return switched;
    }

    // ------------------------------------------------------------------ recovery key

    /** Whether the key chain has a recovery key: null if there's no NextPad password here yet, else its date or "". */
    String recoveryStatus() {
        try {
            KeyChain stored = chain != null ? chain.chain() : chainFile().read();
            if (stored == null) {
                return null;
            }
            return stored.hasRecovery() ? (stored.recoveryCreated() != null ? stored.recoveryCreated() : "?") : "";
        } catch (Exception e) {
            return null;
        }
    }

    /** Settings > Recovery key > Create: a new key, shown once; open notes get it now, the others on their next save. */
    void createRecoveryKey() {
        KeyChain.Unlocked unlocked = deviceChain(null, false);
        if (unlocked == null) {
            return;
        }
        if (unlocked.chain().hasRecovery()) {
            String choice = AppDialog.show(stage, AppDialog.Kind.WARNING, null, "Create a new recovery key?",
                    "Your current recovery key stops opening a note once the note is saved again. Copies saved "
                            + "before that keep opening with it, so keep the old key until you no longer need them.",
                    List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                            new AppDialog.Choice("create", "Create New Key", AppDialog.ButtonStyle.PRIMARY)),
                    "create", "cancel");
            if (!"create".equals(choice)) {
                return;
            }
        }
        KeyChain.NewRecoveryKey created = withWaitCursor(unlocked::createRecoveryKey);
        if (!saveChain(created.chain().chain(), false)) {
            return;
        }
        useChain(created.chain(), devicePassword);
        boolean stored = PasswordPrompts.showNewRecoveryKey(stage, created.text(),
                () -> copySecret(created.text()), () -> saveRecoveryKeyToFile(created.text()));
        moveOpenNotesTo(chain, null);
        host.saveSessionNow();
        Toast.success(stage, stored ? "Recovery key created. Open notes have it now; others get it when next saved"
                : "Recovery key created. If you didn't store it, create a new one in Settings");
    }

    /** Settings > Recovery key > Remove: notes lose the recovery slot when they are next saved. */
    void removeRecoveryKey() {
        String choice = AppDialog.show(stage, AppDialog.Kind.WARNING, null, "Remove your recovery key?",
                "Without it, a forgotten NextPad password can't be reset, and notes can't be opened without their "
                        + "password. Notes lose the recovery key when they are next saved; copies saved before keep it.",
                List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("remove", "Remove", AppDialog.ButtonStyle.DANGER)),
                "cancel", "cancel");
        if (!"remove".equals(choice)) {
            return;
        }
        KeyChain.Unlocked unlocked = deviceChain(null, false);
        if (unlocked == null) {
            return;
        }
        KeyChain.Unlocked next = unlocked.removeRecoveryKey();
        if (!saveChain(next.chain(), false)) {
            return;
        }
        useChain(next, devicePassword);
        moveOpenNotesTo(chain, null);
        host.saveSessionNow();
        Toast.success(stage, "Recovery key removed");
    }

    /** Settings > Forgot your password: the recovery key unlocks the key chain, then a new password is chosen. */
    void resetPasswordWithRecovery() {
        KeyChain stored;
        try {
            stored = chainFile().read();
        } catch (Exception e) {
            AppDialog.error(stage, "Your key chain can't be read", e.getMessage());
            return;
        }
        if (stored == null || !stored.hasRecovery()) {
            AppDialog.info(stage, "No recovery key", "No recovery key is set up on this computer, so the password can't be reset.");
            return;
        }
        KeyChain.Unlocked[] recovered = {null};
        String key = PasswordPrompts.askRecoveryKey(stage, "Reset your NextPad password",
                "Type your recovery key. Case, spaces and dashes don't matter.", "Next",
                typed -> withWaitCursor(() -> {
                    try {
                        recovered[0] = stored.unlockWithRecovery(typed);
                        return true;
                    } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                        return false;
                    }
                }));
        if (key == null || recovered[0] == null) {
            return;
        }
        chain = recovered[0];
        devicePassword = null;
        unlockOthersWith(null);
        chooseNewPasswordAfterRecovery();
    }

    /** After the recovery key unlocked the key chain: a new NextPad password, keeping every earlier one. */
    private void chooseNewPasswordAfterRecovery() {
        String now = PasswordPrompts.choosePassword(stage, "Choose a new NextPad password",
                "Your recovery key opened your key chain. The new password opens every note, also those saved under "
                        + "your old password.", null, "Your recovery key keeps working with the new password.");
        if (now == null) {
            Toast.info(stage, "Your notes open for now. Set a new password in Settings");
            return;
        }
        KeyChain.Unlocked next = withWaitCursor(() -> chain.changePassword(now.toCharArray()));
        if (!saveChain(next.chain(), false)) {
            return;
        }
        useChain(next, now);
        moveOpenNotesTo(next, null);
        host.saveSessionNow();
        Toast.success(stage, "Your new NextPad password is set");
    }

    /** Lock screen > Use your recovery key: opens the note (and, with this computer's key, the key chain). */
    private void unlockWithRecovery(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isLocked()) {
            return;
        }
        String encrypted = doc.getLockedContent();
        KeyChain stored = chain == null ? readChain() : null;
        SecureNote.Opened[] opened = {null};
        KeyChain.Unlocked[] recovered = {null};
        String key = PasswordPrompts.askRecoveryKey(stage, "Open “" + doc.getFileName() + "” with your recovery key",
                "Type the recovery key you stored when you created it. Case, spaces and dashes don't matter.", "Open",
                typed -> withWaitCursor(() -> {
                    try {
                        if (stored != null && stored.hasRecovery()) {
                            try {
                                recovered[0] = stored.unlockWithRecovery(typed);
                                opened[0] = SecureNote.open(encrypted, recovered[0]);
                            } catch (SecureNote.WrongPasswordException e) {
                                // another computer's recovery key, maybe: try the note itself
                            }
                        }
                        if (opened[0] == null) {
                            opened[0] = SecureNote.openWithRecovery(encrypted, typed);
                        }
                        return opened[0] != null;
                    } catch (RuntimeException e) {
                        return false;
                    }
                }));
        if (key == null || opened[0] == null || !finishUnlock(tab, opened[0], null)) {
            return;
        }
        if (recovered[0] != null && chain == null) {
            chain = recovered[0];
            devicePassword = null;
            unlockOthersWith(null);
            afterUnlock(tab, opened[0], null);
            chooseNewPasswordAfterRecovery();
        } else if (chain != null) {
            afterUnlock(tab, opened[0], null);
        } else {
            offerSwitch(tab);
        }
    }

    /** Puts a secret on the clipboard; it is cleared after 30 seconds, as text copied from a secure note. */
    private void copySecret(String text) {
        javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
        afterCopy(null);
    }

    private boolean saveRecoveryKeyToFile(String key) {
        javafx.stage.FileChooser chooser = new javafx.stage.FileChooser();
        chooser.setTitle("Save your recovery key");
        chooser.setInitialFileName("NextPad recovery key.txt");
        java.io.File file = chooser.showSaveDialog(stage);
        if (file == null) {
            return false;
        }
        try {
            Files.writeString(file.toPath(), "NextPad recovery key\n\n    " + key + "\n\nCreated "
                    + java.time.LocalDate.now() + ". It opens your NextPad secure notes on any computer and resets a "
                    + "forgotten NextPad password.\nKeep it safe and away from your notes (print it, or move it into a "
                    + "password manager and delete this file).\n");
            return true;
        } catch (Exception e) {
            AppDialog.error(stage, "Couldn't save your recovery key", e.getMessage());
            return false;
        }
    }

    /** The unlocked key chain and its password are this session's (forgotten when notes lock). */
    private void useChain(KeyChain.Unlocked unlocked, String password) {
        chain = unlocked;
        devicePassword = password;
        remember(password);
    }

    // ------------------------------------------------------------------ the key chain file

    private boolean isDefaultLocation() {
        String folder = settings.get().keyChainFolder;
        return folder == null || folder.isBlank();
    }

    /** Where the key chain is: the settings folder, or the folder chosen in Settings. */
    KeyChainFile chainFile() {
        return new KeyChainFile(isDefaultLocation() ? AppPaths.configDir() : Path.of(settings.get().keyChainFolder));
    }

    /**
     * The key chain, or null (none yet, or it can't be read: then NextPad says so once and falls back to asking for
     * passwords; it never replaces or recreates the file).
     */
    private KeyChain readChain() {
        KeyChainFile file = chainFile();
        if (!file.folderAvailable()) {
            if (!isDefaultLocation() && !warnedUnavailable) {
                warnedUnavailable = true;
                Toast.info(stage, "Your key chain folder isn't available: " + file.folder());
            }
            return null;
        }
        try {
            KeyChain stored = file.read();
            List<Path> copies = file.conflictCopies();
            if (stored != null && !copies.isEmpty() && !pointedOutConflict) {
                pointedOutConflict = true;
                Toast.info(stage, "A sync app left a copy of your key chain: " + copies.get(0).getFileName()
                        + ". NextPad uses keychain.json.");
            }
            return stored;
        } catch (Exception e) {
            if (!warnedUnreadable) {
                warnedUnreadable = true;
                AppDialog.warning(stage, "Your key chain can't be read", e.getMessage() + "\n\nNotes will ask for their "
                        + "password instead. The file was left as it is: " + file.path());
            }
            return null;
        }
    }

    /**
     * Writes the key chain. {@code fromLegacy}: it replaces NextPad 0.9's password check, which is removed once the
     * key chain is safely written.
     */
    private boolean saveChain(KeyChain keyChain, boolean fromLegacy) {
        KeyChainFile file = chainFile();
        try {
            if (isDefaultLocation()) {
                Files.createDirectories(file.folder()); // the settings folder; a chosen folder is never created
            }
            file.write(keyChain);
            if (fromLegacy) {
                Files.deleteIfExists(legacyCheckFile);
            }
            return true;
        } catch (Exception e) {
            AppDialog.error(stage, "Couldn't save your key chain", e.getMessage());
            return false;
        }
    }

    /** NextPad 0.9's encrypted password marker, or null. Replaced by the key chain the next time the password is used. */
    private String readLegacyCheck() {
        try {
            return Files.isRegularFile(legacyCheckFile) ? Files.readString(legacyCheckFile) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Settings > Key chain location: moves the key chain to another folder (null: back to the settings folder). It is
     * copied, checked and only then removed from the old place. If the new place already has one, the user chooses.
     */
    void moveKeyChain(Path folder) {
        KeyChainFile from = chainFile();
        Path target = folder == null ? AppPaths.configDir() : folder.toAbsolutePath().normalize();
        if (target.equals(from.folder())) {
            return;
        }
        try {
            if (folder == null) {
                Files.createDirectories(target);
            }
        } catch (Exception e) {
            AppDialog.error(stage, "Couldn't move your key chain", e.getMessage());
            return;
        }
        KeyChainFile to = new KeyChainFile(target);
        boolean useTheirs = false;
        boolean replace = false;
        if (to.exists() && from.exists()) {
            String choice = AppDialog.show(stage, AppDialog.Kind.WARNING, null, "There is already a key chain there",
                    to.path() + " already exists, e.g. from another computer.\n\n"
                            + "Use it: NextPad switches to that key chain and its password. Yours stays where it is.\n"
                            + "Replace it: yours is moved there, and that one is kept as keychain.json.bak.",
                    List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                            new AppDialog.Choice("replace", "Replace It", AppDialog.ButtonStyle.DANGER),
                            new AppDialog.Choice("use", "Use It", AppDialog.ButtonStyle.PRIMARY)),
                    "use", "cancel");
            if ("cancel".equals(choice)) {
                return;
            }
            useTheirs = "use".equals(choice);
            replace = "replace".equals(choice);
        }
        if (from.exists() && !useTheirs) {
            try {
                from.moveTo(target, replace);
            } catch (Exception e) {
                AppDialog.error(stage, "Couldn't move your key chain", e.getMessage() + "\n\nIt stays in " + from.folder() + ".");
                return;
            }
        }
        settings.get().keyChainFolder = folder == null ? null : target.toString();
        host.saveSettings();
        warnedUnavailable = false;
        warnedUnreadable = false;
        pointedOutConflict = false;
        if (useTheirs) {
            chain = null; // that key chain has its own password, asked for when it is next needed
            devicePassword = null;
        }
        Toast.success(stage, useTheirs ? "NextPad now uses the key chain in " + target
                : from.exists() || to.exists() ? "Your key chain is now in " + target : "Your key chain will be kept in " + target);
    }

    private <T> T withWaitCursor(Supplier<T> work) {
        Cursor cursor = stage.getScene().getCursor();
        stage.getScene().setCursor(Cursor.WAIT);
        try {
            return work.get();
        } finally {
            stage.getScene().setCursor(cursor);
        }
    }

    private void remember(String password) {
        if (password == null) {
            return;
        }
        passwords.remove(password);
        passwords.add(0, password);
    }

    // ------------------------------------------------------------------ locking

    /** Locks one open note: its text and key leave memory; unsaved changes are kept, encrypted. */
    void lock(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isSecure() || doc.isLocked()) {
            return;
        }
        CodeEditor editor = tabPane.getEditor(tab);
        if (editor != null) {
            viewMemory.put(tab, new double[]{editor.getCaretPosition(), editor.getScene() != null ? editor.topLine() : 0});
        }
        doc.lock(doc.getFileContent());
        LockView view = lockView(doc);
        wireLockView(tab, view);
        tabPane.showLocked(tab, view);
        refreshStatus();
        if (tabPane.getSelectionModel().getSelectedItem() == tab) {
            host.activeTabChanged();
        }
    }

    /** Locks every open note and forgets this session's passwords. */
    void lockAll(boolean fromUser) {
        int count = 0;
        for (Tab tab : new ArrayList<>(tabPane.getTabs())) {
            Document doc = tabPane.getDocument(tab);
            if (doc != null && doc.isSecure() && !doc.isLocked()) {
                lock(tab);
                count++;
            }
        }
        passwords.clear();
        chain = null;
        devicePassword = null;
        clearClipboardIfOurs();
        if (fromUser) {
            Toast.success(stage, count == 0 ? "No open secure notes to lock"
                    : count == 1 ? "Locked 1 secure note" : "Locked " + count + " secure notes");
        }
    }

    private boolean anyUnlocked() {
        for (Tab tab : tabPane.getTabs()) {
            Document doc = tabPane.getDocument(tab);
            if (doc != null && doc.isSecure() && !doc.isLocked()) {
                return true;
            }
        }
        return false;
    }

    /** Runs every second: locks after the idle time, and keeps the badge's countdown current. */
    private void lockIfIdle() {
        int seconds = settings.get().secureLockSeconds();
        if (seconds > 0 && anyUnlocked() && System.currentTimeMillis() - lastActivity >= seconds * 1000L) {
            lockAll(false);
        }
        refreshStatus();
    }

    /** "30 s", "2 min". */
    static String duration(int seconds) {
        return seconds < 60 ? seconds + " s" : (seconds / 60) + " min";
    }

    // ------------------------------------------------------------------ protecting

    /** File > New Secure Note: a new tab, protected right away (closed again if the user cancels). */
    void newSecureNote() {
        Tab tab = host.newTextTab();
        if (tab != null && !protect(tab)) {
            tabPane.closeTab(tab);
        }
    }

    /**
     * Protects a text tab with a password: this session's password if there is one, else a new one. A saved
     * file is rewritten encrypted at once. Returns true if the note is now protected.
     */
    boolean protect(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null) {
            return false;
        }
        if (tabPane.isDrawingTab(tab)) {
            AppDialog.info(stage, "Drawings can't be protected",
                    "Secure notes are text notes. Copy what you need into a text tab and protect that.");
            return false;
        }
        if (doc.isSecure()) {
            Toast.info(stage, "“" + doc.getFileName() + "” is already protected");
            return true;
        }
        tabPane.getSelectionModel().select(tab);
        boolean reused = chain != null;
        KeyChain.Unlocked unlocked = deviceChain(doc, true);
        if (unlocked == null) {
            return false;
        }
        tabPane.setPreview(tab, null); // previews never see a secure note's text
        doc.setSecureKey(unlocked.newNoteKey());
        tabPane.refreshAllTabTitles();

        boolean saved = doc.getFilePath() == null || host.saveTab(tab);
        host.saveSessionNow(); // replaces a plain-text backup of this tab right away
        refreshBlur();
        refreshStatus();
        host.activeTabChanged();
        if (!saved) {
            return true; // the save showed its own error; the note is protected in NextPad all the same
        }
        String name = "“" + doc.getFileName() + "”";
        if (!chain.chain().hasRecovery() && !suggestedRecovery) {
            suggestedRecovery = true;
            Toast.withAction(stage, name + " is protected. A recovery key helps if you forget your password",
                    "Create Recovery Key", this::createRecoveryKey);
        } else {
            Toast.success(stage, reused ? name + " is protected with your NextPad password" : name + " is protected");
        }
        return true;
    }

    /** Removes the password from an open note, after asking for it once more. */
    void unprotect(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isSecure()) {
            return;
        }
        if (doc.isLocked()) {
            Toast.info(stage, "Unlock the note first");
            return;
        }
        tabPane.getSelectionModel().select(tab);
        String encrypted = doc.getFileContent();
        String password = PasswordPrompts.askPassword(stage, "Remove the password from “" + doc.getFileName() + "”?",
                doc.getFilePath() != null
                        ? "The file is saved as plain text again: anyone who can open it can read it."
                        : "The note becomes an ordinary note again.",
                "Remove Password", typed -> {
                    try {
                        SecureNote.open(encrypted, typed.toCharArray());
                        return true;
                    } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                        return false;
                    }
                });
        if (password == null) {
            return;
        }
        doc.setSecureKey(null);
        tabPane.refreshAllTabTitles();
        if (doc.getFilePath() != null) {
            host.saveTab(tab);
        }
        host.saveSessionNow();
        refreshBlur();
        refreshStatus();
        host.activeTabChanged();
        Toast.success(stage, "“" + doc.getFileName() + "” is no longer protected");
    }

    /** The secure-note items of a tab's right-click menu. */
    List<MenuItem> tabMenuItems(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || tabPane.isDrawingTab(tab)) {
            return List.of();
        }
        if (!doc.isSecure()) {
            return List.of(menuItem("Protect with Password...", () -> protect(tab)));
        }
        if (doc.isLocked()) {
            return List.of();
        }
        return List.of(menuItem("Lock Now", () -> lock(tab)),
                menuItem("Remove Password...", () -> unprotect(tab)));
    }

    private static MenuItem menuItem(String text, Runnable action) {
        MenuItem item = new MenuItem(text);
        item.setOnAction(e -> action.run());
        return item;
    }

    // ------------------------------------------------------------------ privacy: blur, clipboard, status

    private final GaussianBlur blur = new GaussianBlur(16);

    /** Open notes blur while NextPad isn't the active window (screen sharing, someone walking by). */
    private void refreshBlur() {
        boolean hide = !stage.isFocused();
        for (Tab tab : tabPane.getTabs()) {
            Document doc = tabPane.getDocument(tab);
            CodeEditor editor = tabPane.getEditor(tab);
            if (editor == null) {
                continue;
            }
            boolean secret = doc != null && doc.isSecure() && !doc.isLocked();
            editor.setEffect(secret && hide ? blur : null);
        }
    }

    /** Runs a copy or cut from a secure note; what it copies leaves the clipboard after 30 seconds. */
    void guardCopy(Runnable copy) {
        String before = clipboardText();
        copy.run();
        afterCopy(before);
    }

    private static String clipboardText() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        return clipboard.hasString() ? clipboard.getString() : null;
    }

    /**
     * Text copied from a secure note leaves the clipboard after 30 seconds (if it is still there).
     * {@code before} is what the clipboard held before: if nothing new was copied (e.g. nothing was
     * selected), the clipboard is left alone.
     */
    private void afterCopy(String before) {
        String copied = clipboardText();
        if (copied == null || copied.isEmpty() || (copied.equals(before) && !copied.equals(clipboardSecret))) {
            return;
        }
        clipboardSecret = copied;
        if (clipboardTimer != null) {
            clipboardTimer.stop();
        }
        clipboardTimer = new PauseTransition(CLIPBOARD_CLEAR_AFTER);
        clipboardTimer.setOnFinished(e -> clearClipboardIfOurs());
        clipboardTimer.play();
        Toast.info(stage, "Copied. The clipboard clears in 30 seconds");
    }

    /** Clears the clipboard if it still holds what was copied from a secure note. Also called when quitting. */
    void clearClipboardIfOurs() {
        if (clipboardSecret == null) {
            return;
        }
        Clipboard clipboard = Clipboard.getSystemClipboard();
        if (clipboard.hasString() && clipboardSecret.equals(clipboard.getString())) {
            clipboard.clear();
        }
        clipboardSecret = null;
        if (clipboardTimer != null) {
            clipboardTimer.stop();
            clipboardTimer = null;
        }
    }

    /** Whether the active tab is an open secure note. */
    boolean isActiveSecure() {
        Document doc = tabPane.getActiveDocument();
        return doc != null && doc.isSecure() && !doc.isLocked();
    }

    /** The gold "Encrypted" badge in the status bar while an open secure note is active. */
    void refreshStatus() {
        if (isActiveSecure()) {
            int seconds = settings.get().secureLockSeconds();
            long left = seconds - (System.currentTimeMillis() - lastActivity) / 1000;
            String text;
            if (seconds == 0) {
                text = "Encrypted";
            } else if (left <= COUNTDOWN_SECONDS && seconds > COUNTDOWN_SECONDS) {
                text = "Encrypted · locking in " + Math.max(1, left) + " s";
            } else {
                text = "Encrypted · locks after " + duration(seconds) + " idle";
            }
            statusBar.showSecure(text, "Click to lock all secure notes now (Ctrl+Shift+L)", () -> lockAll(true));
        } else {
            statusBar.hideSecure();
        }
    }

    private static final KeyCombination COPY = KeyCombination.valueOf("Shortcut+C");
    private static final KeyCombination CUT = KeyCombination.valueOf("Shortcut+X");
    private static final KeyCombination COPY_INSERT = KeyCombination.valueOf("Ctrl+Insert");
    private static final KeyCombination CUT_DELETE = KeyCombination.valueOf("Shift+Delete");
    private static final KeyCombination PASTE = KeyCombination.valueOf("Shortcut+V");
    private static final KeyCombination PASTE_INSERT = KeyCombination.valueOf("Shift+Insert");

    private void onKeyPressed(KeyEvent e) {
        lastActivity = System.currentTimeMillis();
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null || !editor.isFocused()) {
            return;
        }
        if (isActiveSecure()) {
            if (COPY.match(e) || CUT.match(e) || COPY_INSERT.match(e) || CUT_DELETE.match(e)) {
                String before = clipboardText();
                Platform.runLater(() -> afterCopy(before)); // after the editor has copied
            }
            return;
        }
        // Ordinary note: pasting a secret, or finishing a line with one, offers to protect the note.
        String text = null;
        if (PASTE.match(e) || PASTE_INSERT.match(e)) {
            Clipboard clipboard = Clipboard.getSystemClipboard();
            text = clipboard.hasString() ? clipboard.getString() : null;
        } else if (e.getCode() == KeyCode.ENTER && !e.isShortcutDown()) {
            text = editor.getParagraph(editor.getCurrentParagraph()).getText();
        }
        if (text != null) {
            offerProtection(tabPane.getSelectionModel().getSelectedItem(), text);
        }
    }

    /** Offered once per tab, for plain-text notes only (code is full of "password = ..." lines). */
    void offerProtection(Tab tab, String text) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || doc.isSecure() || doc.getLanguage() != Language.PLAIN_TEXT || offered.contains(tab)
                || !PasswordTools.looksLikeSecret(text)) {
            return;
        }
        offered.add(tab);
        Toast.withAction(stage, "This looks like a password or key", "Protect note", () -> protect(tab));
    }

    /** Tools > Insert Strong Password: 20 random characters at the cursor. */
    void insertStrongPassword() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            AppDialog.info(stage, "Passwords go into a text tab",
                    "Open or create a text tab, then press Ctrl+Shift+K to insert a strong password.");
            return;
        }
        editor.replaceSelection(PasswordTools.generatePassword(20));
        editor.requestFocus();
        Tab tab = tabPane.getSelectionModel().getSelectedItem();
        Document doc = tabPane.getDocument(tab);
        if (doc != null && !doc.isSecure() && !offered.contains(tab)) {
            offered.add(tab);
            Toast.withAction(stage, "Inserted a strong password", "Protect note", () -> protect(tab));
        } else {
            Toast.success(stage, "Inserted a strong password");
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String ago(long millis) {
        long minutes = (System.currentTimeMillis() - millis) / 60_000;
        if (minutes < 1) {
            return "just now";
        } else if (minutes < 60) {
            return minutes == 1 ? "1 minute ago" : minutes + " minutes ago";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours == 1 ? "1 hour ago" : hours + " hours ago";
        }
        long days = hours / 24;
        if (days < 30) {
            return days == 1 ? "yesterday" : days + " days ago";
        }
        return java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
                .format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()));
    }
}
