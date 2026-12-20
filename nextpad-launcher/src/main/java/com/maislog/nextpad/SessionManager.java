package com.maislog.nextpad;

import com.maislog.nextpad.core.config.AppPaths;
import com.maislog.nextpad.core.config.RecentFiles;
import com.maislog.nextpad.core.config.SessionState;
import com.maislog.nextpad.core.config.SessionState.TabState;
import com.maislog.nextpad.core.config.Settings;
import com.maislog.nextpad.core.config.StateStore;
import com.maislog.nextpad.core.config.TabRetention;
import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.ui.dialog.Toast;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.tabs.EditorTabPane;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Tab;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers NextPad between runs, in the settings folder ({@link AppPaths}):
 * <ul>
 *   <li>the window and every open tab, with where you were in it (caret, scroll, preview, zoom);</li>
 *   <li>unsaved text, backed up every few seconds, so quitting never asks "save?" and a crash loses
 *       at most a few seconds ("hot exit", like Notepad++'s session snapshot);</li>
 *   <li>recent files, recently closed tabs (Ctrl+Shift+T), the last folder;</li>
 *   <li>auto-close of tabs nobody has looked at for a while (a setting, off by default).</li>
 * </ul>
 */
final class SessionManager {

    /** What the application does for us: creating tabs the way it always does. */
    interface Host {
        /** Opens a file in a tab (drawing or text) without adding it to Recent Files; null if it failed. */
        Tab openFileTab(File file);

        /** A tab with unsaved content from a backup: untitled ({@code path == null}) or a file with changes. */
        Tab openRestoredTab(Path path, String name, String content, Document.LineEnding lineEnding, boolean drawing);
    }

    private static final int RECENT_FILES_MAX = 10;
    private static final int RECENTLY_CLOSED_MAX = 30;
    private static final Duration AUTOSAVE_EVERY = Duration.seconds(5);
    private static final Duration AUTO_CLOSE_CHECK_EVERY = Duration.hours(1);

    private final Stage stage;
    private final EditorTabPane tabPane;
    private final Host host;
    private final StateStore store;
    private final Settings settings;
    private final SessionState session;
    private final RecentFiles recentFiles;
    private final RecentFiles recentlyClosed;

    /** Backup file name of each tab with unsaved content, and the content it holds (by reference). */
    private final Map<Tab, String> backupNames = new HashMap<>();
    private final Map<Tab, String> backedUpContent = new HashMap<>();
    /**
     * How each backup was encrypted: the note's key, {@link #LOCKED} for a locked note (its encrypted content is the
     * backup), or absent for plain text. A different key (protected, unprotected, or a new NextPad password) rewrites
     * the backup at once, even if the text is the same.
     */
    private final Map<Tab, Object> backedUpKey = new HashMap<>();
    private static final Object LOCKED = new Object();
    /** Where each editor was scrolled when it was last on screen (hidden editors can't be measured). */
    private final Map<Tab, Double> scrollMemory = new HashMap<>();
    /** Scroll positions to apply when a restored tab is first shown. */
    private final Map<Tab, Double> pendingScroll = new HashMap<>();
    private String lastSessionJson;

    SessionManager(Stage stage, EditorTabPane tabPane, Host host) {
        this.stage = stage;
        this.tabPane = tabPane;
        this.host = host;
        this.store = new StateStore(AppPaths.configDir());
        boolean firstRun = !store.exists();
        this.settings = store.loadSettings();
        this.session = store.loadSession();
        if (firstRun) {
            migrateFromPreferences();
        }
        this.recentFiles = toRecent(session.recentFiles, RECENT_FILES_MAX);
        this.recentlyClosed = toRecent(session.recentlyClosed, RECENTLY_CLOSED_MAX);

        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            CodeEditor oldEditor = oldTab == null ? null : tabPane.getEditor(oldTab);
            if (oldEditor != null && oldEditor.getScene() != null) {
                scrollMemory.put(oldTab, oldEditor.topLine());
            }
            Double scroll = newTab == null ? null : pendingScroll.remove(newTab);
            CodeEditor newEditor = newTab == null ? null : tabPane.getEditor(newTab);
            if (scroll != null && newEditor != null) {
                Platform.runLater(() -> Platform.runLater(() -> newEditor.scrollToLine(scroll))); // after layout
            }
        });
        tabPane.setOnTabClosed(this::rememberClosed);
    }

    // ------------------------------------------------------------------ accessors

    Settings settings() {
        return settings;
    }

    SessionState session() {
        return session;
    }

    RecentFiles recentFiles() {
        return recentFiles;
    }

    Path settingsFolder() {
        return store.dir();
    }

    void saveSettings() {
        try {
            store.saveSettings(settings);
        } catch (IOException e) {
            System.err.println("Couldn't save settings: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ startup

    /** Puts the window where it was, if that place is still on a screen. Call before showing it. */
    void restoreWindow() {
        SessionState.WindowState w = session.window;
        if (w == null || w.width < 200 || w.height < 150) {
            return;
        }
        Rectangle2D bounds = new Rectangle2D(w.x, w.y, w.width, w.height);
        if (Screen.getScreensForRectangle(bounds).isEmpty()) {
            return; // e.g. the monitor it was on is gone
        }
        stage.setX(w.x);
        stage.setY(w.y);
        stage.setWidth(w.width);
        stage.setHeight(w.height);
        stage.setMaximized(w.maximized);
    }

    /** Reopens last session's tabs. Returns true if any tab was opened. */
    boolean restoreTabs() {
        List<Tab> restored = new ArrayList<>();
        List<TabState> states = new ArrayList<>();
        int missing = 0;
        for (TabState state : session.tabs) {
            Tab tab = restoreTab(state);
            if (tab != null) {
                restored.add(tab);
                states.add(state);
            } else if (state.path != null && state.backup == null) {
                missing++;
            }
        }
        for (int i = 0; i < restored.size(); i++) {
            pendingScroll.put(restored.get(i), states.get(i).scrollLine);
        }
        int selected = session.selectedTab;
        if (selected >= 0 && selected < session.tabs.size()) {
            Tab tab = restored.isEmpty() ? null : restored.get(Math.min(selectedRestoredIndex(selected), restored.size() - 1));
            if (tab != null) {
                tabPane.getSelectionModel().select(tab);
            }
        }
        Tab current = tabPane.getSelectionModel().getSelectedItem();
        Double scroll = current == null ? null : pendingScroll.remove(current);
        CodeEditor editor = current == null ? null : tabPane.getEditor(current);
        if (scroll != null && editor != null) {
            Platform.runLater(() -> Platform.runLater(() -> editor.scrollToLine(scroll)));
        }
        if (missing > 0) {
            int count = missing;
            Platform.runLater(() -> Toast.info(stage, count == 1
                    ? "1 file from last time was moved or deleted"
                    : count + " files from last time were moved or deleted"));
        }
        return !restored.isEmpty();
    }

    private int selectedRestoredIndex(int selectedInSession) {
        // Tabs that could not be restored shift the index; count the ones before it that came back.
        int index = 0;
        for (int i = 0; i < selectedInSession && i < session.tabs.size(); i++) {
            TabState s = session.tabs.get(i);
            boolean cameBack = s.backup != null ? store.readBackup(s.backup) != null
                    : s.path != null && Files.isRegularFile(Path.of(s.path));
            if (cameBack) {
                index++;
            }
        }
        return index;
    }

    private Tab restoreTab(TabState state) {
        String content = state.backup != null ? store.readBackup(state.backup) : null;
        boolean drawing = "drawing".equals(state.kind);
        Tab tab;
        if (content != null) {
            Document.LineEnding lineEnding = "CRLF".equals(state.lineEnding) ? Document.LineEnding.CRLF : Document.LineEnding.LF;
            tab = host.openRestoredTab(state.path == null ? null : Path.of(state.path), state.name, content, lineEnding, drawing);
            if (tab != null) {
                backupNames.put(tab, state.backup);
            }
        } else if (state.path != null && Files.isRegularFile(Path.of(state.path))) {
            tab = host.openFileTab(new File(state.path));
        } else {
            return null;
        }
        if (tab == null) {
            return null;
        }
        applyViewState(tab, state);
        return tab;
    }

    /** Caret, zoom, preview, pin and view time of a restored (or re-opened) tab. */
    private void applyViewState(Tab tab, TabState state) {
        tabPane.setLastViewed(tab, state.lastViewed);
        if (state.pinned) {
            tabPane.setPinned(tab, true);
        }
        CodeEditor editor = tabPane.getEditor(tab);
        if (editor == null) {
            return;
        }
        if (state.fontSize > 0) {
            editor.setFontSize(state.fontSize);
        }
        editor.moveTo(Math.max(0, Math.min(state.caret, editor.getLength())));
        EditorTabPane.PreviewKind preview = null;
        try {
            preview = state.preview == null ? null : EditorTabPane.PreviewKind.valueOf(state.preview);
        } catch (IllegalArgumentException ignored) {
            // unknown preview kind from a newer version
        }
        if (tabPane.getSelectionModel().getSelectedItem() == tab) {
            tabPane.setPreview(tab, preview);
        }
    }

    /** Runs the autosave and the auto-close check in the background from now on. */
    void startBackgroundWork() {
        Timeline autosave = new Timeline(new KeyFrame(AUTOSAVE_EVERY, e -> saveQuietly()));
        autosave.setCycleCount(Timeline.INDEFINITE);
        autosave.play();
        Timeline autoClose = new Timeline(new KeyFrame(AUTO_CLOSE_CHECK_EVERY, e -> autoCloseUnusedTabs()));
        autoClose.setCycleCount(Timeline.INDEFINITE);
        autoClose.play();
        Platform.runLater(this::autoCloseUnusedTabs); // once at startup, after the window is up
    }

    // ------------------------------------------------------------------ saving

    /**
     * Saves everything for next time: backups of unsaved text, then the session. Returns false if
     * that failed, in which case the caller should fall back to asking about unsaved tabs.
     */
    boolean saveNow() {
        try {
            List<TabState> tabs = new ArrayList<>();
            List<String> liveBackups = new ArrayList<>();
            for (Tab tab : tabPane.getTabs()) {
                TabState state = captureTab(tab, liveBackups);
                if (state != null) {
                    tabs.add(state);
                }
            }
            session.tabs = tabs;
            Tab selected = tabPane.getSelectionModel().getSelectedItem();
            session.selectedTab = selected == null ? -1 : indexAmongSaved(selected);
            session.recentFiles = toStrings(recentFiles);
            session.recentlyClosed = toStrings(recentlyClosed);
            session.window = captureWindow();

            String json = StateStore.toJson(session);
            if (!json.equals(lastSessionJson)) {
                store.saveSession(session);
                lastSessionJson = json;
            }
            store.deleteBackupsExcept(liveBackups);
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("Couldn't save the session: " + e.getMessage());
            return false;
        }
    }

    private void saveQuietly() {
        saveNow();
    }

    private int indexAmongSaved(Tab selected) {
        int index = 0;
        for (Tab tab : tabPane.getTabs()) {
            if (tab == selected) {
                return index;
            }
            if (isWorthKeeping(tab)) {
                index++;
            }
        }
        return -1;
    }

    /** An empty, unchanged untitled tab is not worth bringing back. */
    private boolean isWorthKeeping(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        return doc != null && (doc.getFilePath() != null || !doc.getContent().isEmpty() || doc.isSecure());
    }

    private TabState captureTab(Tab tab, List<String> liveBackups) throws IOException {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !isWorthKeeping(tab)) {
            return null;
        }
        TabState state = new TabState();
        state.path = doc.getFilePath() == null ? null : doc.getFilePath().toAbsolutePath().normalize().toString();
        state.name = doc.getFilePath() == null ? doc.getFileName() : null;
        state.kind = tabPane.isDrawingTab(tab) ? "drawing" : "text";
        state.lineEnding = doc.getLineEnding() == Document.LineEnding.CRLF ? "CRLF" : null;
        state.lastViewed = tabPane.getLastViewed(tab);
        state.pinned = tabPane.isPinned(tab);

        // Unsaved text (or an untitled tab) goes to a backup, written only when it changed.
        // A secure note's backup is the encrypted note, never its text.
        if (doc.isModified() || doc.getFilePath() == null) {
            String content = doc.isLocked() ? doc.getLockedContent() : doc.getContent();
            boolean encrypted = doc.isSecure();
            Object key = !encrypted ? null : doc.isLocked() ? LOCKED : doc.getSecureKey();
            String name = backupNames.get(tab);
            if (name == null || backedUpContent.get(tab) != content || backedUpKey.get(tab) != key) {
                name = store.writeBackup(name, encrypted ? doc.getFileContent() : content);
                backupNames.put(tab, name);
                backedUpContent.put(tab, content);
                if (key != null) {
                    backedUpKey.put(tab, key);
                } else {
                    backedUpKey.remove(tab);
                }
            }
            state.backup = name;
            liveBackups.add(name);
        } else {
            backupNames.remove(tab);
            backedUpContent.remove(tab);
            backedUpKey.remove(tab);
        }

        CodeEditor editor = tabPane.getEditor(tab);
        if (editor != null) {
            state.caret = editor.getCaretPosition();
            boolean onScreen = tabPane.getSelectionModel().getSelectedItem() == tab && editor.getScene() != null;
            state.scrollLine = onScreen ? editor.topLine()
                    : pendingScroll.getOrDefault(tab, scrollMemory.getOrDefault(tab, 0.0));
            state.fontSize = editor.getFontSize() != 14.0 ? editor.getFontSize() : 0;
            EditorTabPane.PreviewKind preview = tabPane.getPreviewKind(tab);
            state.preview = preview == null ? null : preview.name();
        }
        return state;
    }

    private SessionState.WindowState captureWindow() {
        SessionState.WindowState w = session.window != null ? session.window : new SessionState.WindowState();
        w.maximized = stage.isMaximized();
        if (!stage.isMaximized() && !stage.isIconified()) { // keep the normal size while maximized
            w.x = stage.getX();
            w.y = stage.getY();
            w.width = stage.getWidth();
            w.height = stage.getHeight();
        }
        return w;
    }

    // ------------------------------------------------------------------ recently closed, auto-close

    private void rememberClosed(Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc != null && doc.getFilePath() != null) {
            recentlyClosed.add(doc.getFilePath());
        }
        backupNames.remove(tab);
        backedUpContent.remove(tab);
        backedUpKey.remove(tab);
        scrollMemory.remove(tab);
        pendingScroll.remove(tab);
    }

    /** File > Reopen Closed Tab (Ctrl+Shift+T): the most recently closed file that still exists. */
    boolean reopenClosedTab() {
        for (Path path : new ArrayList<>(recentlyClosed.list())) {
            recentlyClosed.remove(path);
            if (Files.isRegularFile(path)) {
                host.openFileTab(path.toFile());
                return true;
            }
        }
        return false;
    }

    /** Closes saved tabs nobody has looked at for the configured number of days, with an Undo toast. */
    void autoCloseUnusedTabs() {
        if (!settings.autoCloseUnusedTabs) {
            return;
        }
        List<TabRetention.Candidate<Tab>> candidates = new ArrayList<>();
        Tab selected = tabPane.getSelectionModel().getSelectedItem();
        for (Tab tab : tabPane.getTabs()) {
            Document doc = tabPane.getDocument(tab);
            if (doc != null) {
                candidates.add(new TabRetention.Candidate<>(tab, doc.getFilePath() != null, doc.isModified(),
                        tabPane.isPinned(tab), tab == selected, tabPane.getLastViewed(tab)));
            }
        }
        List<Tab> close = TabRetention.tabsToClose(candidates, System.currentTimeMillis(), settings.autoCloseDays());
        if (close.isEmpty()) {
            return;
        }
        List<TabState> undo = new ArrayList<>();
        for (Tab tab : close) {
            try {
                TabState state = captureTab(tab, new ArrayList<>());
                if (state != null && tabPane.closeTab(tab)) {
                    undo.add(state);
                }
            } catch (IOException ignored) {
                // leave it open
            }
        }
        if (undo.isEmpty()) {
            return;
        }
        int days = settings.autoCloseDays();
        String message = (undo.size() == 1 ? "Closed 1 tab" : "Closed " + undo.size() + " tabs")
                + " you hadn't opened in " + days + (days == 1 ? " day" : " days");
        Toast.withAction(stage, message, "Undo", () -> {
            Tab keepSelected = tabPane.getSelectionModel().getSelectedItem();
            for (TabState state : undo) {
                if (state.path != null) {
                    recentlyClosed.remove(Path.of(state.path));
                }
                state.lastViewed = System.currentTimeMillis(); // just brought back: counts as looked at
                restoreTab(state);
            }
            if (keepSelected != null) {
                tabPane.getSelectionModel().select(keepSelected);
            }
        });
    }

    // ------------------------------------------------------------------ helpers

    private static RecentFiles toRecent(List<String> paths, int capacity) {
        RecentFiles recent = new RecentFiles(capacity);
        if (paths != null) {
            for (int i = paths.size() - 1; i >= 0; i--) { // oldest first, so the newest ends on top
                try {
                    recent.add(Path.of(paths.get(i)));
                } catch (RuntimeException ignored) {
                    // not a path on this system
                }
            }
        }
        return recent;
    }

    private static List<String> toStrings(RecentFiles recent) {
        List<String> out = new ArrayList<>();
        for (Path path : recent.list()) {
            out.add(path.toString());
        }
        return out;
    }

    /** First run of this version: bring over what older versions kept in Java preferences. */
    private void migrateFromPreferences() {
        try {
            java.util.prefs.Preferences prefs = java.util.prefs.Preferences.userNodeForPackage(NextPadApplication.class);
            settings.showAllCharacters = prefs.getBoolean("view.showAllCharacters", false);
            for (Path path : RecentFiles.decode(prefs.get("files.recent", null), RECENT_FILES_MAX).list()) {
                session.recentFiles.add(path.toString());
            }
            session.lastFolder = prefs.get("files.lastFolder", null);
            session.updateLastCheck = prefs.getLong("update.lastCheck", 0);
            session.updateSkipVersion = prefs.get("update.skipVersion", null);
            String selected = prefs.get("session.selected", null);
            for (Path path : RecentFiles.decode(prefs.get("session.files", null), Integer.MAX_VALUE).list()) {
                TabState tab = new TabState();
                tab.path = path.toString();
                if (tab.path.equals(selected)) {
                    session.selectedTab = session.tabs.size();
                }
                session.tabs.add(tab);
            }
            store.saveSettings(settings);
            store.saveSession(session);
        } catch (Exception e) {
            System.err.println("Couldn't bring over old preferences: " + e.getMessage());
        }
    }
}
