package com.maislog.nextpad;

import com.maislog.nextpad.core.config.Settings;
import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.document.Language;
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
     * This computer's NextPad password, once typed this session (forgotten when notes lock). On disk there is
     * only {@link #checkFile}, an encrypted marker that tells whether a typed password is the right one.
     */
    private String devicePassword;
    private final Path checkFile;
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
        this.checkFile = com.maislog.nextpad.core.config.AppPaths.configDir().resolve("password-check.json");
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
    }

    private void unlockWith(Tab tab, LockView view, String password) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isLocked()) {
            return;
        }
        String encrypted = doc.getLockedContent();
        crypto.submit(() -> {
            try {
                SecureNote.Opened opened = SecureNote.open(encrypted, password.toCharArray());
                Platform.runLater(() -> {
                    if (finishUnlock(tab, opened, password)) {
                        unlockOthersWith(password);
                        compareWithDevicePassword(tab, password);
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

    /** Tries this session's passwords on a locked note in the background; quietly leaves it locked if none fits. */
    private void tryRememberedPasswords(Tab tab, LockView view) {
        Document doc = tabPane.getDocument(tab);
        List<String> candidates = List.copyOf(passwords);
        if (doc == null || !doc.isLocked() || candidates.isEmpty()) {
            return;
        }
        String encrypted = doc.getLockedContent();
        view.showBusy();
        crypto.submit(() -> {
            for (String password : candidates) {
                try {
                    SecureNote.Opened opened = SecureNote.open(encrypted, password.toCharArray());
                    Platform.runLater(() -> finishUnlock(tab, opened, password));
                    return;
                } catch (SecureNote.WrongPasswordException e) {
                    // try the next one
                } catch (RuntimeException e) {
                    Platform.runLater(() -> view.showError(e.getMessage()));
                    return;
                }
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
        crypto.submit(() -> {
            int[] count = {0};
            for (Tab tab : locked) {
                try {
                    SecureNote.Opened opened = SecureNote.open(encrypted.get(tab), password.toCharArray());
                    count[0]++;
                    Platform.runLater(() -> finishUnlock(tab, opened, password));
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
     * A note opened with a password other than this computer's NextPad password (an older one, or one from
     * another computer): offers to switch it, so one password opens everything here.
     */
    private void compareWithDevicePassword(Tab tab, String password) {
        if (password.equals(devicePassword)) {
            return;
        }
        if (devicePassword != null) {
            offerSwitch(tab);
            return;
        }
        String check = readCheck();
        if (check == null) {
            return; // no NextPad password on this computer yet: it is chosen the first time a note is protected
        }
        crypto.submit(() -> {
            boolean same = SecureNote.matchesCheck(check, password.toCharArray());
            Platform.runLater(() -> {
                if (same) {
                    devicePassword = password;
                } else {
                    offerSwitch(tab);
                }
            });
        });
    }

    private void offerSwitch(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || doc.isLocked()) {
            return;
        }
        Toast.withAction(stage, "“" + doc.getFileName() + "” uses a different password",
                "Use my NextPad password", () -> switchToDevicePassword(tab));
    }

    /** Re-encrypts an open note with this computer's NextPad password (and saves it, unless it has unsaved changes). */
    private void switchToDevicePassword(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isSecure() || doc.isLocked()) {
            return;
        }
        String password = devicePassword(doc, false);
        if (password == null) {
            return;
        }
        doc.setSecureKey(withWaitCursor(() -> SecureNote.create(password.toCharArray())));
        boolean saved = doc.getFilePath() != null && !doc.isModified() && host.saveTab(tab);
        host.saveSessionNow();
        Toast.success(stage, saved || doc.getFilePath() == null
                ? "“" + doc.getFileName() + "” now uses your NextPad password"
                : "“" + doc.getFileName() + "” uses your NextPad password once you save it");
    }

    /**
     * This computer's NextPad password: known this session, else asked for (and checked), else chosen now.
     * On a computer without one, a password that already opened a note this session becomes it.
     *
     * @param forNewProtection the note is being protected now (the dialogs mention what happens to its file)
     * @return the password, or null if the user cancelled
     */
    private String devicePassword(Document doc, boolean forNewProtection) {
        if (devicePassword != null) {
            return devicePassword;
        }
        String fileNote = forNewProtection && doc.getFilePath() != null
                ? "The file is saved encrypted right away. Other apps won't be able to read it any more." : null;
        String check = readCheck();
        String password;
        if (check != null) {
            password = PasswordPrompts.askPassword(stage, "Enter your NextPad password",
                    "Secure notes on this computer share one password."
                            + (forNewProtection ? " Enter it to protect “" + doc.getFileName() + "”." : "")
                            + (fileNote != null ? "\n\n" + fileNote : ""),
                    forNewProtection ? "Protect" : "OK",
                    typed -> withWaitCursor(() -> SecureNote.matchesCheck(check, typed.toCharArray())));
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
        if (check == null && !writeCheck(password)) {
            return null;
        }
        devicePassword = password;
        remember(password);
        return password;
    }

    /** Settings > Change NextPad password: a new password for this computer, and for every note open now. */
    void changeDevicePassword() {
        String check = readCheck();
        if (check == null) {
            AppDialog.info(stage, "No NextPad password yet",
                    "You choose it the first time you protect a note (File > Protect with Password).");
            return;
        }
        String old = PasswordPrompts.askPassword(stage, "Change your NextPad password", "Enter your current password first.",
                "Next", typed -> withWaitCursor(() -> SecureNote.matchesCheck(check, typed.toCharArray())));
        if (old == null) {
            return;
        }
        String now = PasswordPrompts.choosePassword(stage, "Choose a new NextPad password",
                "Notes open in NextPad switch to it now. Other notes keep the old password until you next open them; "
                        + "NextPad then offers to switch them.", null);
        if (now == null || !writeCheck(now)) {
            return;
        }
        devicePassword = now;
        remember(old); // still opens notes that have the old password, for this session
        remember(now);

        int switched = 0;
        Cursor cursor = stage.getScene().getCursor();
        stage.getScene().setCursor(Cursor.WAIT);
        try {
            for (Tab tab : new ArrayList<>(tabPane.getTabs())) {
                Document doc = tabPane.getDocument(tab);
                if (doc == null || !doc.isSecure()) {
                    continue;
                }
                SecureNote.Key key = SecureNote.create(now.toCharArray());
                if (doc.isLocked()) {
                    try {
                        SecureNote.Opened opened = SecureNote.open(doc.getLockedContent(), old.toCharArray());
                        doc.lock(key.seal(opened.text()));
                    } catch (SecureNote.WrongPasswordException | RuntimeException e) {
                        continue; // a note with yet another password: left as it is
                    }
                } else {
                    doc.setSecureKey(key);
                }
                if (doc.getFilePath() != null && !doc.isModified()) {
                    host.saveTab(tab);
                }
                switched++;
            }
        } finally {
            stage.getScene().setCursor(cursor);
        }
        host.saveSessionNow();
        Toast.success(stage, switched == 0 ? "Your NextPad password is changed"
                : "Password changed. " + (switched == 1 ? "1 open note uses" : switched + " open notes use") + " it now");
    }

    private String readCheck() {
        try {
            return Files.isRegularFile(checkFile) ? Files.readString(checkFile) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean writeCheck(String password) {
        try {
            String check = withWaitCursor(() -> SecureNote.passwordCheck(password.toCharArray()));
            Files.createDirectories(checkFile.getParent());
            Files.writeString(checkFile, check);
            return true;
        } catch (Exception e) {
            AppDialog.error(stage, "Couldn't save your NextPad password", e.getMessage());
            return false;
        }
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
        boolean reused = devicePassword != null;
        String password = devicePassword(doc, true);
        if (password == null) {
            return false;
        }
        // about half a second, on purpose
        SecureNote.Key key = withWaitCursor(() -> SecureNote.create(password.toCharArray()));
        tabPane.setPreview(tab, null); // previews never see a secure note's text
        doc.setSecureKey(key);
        remember(password);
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
        Toast.success(stage, reused ? name + " is protected with your NextPad password" : name + " is protected");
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
