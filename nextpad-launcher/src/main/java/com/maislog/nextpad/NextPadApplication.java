package com.maislog.nextpad;

import com.maislog.nextpad.core.config.Settings;
import com.maislog.nextpad.core.importer.NotepadPlusPlusSession;
import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.drawing.DrawingData;
import com.maislog.nextpad.core.security.SecureNote;
import com.maislog.nextpad.core.tab.TabManager;
import com.maislog.nextpad.core.tools.CronExplainer;
import com.maislog.nextpad.core.update.UpdateChecker;
import com.maislog.nextpad.core.update.Version;
import com.maislog.nextpad.core.tools.JwtDecoder;
import com.maislog.nextpad.plugin.loader.PluginLoader;
import com.maislog.nextpad.ui.drawing.DrawingPane;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.dialog.AppDialog;
import com.maislog.nextpad.ui.dialog.Toast;
import com.maislog.nextpad.ui.search.FindBar;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import com.maislog.nextpad.ui.menu.AppMenuBar;
import com.maislog.nextpad.ui.statusbar.StatusBar;
import com.maislog.nextpad.ui.tabs.EditorTabPane;
import com.maislog.nextpad.ui.annotate.ScreenAnnotator;
import com.maislog.nextpad.ui.toolbar.AppToolBar;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Main NextPad application.
 */
public class NextPadApplication extends Application {
    private static final String APP_TITLE = "NextPad";
    private static final int DEFAULT_WIDTH = 1200;
    private static final int DEFAULT_HEIGHT = 800;

    private TabManager tabManager;
    private EditorTabPane tabPane;
    private StatusBar statusBar;
    private AppMenuBar menuBar;
    private AppToolBar toolBar;
    private ScreenAnnotator screenAnnotator;
    private Stage primaryStage;
    private PluginLoader pluginLoader;
    private FindBar findBar;
    private int untitledCounter = 0;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;
        this.screenAnnotator = new ScreenAnnotator(primaryStage);

        // Initialize core components
        tabManager = new TabManager();
        pluginLoader = new PluginLoader();

        // Initialize UI components
        menuBar = new AppMenuBar();
        toolBar = new AppToolBar();
        tabPane = new EditorTabPane(tabManager);
        tabPane.setLinkOpener(this::openPreviewLink);
        statusBar = new StatusBar();
        findBar = new FindBar(() -> tabPane.getActiveEditor());
        tabPane.setCloseGuard(this::confirmClose);

        // Settings, last session, recent files (see SessionManager)
        sessionManager = new SessionManager(primaryStage, tabPane, new SessionManager.Host() {
            @Override
            public javafx.scene.control.Tab openFileTab(File file) {
                return openPath(file, false);
            }

            @Override
            public javafx.scene.control.Tab openRestoredTab(Path path, String name, String content,
                                                            Document.LineEnding lineEnding, boolean drawing) {
                return openRestored(path, name, content, lineEnding, drawing);
            }
        });
        rebuildRecentFilesMenu();

        secureNotes = new SecureNotes(primaryStage, tabPane, statusBar, sessionManager::settings, new SecureNotes.Host() {
            @Override
            public boolean saveTab(javafx.scene.control.Tab tab) {
                return NextPadApplication.this.saveTab(tab);
            }

            @Override
            public javafx.scene.control.Tab newTextTab() {
                return createNewDocument();
            }

            @Override
            public void editorReady(CodeEditor editor) {
                attachStatusBarListeners(editor);
            }

            @Override
            public void saveSessionNow() {
                sessionManager.saveNow();
            }

            @Override
            public void activeTabChanged() {
                refreshActiveTabStatus();
            }

            @Override
            public void saveSettings() {
                sessionManager.saveSettings();
            }
        });
        tabPane.setTabMenuExtras(secureNotes::tabMenuItems);

        // Setup menu and toolbar actions
        setupMenuActions();
        setupToolBarActions();

        // Create main layout
        BorderPane root = new BorderPane();
        VBox topContainer = new VBox(menuBar, toolBar);
        root.setTop(topContainer);
        root.setCenter(buildCenter());
        root.setBottom(statusBar);

        // Create scene
        Scene scene = new Scene(root, DEFAULT_WIDTH, DEFAULT_HEIGHT);

        // Setup stage
        primaryStage.setTitle(APP_TITLE);

        // Set application icon
        try {
            InputStream iconStream = getClass().getResourceAsStream("/nextpad_icon.png");
            if (iconStream != null) {
                Image icon = new Image(iconStream);
                primaryStage.getIcons().add(icon);
            }
        } catch (Exception e) {
            System.err.println("Failed to load application icon: " + e.getMessage());
        }

        primaryStage.setScene(scene);
        secureNotes.install(scene);
        // Closing the window asks about unsaved changes, like File > Exit.
        // Unsaved work is backed up and comes back next time, so closing doesn't ask (like Notepad++).
        primaryStage.setOnCloseRequest(e -> {
            if (!quitKeepingWork()) {
                e.consume();
            }
        });
        installWindowTitleUpdates();
        installUndoButtonState();
        tabPane.setEditorFont(sessionManager.settings().editorFont);
        sessionManager.restoreWindow();
        primaryStage.show();

        // Reopen the last session's tabs (and any files passed on the command line), or start empty.
        boolean restored = sessionManager.restoreTabs();
        boolean opened = openCommandLineFiles();
        if (!restored && !opened) {
            createNewDocument();
        }
        sessionManager.startBackgroundWork();

        // Load plugins
        loadPlugins();

        // Update status bar periodically
        setupStatusBarUpdates();
        refreshActiveTabStatus(); // the restored tab may be a locked secure note

        // Quietly look for a newer release (at most once a day).
        checkForUpdates(false);
    }

    private void setupMenuActions() {
        // File menu
        menuBar.getMenuItem("File", "New").setOnAction(e -> createNewDocument());
        menuBar.getMenuItem("File", "New Drawing").setOnAction(e -> createNewDrawing());
        menuBar.getMenuItem("File", "Open").setOnAction(e -> openFile());
        menuBar.getMenuItem("File", "Import Notepad++ Session...").setOnAction(e -> importNotepadPlusPlus());
        menuBar.getMenuItem("File", "Reopen Closed Tab").setOnAction(e -> reopenClosedTab());
        menuBar.getMenuItem("Tools", "Settings").setOnAction(e -> showSettings());
        menuBar.getMenuItem("File", "Save").setOnAction(e -> saveFile());
        menuBar.getMenuItem("File", "Save As").setOnAction(e -> saveFileAs());
        menuBar.getMenuItem("File", "New Secure Note").setOnAction(e -> secureNotes.newSecureNote());
        menuBar.getMenuItem("File", "Protect with Password...").setOnAction(e -> toggleProtection());
        menuBar.getMenuItem("File", "Lock Secure Notes").setOnAction(e -> secureNotes.lockAll(true));
        menuBar.getMenuItem("File", "Close Tab").setOnAction(e -> closeCurrentTab());
        menuBar.getMenuItem("File", "Exit").setOnAction(e -> exit());

        // Edit menu: acts on the active text editor or drawing
        menuBar.getMenuItem("Edit", "Undo").setOnAction(e -> editAction(CodeEditor::undo, DrawingPane::undo));
        menuBar.getMenuItem("Edit", "Redo").setOnAction(e -> editAction(CodeEditor::redo, DrawingPane::redo));
        menuBar.getMenuItem("Edit", "Cut").setOnAction(e -> copyAction(() -> editAction(CodeEditor::cut, DrawingPane::cut)));
        menuBar.getMenuItem("Edit", "Copy").setOnAction(e -> copyAction(() -> editAction(CodeEditor::copy, DrawingPane::copy)));
        menuBar.getMenuItem("Edit", "Paste").setOnAction(e -> editAction(CodeEditor::paste, DrawingPane::pasteFromClipboard));
        menuBar.getMenuItem("Edit", "Select All").setOnAction(e -> editAction(CodeEditor::selectAll, DrawingPane::selectAll));

        // Search menu
        menuBar.getMenuItem("Search", "Find").setOnAction(e -> findBar.open(false));
        menuBar.getMenuItem("Search", "Replace").setOnAction(e -> findBar.open(true));
        menuBar.getMenuItem("Search", "Find Next").setOnAction(e -> findNext(true));
        menuBar.getMenuItem("Search", "Find Previous").setOnAction(e -> findNext(false));

        // View menu - Zoom controls
        menuBar.getMenuItem("View", "Zoom In").setOnAction(e -> zoomIn());
        menuBar.getMenuItem("View", "Zoom Out").setOnAction(e -> zoomOut());
        menuBar.getMenuItem("View", "Reset Zoom").setOnAction(e -> resetZoom());

        // Tools menu
        menuBar.getMenuItem("Tools", "Drawing").setOnAction(e -> createNewDrawing());
        menuBar.getMenuItem("Tools", "New Checklist").setOnAction(e -> createNewChecklist());
        menuBar.getMenuItem("Tools", "Toggle Checklist Item").setOnAction(e -> toggleChecklistItem());
        menuBar.getMenuItem("Tools", "Decode JWT").setOnAction(e -> decodeJwt());
        menuBar.getMenuItem("Tools", "Format JSON").setOnAction(e -> reshapeJson(true));
        menuBar.getMenuItem("Tools", "Minify JSON").setOnAction(e -> reshapeJson(false));
        menuBar.getMenuItem("Tools", "Insert Strong Password").setOnAction(e -> secureNotes.insertStrongPassword());
        menuBar.getMenuItem("Tools", "Explain Cron").setOnAction(e -> explainCron());
        menuBar.getMenuItem("Tools", "Mermaid Preview").setOnAction(e -> toggleMermaidPreview());
        menuBar.getMenuItem("Tools", "Markdown Preview").setOnAction(e -> toggleMarkdownPreview());
        menuBar.getMenuItem("Tools", "Draw on Screen").setOnAction(e -> screenAnnotator.toggle());

        // Help menu
        menuBar.getMenuItem("Help", "Check for Updates...").setOnAction(e -> checkForUpdates(true));
        menuBar.getMenuItem("Help", "About").setOnAction(e -> showAbout());
    }

    private void setupToolBarActions() {
        // Connect toolbar buttons to actions
        toolBar.getNewButton().setOnAction(e -> createNewDocument());
        toolBar.getOpenButton().setOnAction(e -> openFile());
        toolBar.getSaveButton().setOnAction(e -> saveFile());
        toolBar.getSaveAllButton().setOnAction(e -> saveAllFiles());
        // Same as the menu items (and their shortcuts), for text tabs and drawings alike.
        toolBar.getCutButton().setOnAction(e -> menuBar.getMenuItem("Edit", "Cut").fire());
        toolBar.getCopyButton().setOnAction(e -> menuBar.getMenuItem("Edit", "Copy").fire());
        toolBar.getPasteButton().setOnAction(e -> menuBar.getMenuItem("Edit", "Paste").fire());
        toolBar.getUndoButton().setOnAction(e -> menuBar.getMenuItem("Edit", "Undo").fire());
        toolBar.getRedoButton().setOnAction(e -> menuBar.getMenuItem("Edit", "Redo").fire());
        toolBar.getFindButton().setOnAction(e -> menuBar.getMenuItem("Search", "Find").fire());
        toolBar.getReplaceButton().setOnAction(e -> menuBar.getMenuItem("Search", "Replace").fire());
        toolBar.getCloseButton().setOnAction(e -> menuBar.getMenuItem("File", "Close Tab").fire());
        toolBar.getZoomInButton().setOnAction(e -> menuBar.getMenuItem("View", "Zoom In").fire());
        toolBar.getZoomOutButton().setOnAction(e -> menuBar.getMenuItem("View", "Zoom Out").fire());
        toolBar.getFormatJsonButton().setOnAction(e -> menuBar.getMenuItem("Tools", "Format JSON").fire());
        toolBar.getNewDrawingButton().setOnAction(e -> createNewDrawing());
        toolBar.getMermaidButton().setOnAction(e -> toggleMermaidPreview());
        toolBar.getMarkdownButton().setOnAction(e -> toggleMarkdownPreview());
        toolBar.getDrawOnScreenButton().setOnAction(e -> screenAnnotator.toggle());

        // Show All Characters: toolbar button and View menu item stay in sync; the choice is remembered.
        var showAllButton = toolBar.getShowAllCharactersButton().selectedProperty();
        showAllButton.bindBidirectional(menuBar.getShowAllCharactersItem().selectedProperty());
        showAllButton.set(sessionManager.settings().showAllCharacters);
        tabPane.setShowAllCharacters(showAllButton.get());
        showAllButton.addListener((obs, was, show) -> {
            tabPane.setShowAllCharacters(show);
            sessionManager.settings().showAllCharacters = show;
            sessionManager.saveSettings();
        });

        // Word Wrap: same pattern, toolbar button and View menu item (Alt+Z) in sync, remembered.
        var wordWrapButton = toolBar.getWordWrapButton().selectedProperty();
        wordWrapButton.bindBidirectional(menuBar.getWordWrapItem().selectedProperty());
        wordWrapButton.set(sessionManager.settings().wordWrap);
        tabPane.setWordWrap(wordWrapButton.get());
        wordWrapButton.addListener((obs, was, wrap) -> {
            tabPane.setWordWrap(wrap);
            sessionManager.settings().wordWrap = wrap;
            sessionManager.saveSettings();
        });

        // Show Changed Lines: same pattern, toolbar button and View menu item in sync, remembered.
        var changedLinesItem = menuBar.getShowChangedLinesItem();
        toolBar.getShowChangedLinesButton().selectedProperty().bindBidirectional(changedLinesItem.selectedProperty());
        changedLinesItem.setSelected(sessionManager.settings().showChangedLines);
        tabPane.setShowChangedLines(changedLinesItem.isSelected());
        changedLinesItem.selectedProperty().addListener((obs, was, show) -> {
            tabPane.setShowChangedLines(show);
            sessionManager.settings().showChangedLines = show;
            sessionManager.saveSettings();
        });
    }

    /** Tabs on top, with a find bar above them and a friendly empty state when nothing is open. */
    private javafx.scene.Node buildCenter() {
        Label title = new Label("No open files");
        title.setStyle("-fx-font-size: 20px; -fx-text-fill: #777777;");
        Button newFile = emptyStateButton("New file", "Ctrl+N", this::createNewDocument);
        Button open = emptyStateButton("Open file...", "Ctrl+O", this::openFile);
        Button newDrawing = emptyStateButton("New drawing", "Ctrl+Shift+N", this::createNewDrawing);
        VBox emptyState = new VBox(14, title, newFile, open, newDrawing);
        emptyState.setAlignment(javafx.geometry.Pos.CENTER);
        emptyState.setStyle("-fx-background-color: #f5f5f5;");

        var noTabs = javafx.beans.binding.Bindings.isEmpty(tabPane.getTabs());
        emptyState.visibleProperty().bind(noTabs);
        tabPane.visibleProperty().bind(noTabs.not());

        StackPane stack = new StackPane(tabPane, emptyState);
        VBox.setVgrow(stack, javafx.scene.layout.Priority.ALWAYS);
        return new VBox(findBar, stack);
    }

    private static Button emptyStateButton(String text, String shortcut, Runnable action) {
        Button button = new Button(text + "     " + shortcut);
        button.setMinWidth(240);
        button.setStyle("-fx-font-size: 13px; -fx-background-color: white; -fx-border-color: #d0d0d0;"
                + "-fx-border-radius: 4; -fx-background-radius: 4; -fx-padding: 8 16 8 16;");
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Runs an Edit-menu action on the active text editor, or on the active drawing. */
    private void editAction(java.util.function.Consumer<CodeEditor> onText,
                            java.util.function.Consumer<DrawingPane> onDrawing) {
        CodeEditor editor = tabPane.getActiveEditor();
        DrawingPane drawing = tabPane.getActiveDrawing();
        if (editor != null) {
            onText.accept(editor);
        } else if (drawing != null) {
            onDrawing.accept(drawing);
        }
    }

    /** Edit > Copy / Cut: from a secure note, the clipboard clears itself later. */
    private void copyAction(Runnable copy) {
        if (secureNotes.isActiveSecure()) {
            secureNotes.guardCopy(copy);
        } else {
            copy.run();
        }
    }

    /** File > Protect with Password (Ctrl+Shift+P): protects the active text tab, or offers to remove the password. */
    private void toggleProtection() {
        var tab = tabPane.getSelectionModel().getSelectedItem();
        Document doc = tabPane.getDocument(tab);
        if (doc == null) {
            AppDialog.info(primaryStage, "Nothing to protect", "Open or create a text tab, then press Ctrl+Shift+P.");
        } else if (doc.isSecure()) {
            secureNotes.unprotect(tab);
        } else {
            secureNotes.protect(tab);
        }
    }

    private void findNext(boolean forward) {
        if (!findBar.isOpen()) {
            findBar.open(false);
        } else {
            findBar.find(forward);
        }
    }

    /**
     * Undo and Redo on the toolbar are greyed out when the active text tab has nothing to undo or redo,
     * like Notepad++. They follow the editor in view: switching tabs, and an editor that replaces another
     * in the same tab (a secure note being unlocked) is noticed when it takes the focus. A drawing keeps
     * its own undo buttons, so for it (and with no editor) they stay enabled.
     */
    private void installUndoButtonState() {
        var undo = toolBar.getUndoButton();
        var redo = toolBar.getRedoButton();
        CodeEditor[] bound = {null};
        Runnable update = () -> {
            CodeEditor editor = tabPane.getActiveEditor();
            if (editor == bound[0] && (editor != null || !undo.disableProperty().isBound())) {
                return;
            }
            bound[0] = editor;
            undo.disableProperty().unbind();
            redo.disableProperty().unbind();
            if (editor == null) {
                undo.setDisable(false);
                redo.setDisable(false);
                return;
            }
            // Read the observed values themselves: a ReactFX value only notifies again once it was read.
            var canUndo = editor.getUndoManager().undoAvailableProperty();
            var canRedo = editor.getUndoManager().redoAvailableProperty();
            undo.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                    () -> !Boolean.TRUE.equals(canUndo.getValue()), canUndo));
            redo.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                    () -> !Boolean.TRUE.equals(canRedo.getValue()), canRedo));
        };
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, old, now) -> update.run());
        primaryStage.getScene().focusOwnerProperty().addListener((obs, old, now) -> update.run());
        update.run();
    }

    /** Window title: "● notes.txt — NextPad" (the dot marks unsaved changes). */
    private void installWindowTitleUpdates() {
        Runnable update = () -> {
            Document doc = tabPane.getActiveDocument();
            primaryStage.setTitle(doc == null ? APP_TITLE
                    : (doc.isModified() ? "\u25CF " : "") + doc.getFileName() + " \u2014 " + APP_TITLE);
        };
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, old, now) -> update.run());
        // A tab's title changes when it becomes modified or is saved.
        tabPane.getTabs().addListener((javafx.collections.ListChangeListener<javafx.scene.control.Tab>) change -> {
            while (change.next()) {
                for (var tab : change.getAddedSubList()) {
                    tab.textProperty().addListener((obs, old, now) -> update.run());
                }
            }
            update.run();
        });
    }

    /**
     * Asks to save a tab with unsaved changes. Returns true if the tab may close.
     */
    private boolean confirmClose(javafx.scene.control.Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null || !doc.isModified()) {
            return true;
        }
        tabPane.getSelectionModel().select(tab); // show what is being asked about
        return switch (AppDialog.confirmSave(primaryStage, doc.getFileName())) {
            case SAVE -> saveTab(tab);
            case DONT_SAVE -> true;
            case CANCEL -> false;
        };
    }

    /** Asks about every unsaved tab before quitting. Returns false if the user cancelled. */
    private boolean confirmCloseAll() {
        for (var tab : new ArrayList<>(tabPane.getTabs())) {
            if (!confirmClose(tab)) {
                return false;
            }
        }
        return true;
    }

    private javafx.scene.control.Tab createNewDocument() {
        Document doc = tabManager.createNewDocument();
        doc.setDisplayName("Untitled " + (++untitledCounter));
        var tab = tabPane.createTab(doc);
        CodeEditor editor = tabPane.getEditor(tab);
        if (editor != null) {
            attachStatusBarListeners(editor);
            updateStatusBar();
        }
        return tab;
    }

    /** A new tab that starts as a checklist, caret on the first task. Save it as .md to keep it. */
    private void createNewChecklist() {
        createNewDocument();
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor != null) {
            editor.replaceText("- [ ] ");
            editor.moveTo(editor.getLength());
            editor.requestFocus();
        }
    }

    private void toggleChecklistItem() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            AppDialog.info(primaryStage, "Checklists need a text tab",
                    "Open or create a text tab, then press Ctrl+Enter on a line to turn it into a task or tick it.");
        } else {
            editor.toggleOrCreateTaskAtCaret();
            editor.requestFocus();
        }
    }

    /** Previews render the text in a web view; a secure note's text stays in the editor. */
    private boolean refusePreviewOfSecureNote() {
        Document doc = tabPane.getActiveDocument();
        if (doc != null && doc.isSecure()) {
            Toast.info(primaryStage, "Previews are off for secure notes");
            return true;
        }
        return false;
    }

    private void toggleMermaidPreview() {
        if (refusePreviewOfSecureNote()) {
            return;
        }
        if (tabPane.getActiveEditor() == null) {
            AppDialog.info(primaryStage, "Mermaid preview needs a text tab",
                    "Open or create a text tab with a Mermaid diagram, then press Ctrl+Shift+M.");
        } else {
            tabPane.togglePreview(EditorTabPane.PreviewKind.MERMAID);
        }
    }

    private static boolean isMarkdownFile(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.endsWith(".md") || lower.endsWith(".markdown");
    }

    private void toggleMarkdownPreview() {
        if (refusePreviewOfSecureNote()) {
            return;
        }
        if (tabPane.getActiveEditor() == null) {
            AppDialog.info(primaryStage, "Markdown preview needs a text tab",
                    "Open or create a text tab with Markdown, then press Ctrl+Shift+V.");
        } else {
            tabPane.togglePreview(EditorTabPane.PreviewKind.MARKDOWN);
        }
    }

    /**
     * A link clicked in the Markdown preview: local files open in a tab, web and mail links in the
     * system's default app. Deferred, because it may show a dialog and the click comes from inside the WebView.
     */
    private void openPreviewLink(String url) {
        javafx.application.Platform.runLater(() -> {
            try {
                java.net.URI uri = java.net.URI.create(url);
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
                switch (scheme) {
                    case "http", "https", "mailto" -> getHostServices().showDocument(url);
                    case "file" -> {
                        java.nio.file.Path path = java.nio.file.Path.of(
                                new java.net.URI(uri.getScheme(), uri.getSchemeSpecificPart(), null));
                        if (Files.isRegularFile(path)) {
                            openPath(path.toFile());
                        } else if (Files.isDirectory(path)) {
                            getHostServices().showDocument(path.toUri().toString());
                        } else {
                            AppDialog.warning(primaryStage, "Link target not found",
                                    "There is no file at " + path + ".");
                        }
                    }
                    default -> AppDialog.info(primaryStage, "Link not opened",
                            "NextPad only opens web, mail and file links from the preview:\n" + url);
                }
            } catch (IllegalArgumentException | java.net.URISyntaxException ex) {
                AppDialog.warning(primaryStage, "Link not opened", "This link is not a valid address:\n" + url);
            }
        });
    }

    private int drawingCounter = 0;

    private void createNewDrawing() {
        Document doc = new Document(DrawingData.toJson(java.util.List.of()), null);
        doc.setDisplayName("Drawing " + (++drawingCounter));
        tabManager.addDocument(doc);
        tabPane.createDrawingTab(doc);
    }

    private void openFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Open File");

        // Add file type filters
        fileChooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("All Files", "*.*"),
            new FileChooser.ExtensionFilter("NextPad Drawings", "*." + DrawingData.FILE_EXTENSION),
            new FileChooser.ExtensionFilter("Text Files", "*.txt"),
            new FileChooser.ExtensionFilter("Java Files", "*.java"),
            new FileChooser.ExtensionFilter("JavaScript Files", "*.js"),
            new FileChooser.ExtensionFilter("JSON Files", "*.json"),
            new FileChooser.ExtensionFilter("XML Files", "*.xml"),
            new FileChooser.ExtensionFilter("YAML Files", "*.yml", "*.yaml"),
            new FileChooser.ExtensionFilter("HTML Files", "*.html", "*.htm"),
            new FileChooser.ExtensionFilter("CSS Files", "*.css"),
            new FileChooser.ExtensionFilter("SQL Files", "*.sql"),
            new FileChooser.ExtensionFilter("Python Files", "*.py")
        );

        fileChooser.setInitialDirectory(startFolder());
        // Several files at once (Ctrl/Shift+click); the last one stays selected.
        List<File> files = fileChooser.showOpenMultipleDialog(primaryStage);
        if (files != null) {
            files.forEach(this::openPath);
        }
    }

    // ------------------------------------------------------------------ Notepad++ import

    /** File > Import Notepad++ Session: pick Notepad++ tabs and open them here. Notepad++'s files stay untouched. */
    private void importNotepadPlusPlus() {
        Path session = NotepadPlusPlusSession.defaultSessionFile();
        if (session == null) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Find Notepad++'s session.xml");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Notepad++ session", "session.xml"));
            File chosen = chooser.showOpenDialog(primaryStage);
            if (chosen == null) {
                return;
            }
            session = chosen.toPath();
        }
        List<NotepadPlusPlusSession.Tab> tabs;
        try {
            tabs = NotepadPlusPlusSession.read(session);
        } catch (IOException e) {
            AppDialog.error(primaryStage, "Can't read the Notepad++ session", e.getMessage());
            return;
        }
        if (tabs.isEmpty()) {
            AppDialog.info(primaryStage, "Nothing to import", "The Notepad++ session at " + session + " has no tabs to bring over.");
            return;
        }
        List<NotepadPlusPlusSession.Tab> chosen = NotepadPlusPlusImportDialog.choose(primaryStage, tabs);
        if (chosen.isEmpty()) {
            return;
        }
        javafx.scene.control.Tab last = null;
        List<String> failed = new ArrayList<>();
        for (NotepadPlusPlusSession.Tab tab : chosen) {
            try {
                javafx.scene.control.Tab opened;
                if (!tab.unsaved()) {
                    opened = openPath(tab.file().toFile(), false);
                } else if (tab.file() != null && isOpen(tab.file())) {
                    failed.add(tab.name() + " (already open here)");
                    continue;
                } else {
                    String raw = NotepadPlusPlusSession.decode(Files.readAllBytes(tab.source()));
                    // unsaved text: an untitled tab, or the file with its unsaved changes (modified, saved on Ctrl+S)
                    opened = openRestored(tab.file(), tab.file() == null ? tab.name() : null,
                            raw.replace("\r\n", "\n"), Document.LineEnding.detectFromContent(raw), false);
                }
                if (opened != null) {
                    last = opened;
                }
            } catch (IOException | RuntimeException e) {
                failed.add(tab.name() + " (" + e.getMessage() + ")");
            }
        }
        if (last != null) {
            tabPane.getSelectionModel().select(last);
        }
        if (!failed.isEmpty()) {
            AppDialog.warning(primaryStage, "Some tabs were not imported",
                    String.join("\n", failed.subList(0, Math.min(15, failed.size())))
                            + (failed.size() > 15 ? "\n... and " + (failed.size() - 15) + " more" : ""));
        }
    }

    private boolean isOpen(Path file) {
        Path wanted = file.toAbsolutePath().normalize();
        return tabPane.getTabs().stream().map(tabPane::getDocument)
                .anyMatch(d -> d != null && d.getFilePath() != null && d.getFilePath().toAbsolutePath().normalize().equals(wanted));
    }

    /** Opens a file in a new tab (a drawing tab for .npdraw files) and adds it to Recent Files. */
    private void openPath(File file) {
        openPath(file, true);
    }

    /**
     * Opens a file in a new tab (a drawing tab for .npdraw files), or shows its tab if it is open.
     * Returns the tab, or null if it couldn't be opened.
     */
    private javafx.scene.control.Tab openPath(File file, boolean addToRecent) {
        // Already open? Show that tab instead of opening the file twice.
        for (var openTab : tabPane.getTabs()) {
            Document open = tabPane.getDocument(openTab);
            if (open != null && open.getFilePath() != null
                    && open.getFilePath().toAbsolutePath().normalize().equals(file.toPath().toAbsolutePath().normalize())) {
                tabPane.getSelectionModel().select(openTab);
                return openTab;
            }
        }
        try {
            String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            if (SecureNote.isSecureNote(content)) {
                var secureTab = secureNotes.openLocked(lockedDocument(file.toPath(), null, content, false));
                if (addToRecent) {
                    rememberFile(file);
                }
                return secureTab;
            }
            Document doc = Document.fromFileText(content, file.toPath()); // remembers CRLF, saves it back
            doc.setModified(false);

            if (DrawingData.isDrawingFile(file.getName())) {
                try {
                    DrawingData.fromJson(content); // validate before opening a tab
                } catch (IllegalArgumentException ex) {
                    AppDialog.error(primaryStage, "Can't open this drawing", ex.getMessage());
                    return null;
                }
                tabManager.addDocument(doc);
                var drawingTab = tabPane.createDrawingTab(doc);
                if (addToRecent) {
                    rememberFile(file);
                }
                return drawingTab;
            }

            // Auto-detect language
            doc.setLanguage(com.maislog.nextpad.core.document.Language.detectFromExtension(file.getName()));

            tabManager.addDocument(doc);
            var tab = tabPane.createTab(doc);
            CodeEditor editor = tabPane.getEditor(tab);
            if (editor != null) {
                attachStatusBarListeners(editor);
                updateStatusBar();
            }
            if (isMarkdownFile(file.getName())) {
                tabPane.togglePreview(EditorTabPane.PreviewKind.MARKDOWN); // Markdown opens with its preview
            }
            if (addToRecent) {
                rememberFile(file);
            }
            return tab;

        } catch (IOException e) {
            AppDialog.error(primaryStage, "Couldn't open the file", e.getMessage());
            return null;
        }
    }

    /** A locked secure note: its encrypted content, the text decrypted only when it is unlocked. */
    private Document lockedDocument(Path path, String name, String encrypted, boolean modified) {
        Document doc = new Document("", path);
        if (path == null && name != null) {
            doc.setDisplayName(name);
        }
        String fileName = path != null ? path.getFileName().toString() : name;
        doc.setLanguage(com.maislog.nextpad.core.document.Language.detectFromExtension(SecureNote.innerFileName(fileName)));
        doc.lock(encrypted);
        doc.setModified(modified);
        tabManager.addDocument(doc);
        return doc;
    }

    /** A tab with unsaved content brought back from a backup (see SessionManager). */
    private javafx.scene.control.Tab openRestored(Path path, String name, String content,
                                                  Document.LineEnding lineEnding, boolean drawing) {
        if (!drawing && SecureNote.isSecureNote(content)) {
            // An encrypted backup: unsaved changes of a secure note (or an untitled one). Comes back locked.
            var tab = secureNotes.openLocked(lockedDocument(path, name, content, true));
            tabPane.refreshAllTabTitles();
            return tab;
        }
        Document doc = new Document(content, path);
        doc.setLineEnding(lineEnding);
        if (path != null && !drawing) {
            // The backup is the unsaved text; what is on disk is what the change marks compare against.
            try {
                String onDisk = Files.readString(path, StandardCharsets.UTF_8);
                if (!SecureNote.isSecureNote(onDisk)) {
                    doc.setBaseline(onDisk);
                }
            } catch (IOException | RuntimeException e) {
                doc.setBaseline(""); // the file is gone or unreadable: every line is unsaved
            }
        }
        if (path == null && name != null) {
            doc.setDisplayName(name);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(Untitled|Drawing) (\\d+)").matcher(name);
            if (m.matches()) { // new tabs continue the numbering instead of repeating a name
                int n = Integer.parseInt(m.group(2));
                if (m.group(1).equals("Untitled")) {
                    untitledCounter = Math.max(untitledCounter, n);
                } else {
                    drawingCounter = Math.max(drawingCounter, n);
                }
            }
        }
        javafx.scene.control.Tab tab;
        if (drawing) {
            try {
                DrawingData.fromJson(content);
            } catch (IllegalArgumentException e) {
                return null;
            }
            tabManager.addDocument(doc);
            tab = tabPane.createDrawingTab(doc);
        } else {
            doc.setLanguage(path == null ? com.maislog.nextpad.core.document.Language.PLAIN_TEXT
                    : com.maislog.nextpad.core.document.Language.detectFromExtension(path.getFileName().toString()));
            tabManager.addDocument(doc);
            tab = tabPane.createTab(doc);
            CodeEditor editor = tabPane.getEditor(tab);
            if (editor != null) {
                attachStatusBarListeners(editor);
            }
        }
        // A file's backup holds changes that were never saved; an untitled tab is unsaved by nature.
        doc.setModified(path != null || !content.isEmpty());
        tabPane.refreshAllTabTitles();
        return tab;
    }

    // ------------------------------------------------------------------ recent files, last folder, session

    private SessionManager sessionManager;
    private SecureNotes secureNotes;

    /** A file was opened or saved: put it on top of Recent Files and remember its folder. */
    private void rememberFile(File file) {
        sessionManager.recentFiles().add(file.toPath());
        File folder = file.getAbsoluteFile().getParentFile();
        if (folder != null) {
            sessionManager.session().lastFolder = folder.getPath();
        }
        rebuildRecentFilesMenu();
    }

    /**
     * Where Open and Save As start: the current file's folder, else the last folder used
     * (if it still exists), else the system default.
     */
    private File startFolder() {
        Document active = tabPane.getDocument(tabPane.getSelectionModel().getSelectedItem());
        if (active != null && active.getFilePath() != null) {
            File folder = active.getFilePath().toAbsolutePath().getParent().toFile();
            if (folder.isDirectory()) {
                return folder;
            }
        }
        String last = sessionManager.session().lastFolder;
        return last != null && new File(last).isDirectory() ? new File(last) : null;
    }

    private void rebuildRecentFilesMenu() {
        var menu = menuBar.getRecentFilesMenu();
        menu.getItems().clear();
        List<Path> paths = sessionManager.recentFiles().list();
        if (paths.isEmpty()) {
            MenuItem none = new MenuItem("No recent files");
            none.setDisable(true);
            menu.getItems().add(none);
            return;
        }
        for (int i = 0; i < paths.size(); i++) {
            Path path = paths.get(i);
            // "_1 name   (folder)": the number is the keyboard mnemonic, as in Notepad++.
            String label = (i < 9 ? "_" + (i + 1) : "1_0") + "  " + path.getFileName().toString().replace("_", "__")
                    + "    " + Objects.toString(path.getParent(), "").replace("_", "__");
            MenuItem item = new MenuItem(label);
            item.setMnemonicParsing(true);
            item.setOnAction(e -> openRecentFile(path));
            menu.getItems().add(item);
        }
        MenuItem clear = new MenuItem("Clear Recent Files");
        clear.setOnAction(e -> {
            sessionManager.recentFiles().clear();
            rebuildRecentFilesMenu();
        });
        menu.getItems().addAll(new SeparatorMenuItem(), clear);
    }

    private void openRecentFile(Path path) {
        if (!Files.isRegularFile(path)) {
            AppDialog.warning(primaryStage, "File not found",
                    path + "\n\nIt may have been moved or deleted. It is removed from Recent Files.");
            sessionManager.recentFiles().remove(path);
            rebuildRecentFilesMenu();
            return;
        }
        openPath(path.toFile());
    }

    /**
     * Quitting: unsaved work is backed up and the session saved, so nothing needs asking. If that
     * fails (e.g. the disk is full), falls back to asking about each unsaved tab.
     */
    private boolean quitKeepingWork() {
        boolean quit = sessionManager.saveNow() || confirmCloseAll();
        if (quit) {
            secureNotes.clearClipboardIfOurs();
        }
        return quit;
    }

    /** Files passed on the command line (e.g. "Open with NextPad"). Returns true if any opened. */
    private boolean openCommandLineFiles() {
        boolean opened = false;
        for (String argument : getParameters().getUnnamed()) {
            File file = new File(argument);
            if (file.isFile()) {
                opened |= openPath(file, true) != null;
            }
        }
        return opened;
    }

    /** File > Reopen Closed Tab (Ctrl+Shift+T). */
    private void reopenClosedTab() {
        if (!sessionManager.reopenClosedTab()) {
            Toast.info(primaryStage, "No closed tabs to reopen");
        }
    }

    private void saveFile() {
        saveTab(tabPane.getSelectionModel().getSelectedItem());
    }

    private void saveFileAs() {
        saveTabAs(tabPane.getSelectionModel().getSelectedItem());
    }

    /** Saves a tab (asking for a file name if it has none). Returns true if it was saved. */
    private boolean saveTab(javafx.scene.control.Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null) {
            return false;
        }
        if (doc.getFilePath() == null) {
            return saveTabAs(tab);
        }
        try {
            writeDocument(doc.getFilePath(), doc);
            doc.markSaved();
            tabPane.markDocumentSaved(doc);
            tabPane.refreshAllTabTitles();
            showNotification("File saved: " + doc.getFileName());
            return true;
        } catch (IOException e) {
            AppDialog.error(primaryStage, "Couldn't save the file", e.getMessage());
            return false;
        }
    }

    /** Asks for a file name and saves the tab there. Returns true if it was saved. */
    private boolean saveTabAs(javafx.scene.control.Tab tab) {
        Document doc = tabPane.getDocument(tab);
        if (doc == null) {
            return false;
        }
        boolean drawing = tabPane.isDrawingTab(tab);

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save As");
        if (drawing) {
            fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("NextPad Drawing", "*." + DrawingData.FILE_EXTENSION));
            fileChooser.setInitialFileName(doc.getFileName() + "." + DrawingData.FILE_EXTENSION);
        } else if (doc.isSecure()) {
            fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Secure Note", "*." + SecureNote.FILE_EXTENSION));
            String name = doc.getFileName();
            fileChooser.setInitialFileName(name.toLowerCase(java.util.Locale.ROOT).endsWith("." + SecureNote.FILE_EXTENSION)
                    ? name : name + "." + SecureNote.FILE_EXTENSION);
        }

        // Add file type filters
        fileChooser.getExtensionFilters().addAll(
            new FileChooser.ExtensionFilter("All Files", "*.*"),
            new FileChooser.ExtensionFilter("Text Files", "*.txt"),
            new FileChooser.ExtensionFilter("Java Files", "*.java"),
            new FileChooser.ExtensionFilter("JavaScript Files", "*.js"),
            new FileChooser.ExtensionFilter("JSON Files", "*.json"),
            new FileChooser.ExtensionFilter("XML Files", "*.xml"),
            new FileChooser.ExtensionFilter("YAML Files", "*.yml", "*.yaml"),
            new FileChooser.ExtensionFilter("HTML Files", "*.html", "*.htm"),
            new FileChooser.ExtensionFilter("CSS Files", "*.css"),
            new FileChooser.ExtensionFilter("SQL Files", "*.sql"),
            new FileChooser.ExtensionFilter("Python Files", "*.py")
        );

        fileChooser.setInitialDirectory(startFolder());
        File file = fileChooser.showSaveDialog(primaryStage);
        if (file != null && drawing && !DrawingData.isDrawingFile(file.getName())) {
            file = new File(file.getParentFile(), file.getName() + "." + DrawingData.FILE_EXTENSION);
        }

        if (file == null) {
            return false;
        }
        try {
            writeDocument(file.toPath(), doc);
            doc.setFilePath(file.toPath());
            doc.markSaved();
            tabPane.markDocumentSaved(doc);
            rememberFile(file);
            tabPane.refreshAllTabTitles();
            showNotification("File saved: " + doc.getFileName());
            return true;
        } catch (IOException e) {
            AppDialog.error(primaryStage, "Couldn't save the file", e.getMessage());
            return false;
        }
    }

    private void saveAllFiles() {
        int savedCount = 0;
        int errorCount = 0;

        // Iterate through all tabs and save modified documents
        for (var tab : tabPane.getTabs()) {
            Document doc = tabPane.getDocument(tab);
            if (doc != null) {
                if (doc.isModified()) {
                    if (doc.getFilePath() == null) {
                        // Skip unsaved new files
                        continue;
                    }
                    try {
                        writeDocument(doc.getFilePath(), doc);
                        doc.markSaved();
                        tabPane.markDocumentSaved(doc);
                        savedCount++;
                    } catch (IOException e) {
                        AppDialog.error(primaryStage, "Couldn't save \u201C" + doc.getFileName() + "\u201D", e.getMessage());
                        errorCount++;
                    }
                }
            }
        }

        // Update all tab titles
        tabPane.refreshAllTabTitles();

        if (savedCount > 0) {
            showNotification("Saved " + savedCount + " file(s)");
        } else if (errorCount == 0) {
            showNotification("No modified files to save");
        }
    }

    /** Writes a document to a file: secure notes encrypted (always UTF-8), others as they are. */
    private static void writeDocument(Path path, Document doc) throws IOException {
        Files.writeString(path, doc.getFileContent(), doc.isSecure() ? StandardCharsets.UTF_8 : doc.getEncoding());
    }

    private void closeCurrentTab() {
        tabPane.closeTab(tabPane.getSelectionModel().getSelectedItem());
    }

    private void exit() {
        if (quitKeepingWork()) {
            primaryStage.close();
        }
    }

    /**
     * Tools > Format JSON / Minify JSON: the selection, or the whole text, in one undo step. Invalid JSON is
     * left as it is and the cursor goes to the error.
     */
    private void reshapeJson(boolean pretty) {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            AppDialog.info(primaryStage, "No text tab open", "Open a tab with JSON in it, or select the JSON to format.");
            return;
        }
        var selection = editor.getSelection();
        boolean all = selection.getLength() == 0;
        int start = all ? 0 : selection.getStart();
        String text = all ? editor.getText() : editor.getSelectedText();
        if (all && !editor.isJsonSyntax()) {
            // Not a JSON tab (e.g. a log): the JSON on the cursor's line, after any prefix such as a timestamp.
            int line = editor.getCurrentParagraph();
            String lineText = editor.getParagraph(line).getText();
            int brace = indexOfJson(lineText);
            if (brace < 0) {
                com.maislog.nextpad.ui.dialog.Toast.show(primaryStage, AppDialog.Kind.INFO,
                        "No JSON on this line: put the cursor on a JSON line, or select the JSON");
                return;
            }
            all = false;
            start = editor.getAbsolutePosition(line, brace);
            text = lineText.substring(brace).stripTrailing();
        }
        try {
            String result = pretty ? com.maislog.nextpad.core.syntax.JsonSyntax.format(text)
                    : com.maislog.nextpad.core.syntax.JsonSyntax.minify(text);
            if (!result.equals(text)) {
                editor.replaceText(start, start + text.length(), result);
            }
            if (all) {
                editor.moveTo(0);
                editor.requestFollowCaret();
            } else {
                editor.selectRange(start, start + result.length());
            }
        } catch (com.maislog.nextpad.core.syntax.JsonSyntax.Invalid e) {
            int line = editor.offsetToPosition(start, org.fxmisc.richtext.model.TwoDimensional.Bias.Forward).getMajor()
                    + e.line - 1;
            int column = (e.line == 1 ? editor.offsetToPosition(start,
                    org.fxmisc.richtext.model.TwoDimensional.Bias.Forward).getMinor() : 0) + Math.max(0, e.column - 1);
            line = Math.min(line, editor.getParagraphs().size() - 1);
            column = Math.min(column, editor.getParagraph(line).length());
            editor.moveTo(line, column);
            editor.requestFollowCaret();
            editor.showJsonError(line + 1, column + 1, e.getMessage()); // marked in the text; no popup
            com.maislog.nextpad.ui.dialog.Toast.show(primaryStage, AppDialog.Kind.WARNING,
                    "Not formatted: invalid JSON at line " + (line + 1) + ", column " + (column + 1));
        }
    }

    /** Where JSON starts on a line: its first { or [ (a log line's prefix comes before it), or -1. */
    private static int indexOfJson(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if ((c == '{' || c == '[') && com.maislog.nextpad.core.syntax.JsonSyntax.looksLikeJson(line.substring(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Tools > Decode JWT: decodes the selected token (or the one under the cursor)
     * and shows the result in a new tab.
     */
    private void decodeJwt() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            AppDialog.info(primaryStage, "No text tab open", "Open a tab containing a JWT, then press Ctrl+Shift+J.");
            return;
        }
        String selected = editor.getSelectedText();
        Optional<String> token = selected.isBlank()
                ? JwtDecoder.findToken(editor.getText(), editor.getCaretPosition())
                : Optional.of(JwtDecoder.findToken(selected, -1).orElse(selected));
        if (token.isEmpty()) {
            AppDialog.info(primaryStage, "No JWT found", "Select a token, or put the cursor on one, then press Ctrl+Shift+J.");
            return;
        }
        try {
            openGeneratedDocument("JWT decoded", new JwtDecoder().decode(token.get()));
        } catch (IllegalArgumentException e) {
            AppDialog.error(primaryStage, "This isn't a valid JWT", e.getMessage());
        }
    }

    /**
     * Tools > Explain Cron: explains the selected cron expression (or the line under the cursor)
     * and lists its next runs in a new tab.
     */
    private void explainCron() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            AppDialog.info(primaryStage, "No text tab open", "Open a tab containing a cron expression, then press Ctrl+Shift+E.");
            return;
        }
        String selected = editor.getSelectedText();
        String text = selected.isBlank()
                ? editor.getParagraph(editor.getCurrentParagraph()).getText()
                : selected;
        try {
            openGeneratedDocument("Cron explained", new CronExplainer().explain(text));
        } catch (IllegalArgumentException e) {
            AppDialog.error(primaryStage, "This isn't a valid cron expression", e.getMessage());
        }
    }

    /**
     * Opens tool output in a new, unsaved tab.
     */
    private void openGeneratedDocument(String name, String content) {
        Document doc = new Document(content, null);
        doc.setDisplayName(name);
        tabManager.addDocument(doc);
        var tab = tabPane.createTab(doc);
        CodeEditor editor = tabPane.getEditor(tab);
        if (editor != null) {
            attachStatusBarListeners(editor);
            updateStatusBar();
        }
    }

    /** Tools > Settings (Ctrl+,): the few choices NextPad has, plus a link to the settings file. */
    private void showSettings() {
        var settings = sessionManager.settings();

        javafx.scene.control.CheckBox autoClose = new javafx.scene.control.CheckBox("Close tabs I haven't opened for");
        autoClose.setSelected(settings.autoCloseUnusedTabs);
        javafx.scene.control.Spinner<Integer> days = new javafx.scene.control.Spinner<>(1, 3650, settings.autoCloseDays());
        days.setEditable(true);
        days.setPrefWidth(80);
        days.disableProperty().bind(autoClose.selectedProperty().not());
        javafx.scene.layout.HBox autoCloseRow = new javafx.scene.layout.HBox(8, autoClose, days, new Label("days"));
        autoCloseRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label autoCloseNote = new Label("Only saved files close. Unsaved, untitled and pinned tabs stay open, "
                + "and closed tabs come back with Ctrl+Shift+T.");
        autoCloseNote.setWrapText(true);
        autoCloseNote.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");

        // Editor font: the bundled JetBrains Mono, or a monospace font this computer has.
        // Found on any OS (Windows, macOS, Linux) by measuring the installed fonts.
        List<String> fontChoices = new ArrayList<>(com.maislog.nextpad.ui.editor.CodeEditor.monospaceFamilies());
        if (settings.editorFont != null && !fontChoices.contains(settings.editorFont)) {
            fontChoices.add(settings.editorFont); // a value typed into settings.json
        }
        javafx.scene.control.ComboBox<String> editorFont = new javafx.scene.control.ComboBox<>(
                javafx.collections.FXCollections.observableArrayList(fontChoices));
        editorFont.setValue(settings.editorFont == null ? com.maislog.nextpad.ui.editor.CodeEditor.BUNDLED_FONT : settings.editorFont);
        javafx.scene.layout.HBox fontRow = new javafx.scene.layout.HBox(8, new Label("Editor font"), editorFont);
        fontRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        javafx.scene.control.CheckBox showAll = new javafx.scene.control.CheckBox("Show all characters (spaces, tabs, line endings)");
        showAll.setSelected(toolBar.getShowAllCharactersButton().isSelected());

        javafx.scene.control.CheckBox changedLines = new javafx.scene.control.CheckBox(
                "Show changed lines (orange: not saved yet, green: saved in this session)");
        changedLines.setSelected(menuBar.getShowChangedLinesItem().isSelected());

        // Seconds; 0 = never. A secret should only be on screen while it is being used.
        List<Integer> lockChoices = new ArrayList<>(List.of(15, 30, 60, 120, 300, 600, 0));
        if (!lockChoices.contains(settings.secureLockSeconds())) {
            lockChoices.add(0, settings.secureLockSeconds()); // a value typed into settings.json
        }
        javafx.scene.control.ComboBox<Integer> lockAfter = new javafx.scene.control.ComboBox<>(
                javafx.collections.FXCollections.observableArrayList(lockChoices));
        lockAfter.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(Integer seconds) {
                if (seconds == null) {
                    return "";
                }
                return seconds == 0 ? "never" : seconds < 60 ? seconds + " seconds"
                        : seconds == 60 ? "1 minute" : (seconds / 60) + " minutes";
            }

            @Override
            public Integer fromString(String text) {
                return null;
            }
        });
        lockAfter.setValue(settings.secureLockSeconds());
        javafx.scene.layout.HBox autoLockRow = new javafx.scene.layout.HBox(8,
                new Label("Lock secure notes after"), lockAfter, new Label("without typing or clicking"));
        autoLockRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label autoLockNote = new Label("Also when the window is minimised. Open notes blur while NextPad isn't the active window.");
        autoLockNote.setWrapText(true);
        autoLockNote.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");

        javafx.scene.control.Hyperlink changePassword = new javafx.scene.control.Hyperlink("Change NextPad password...");
        changePassword.setPadding(javafx.geometry.Insets.EMPTY);

        // Key chain: where this computer's NextPad password (and every earlier one) is kept.
        boolean customChain = settings.keyChainFolder != null && !settings.keyChainFolder.isBlank();
        Label chainPlace = new Label(customChain ? secureNotes.chainFile().folder().toString() : "Settings folder (default)");
        chainPlace.setStyle("-fx-text-fill: #374151;");
        javafx.scene.control.Hyperlink chainChange = new javafx.scene.control.Hyperlink("Change...");
        javafx.scene.control.Hyperlink chainDefault = new javafx.scene.control.Hyperlink("Use default");
        chainChange.setPadding(javafx.geometry.Insets.EMPTY);
        chainDefault.setPadding(javafx.geometry.Insets.EMPTY);
        chainDefault.setVisible(customChain);
        chainDefault.setManaged(customChain);
        javafx.scene.layout.HBox chainRow = new javafx.scene.layout.HBox(8, new Label("Key chain:"), chainPlace, chainChange, chainDefault);
        chainRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label chainNote = new Label("It lets your current password open notes saved under earlier ones. Choose a synced folder "
                + "to share it between computers.");
        chainNote.setWrapText(true);
        chainNote.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");

        // Recovery key: a way back when the NextPad password is forgotten.
        String recovery = secureNotes.recoveryStatus(); // null: no NextPad password yet
        Label recoveryState = new Label(recovery == null ? "available once you protect a note"
                : recovery.isEmpty() ? "not set up" : "set up" + ("?".equals(recovery) ? "" : " on " + recovery));
        recoveryState.setStyle("-fx-text-fill: #374151;");
        javafx.scene.control.Hyperlink recoveryCreate = new javafx.scene.control.Hyperlink(
                recovery != null && !recovery.isEmpty() ? "Create new..." : "Create...");
        javafx.scene.control.Hyperlink recoveryRemove = new javafx.scene.control.Hyperlink("Remove");
        javafx.scene.control.Hyperlink recoveryReset = new javafx.scene.control.Hyperlink("Forgot your password? Reset it with your recovery key...");
        for (javafx.scene.control.Hyperlink link : List.of(recoveryCreate, recoveryRemove, recoveryReset)) {
            link.setPadding(javafx.geometry.Insets.EMPTY);
        }
        boolean hasRecovery = recovery != null && !recovery.isEmpty();
        recoveryCreate.setVisible(recovery != null);
        recoveryCreate.setManaged(recovery != null);
        recoveryRemove.setVisible(hasRecovery);
        recoveryRemove.setManaged(hasRecovery);
        recoveryReset.setVisible(hasRecovery);
        recoveryReset.setManaged(hasRecovery);
        javafx.scene.layout.HBox recoveryRow = new javafx.scene.layout.HBox(8, new Label("Recovery key:"), recoveryState,
                recoveryCreate, recoveryRemove);
        recoveryRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Runnable[] recoveryActions = {secureNotes::createRecoveryKey, secureNotes::removeRecoveryKey,
                secureNotes::resetPasswordWithRecovery};
        List<javafx.scene.control.Hyperlink> recoveryLinks = List.of(recoveryCreate, recoveryRemove, recoveryReset);
        for (int i = 0; i < recoveryLinks.size(); i++) {
            javafx.scene.control.Hyperlink link = recoveryLinks.get(i);
            Runnable action = recoveryActions[i];
            link.setOnAction(e -> {
                link.getScene().getWindow().hide(); // one dialog at a time; Settings can be opened again
                javafx.application.Platform.runLater(action);
            });
        }

        javafx.scene.control.Hyperlink folder = new javafx.scene.control.Hyperlink("Open settings folder");
        folder.setOnAction(e -> getHostServices().showDocument(sessionManager.settingsFolder().toUri().toString()));

        VBox content = new VBox(10, fontRow, autoCloseRow, autoCloseNote, showAll, changedLines, autoLockRow, autoLockNote,
                changePassword, recoveryRow, recoveryReset, chainRow, chainNote, folder);
        content.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        changePassword.setOnAction(e -> {
            changePassword.getScene().getWindow().hide(); // one dialog at a time; Settings can be opened again
            javafx.application.Platform.runLater(secureNotes::changeDevicePassword);
        });
        chainChange.setOnAction(e -> {
            javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
            chooser.setTitle("Choose a folder for your key chain");
            java.nio.file.Path current = secureNotes.chainFile().folder();
            if (java.nio.file.Files.isDirectory(current)) {
                chooser.setInitialDirectory(current.toFile());
            }
            java.io.File chosen = chooser.showDialog(chainChange.getScene().getWindow());
            if (chosen != null) {
                chainChange.getScene().getWindow().hide();
                javafx.application.Platform.runLater(() -> secureNotes.moveKeyChain(chosen.toPath()));
            }
        });
        chainDefault.setOnAction(e -> {
            chainDefault.getScene().getWindow().hide();
            javafx.application.Platform.runLater(() -> secureNotes.moveKeyChain(null));
        });
        String choice = AppDialog.show(primaryStage, AppDialog.Kind.INFO, null, "Settings", null, content,
                java.util.List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("save", "Save", AppDialog.ButtonStyle.PRIMARY)),
                "save", "cancel");
        if (!"save".equals(choice)) {
            return;
        }
        days.increment(0); // commit a typed-in number
        settings.autoCloseUnusedTabs = autoClose.isSelected();
        settings.autoCloseAfterDays = days.getValue();
        settings.secureNotesLockAfterSeconds = lockAfter.getValue() == null ? Settings.DEFAULT_SECURE_LOCK_SECONDS : lockAfter.getValue();
        String font = editorFont.getValue();
        settings.editorFont = font == null || font.equals(com.maislog.nextpad.ui.editor.CodeEditor.BUNDLED_FONT) ? null : font;
        tabPane.setEditorFont(settings.editorFont);
        secureNotes.refreshStatus();
        sessionManager.saveSettings();
        toolBar.getShowAllCharactersButton().setSelected(showAll.isSelected()); // saves itself
        menuBar.getShowChangedLinesItem().setSelected(changedLines.isSelected()); // its listener saves and applies
        sessionManager.autoCloseUnusedTabs(); // apply right away
    }

    private void showAbout() {
        javafx.scene.Node icon;
        InputStream iconStream = getClass().getResourceAsStream("/nextpad_icon.png");
        if (iconStream != null) {
            javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(new Image(iconStream));
            view.setFitWidth(56);
            view.setFitHeight(56);
            view.setPreserveRatio(true);
            view.setSmooth(true);
            icon = view;
        } else {
            icon = null;
        }
        // maislog.dev family style: links, runtime, licence line.
        javafx.scene.control.Hyperlink site = aboutLink("maislog.dev", "https://maislog.dev");
        javafx.scene.control.Hyperlink repo = aboutLink("GitHub", "https://github.com/ysrgozudeli/nextpad");
        javafx.scene.control.Hyperlink notes = aboutLink("Release notes", "https://github.com/ysrgozudeli/nextpad/releases");
        javafx.scene.layout.HBox links = new javafx.scene.layout.HBox(4, site, new Label("\u00B7"), repo, new Label("\u00B7"), notes);
        links.setAlignment(javafx.geometry.Pos.CENTER);
        Label runtime = new Label("Java " + System.getProperty("java.version") + "  \u00B7  JavaFX "
                + System.getProperty("javafx.runtime.version", "21"));
        runtime.setStyle("-fx-text-fill: #8a8f98; -fx-font-size: 12px;");
        Label license = new Label("A maislog.dev developer tool\nApache License 2.0 \u00A9 Yasar Gozudeli");
        license.setStyle("-fx-text-fill: #8a8f98; -fx-font-size: 12px;");
        license.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        VBox extra = new VBox(6, links, runtime, license);
        extra.setAlignment(javafx.geometry.Pos.CENTER);

        AppDialog.message(primaryStage, icon, "NextPad " + Version.current(),
                "A lightweight, cross-platform text editor for developers.", extra);
    }

    // ------------------------------------------------------------------ updates

    private static final long UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;


    /**
     * Looks for a newer release on GitHub. Automatic checks run at most once a day, stay silent
     * unless there is an update, and skip development builds; Help > Check for Updates always reports.
     */
    private void checkForUpdates(boolean userInitiated) {
        Version current = Version.current();
        if (!userInitiated) {
            long lastCheck = sessionManager.session().updateLastCheck;
            if (current.isPreRelease() || System.currentTimeMillis() - lastCheck < UPDATE_CHECK_INTERVAL_MS) {
                return;
            }
        }
        java.util.concurrent.CompletableFuture
                .supplyAsync(() -> {
                    try {
                        return new UpdateChecker().fetchLatest();
                    } catch (java.io.IOException e) {
                        throw new java.util.concurrent.CompletionException(e);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new java.util.concurrent.CompletionException(e);
                    }
                })
                .whenComplete((release, error) -> javafx.application.Platform.runLater(() -> {
                    if (error != null) {
                        if (userInitiated) {
                            Throwable cause = error.getCause() != null ? error.getCause() : error;
                            AppDialog.error(primaryStage, "Couldn't check for updates",
                                    cause.getMessage() != null ? cause.getMessage() : "Please check your internet connection.");
                        }
                        return;
                    }
                    sessionManager.session().updateLastCheck = System.currentTimeMillis();
                    boolean skipped = release.version().toString().equals(sessionManager.session().updateSkipVersion);
                    if (UpdateChecker.isNewer(release, current) && (userInitiated || !skipped)) {
                        offerUpdate(release, current);
                    } else if (userInitiated) {
                        AppDialog.show(primaryStage, AppDialog.Kind.SUCCESS, null, "You're up to date",
                                "NextPad " + current + " is the latest version.",
                                java.util.List.of(new AppDialog.Choice("ok", "OK", AppDialog.ButtonStyle.PRIMARY)),
                                "ok", "ok");
                    }
                }));
    }

    private void offerUpdate(UpdateChecker.Release release, Version current) {
        String answer = AppDialog.show(primaryStage, AppDialog.Kind.INFO, null,
                "NextPad " + release.version() + " is available",
                "You have version " + current + ". Download the new version and run the installer; "
                        + "your files and settings are kept.",
                java.util.List.of(
                        new AppDialog.Choice("skip", "Skip This Version", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("later", "Later", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("download", "Download", AppDialog.ButtonStyle.PRIMARY)),
                "download", "later");
        switch (answer) {
            case "download" -> getHostServices().showDocument(UpdateChecker.installerForThisComputer(release)
                    .map(UpdateChecker.Asset::downloadUrl)
                    .orElse(release.pageUrl())); // no installer for this platform: open the release page
            case "skip" -> sessionManager.session().updateSkipVersion = release.version().toString();
            default -> { }
        }
    }

    private javafx.scene.control.Hyperlink aboutLink(String text, String url) {
        javafx.scene.control.Hyperlink link = new javafx.scene.control.Hyperlink(text);
        link.setOnAction(e -> getHostServices().showDocument(url));
        return link;
    }

    /** Confirmations that should not interrupt (e.g. "File saved") appear as a short toast. */
    private void showNotification(String message) {
        Toast.success(primaryStage, message);
    }

    private void loadPlugins() {
        try {
            pluginLoader.loadPlugins();
            System.out.println("Loaded " + pluginLoader.getLoadedPlugins().size() + " plugins");
        } catch (Exception e) {
            System.err.println("Failed to load plugins: " + e.getMessage());
        }
    }

    private void setupStatusBarUpdates() {
        // Update status bar when editor tab changes
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> refreshActiveTabStatus());
    }

    /** The status bar for the active tab: text fields, a drawing summary, or a locked note. */
    private void refreshActiveTabStatus() {
        var newTab = tabPane.getSelectionModel().getSelectedItem();
        {
            if (newTab == null) {
                statusBar.showDrawingStatus(""); // nothing open: empty status bar
            }
            Document active = tabPane.getDocument(newTab);
            if (active != null && active.isLocked()) {
                statusBar.showDrawingStatus("Secure note \u00B7 locked");
            } else if (newTab != null) {
                CodeEditor editor = tabPane.getActiveEditor();
                DrawingPane drawing = tabPane.getActiveDrawing();
                if (editor != null) {
                    statusBar.showTextStatus();
                    attachStatusBarListeners(editor);
                    updateStatusBar();
                } else if (drawing != null) {
                    // Drawings show a summary (shapes, selection, tool) instead of text-file fields.
                    drawing.setOnStatusChange(() -> {
                        if (tabPane.getActiveDrawing() == drawing) {
                            statusBar.showDrawingStatus(drawing.statusText());
                        }
                    });
                    statusBar.showDrawingStatus(drawing.statusText());
                }
            }
        }
        secureNotes.refreshStatus();
    }

    private final java.util.Set<CodeEditor> statusBarEditors =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** Keeps the status bar in sync with an editor; attached once, only reports while it is active. */
    private void attachStatusBarListeners(CodeEditor editor) {
        if (!statusBarEditors.add(editor)) {
            return; // already attached
        }
        editor.caretPositionProperty().addListener((obs, oldPos, newPos) -> {
            if (tabPane.getActiveEditor() == editor) {
                var position = editor.getCursorPosition();
                statusBar.updatePosition(position.line(), position.column());
            }
        });
        editor.textProperty().addListener((obs, oldText, newText) -> {
            if (tabPane.getActiveEditor() == editor) {
                sizeAndTasksRefresh.playFromStart(); // after a typing pause, not on every key
            }
        });
    }

    /** File size and task counts scan the whole text, so they refresh 150 ms after typing stops. */
    private final javafx.animation.PauseTransition sizeAndTasksRefresh = createSizeAndTasksRefresh();

    private javafx.animation.PauseTransition createSizeAndTasksRefresh() {
        var pause = new javafx.animation.PauseTransition(javafx.util.Duration.millis(150));
        pause.setOnFinished(e -> {
            CodeEditor editor = tabPane.getActiveEditor();
            if (editor != null && editor.getDocumentModel() != null) {
                statusBar.updateFileSize(editor.getDocumentModel().getSize());
                int[] tasks = editor.taskCounts();
                statusBar.updateTasks(tasks[0], tasks[1]);
            }
        });
        return pause;
    }

    private void updateStatusBar() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null && activeEditor.getDocumentModel() != null) {
            Document doc = activeEditor.getDocumentModel();

            // Update cursor position
            var pos = activeEditor.getCursorPosition();
            statusBar.updatePosition(pos.line(), pos.column());

            // Update file info
            statusBar.updateEncoding(doc.getEncoding().name());
            statusBar.updateLineEnding(doc.getLineEnding().getDisplayName());
            statusBar.updateLanguage(doc.getLanguage().getDisplayName());
            statusBar.updateFileSize(doc.getSize());
            int[] tasks = activeEditor.taskCounts();
            statusBar.updateTasks(tasks[0], tasks[1]);
        }
    }

    private void zoomIn() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.zoomIn();
        } else if (tabPane.getActiveDrawing() != null) {
            tabPane.getActiveDrawing().zoomIn();
        }
    }

    private void zoomOut() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.zoomOut();
        } else if (tabPane.getActiveDrawing() != null) {
            tabPane.getActiveDrawing().zoomOut();
        }
    }

    private void resetZoom() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.resetZoom();
        } else if (tabPane.getActiveDrawing() != null) {
            tabPane.getActiveDrawing().resetZoom();
        }
    }
}
