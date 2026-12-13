package com.maislog.nextpad;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.drawing.DrawingData;
import com.maislog.nextpad.core.tab.TabManager;
import com.maislog.nextpad.core.tools.CronExplainer;
import com.maislog.nextpad.core.tools.JwtDecoder;
import com.maislog.nextpad.plugin.loader.PluginLoader;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.menu.AppMenuBar;
import com.maislog.nextpad.ui.statusbar.StatusBar;
import com.maislog.nextpad.ui.tabs.EditorTabPane;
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
    private Stage primaryStage;
    private PluginLoader pluginLoader;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;

        // Initialize core components
        tabManager = new TabManager();
        pluginLoader = new PluginLoader();

        // Initialize UI components
        menuBar = new AppMenuBar();
        toolBar = new AppToolBar();
        tabPane = new EditorTabPane(tabManager);
        statusBar = new StatusBar();

        // Setup menu and toolbar actions
        setupMenuActions();
        setupToolBarActions();

        // Create main layout
        BorderPane root = new BorderPane();
        VBox topContainer = new VBox(menuBar, toolBar);
        root.setTop(topContainer);
        root.setCenter(tabPane);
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
        primaryStage.show();

        // Create initial empty document
        createNewDocument();

        // Load plugins
        loadPlugins();

        // Update status bar periodically
        setupStatusBarUpdates();
    }

    private void setupMenuActions() {
        // File menu
        menuBar.getMenuItem("File", "New").setOnAction(e -> createNewDocument());
        menuBar.getMenuItem("File", "New Drawing").setOnAction(e -> createNewDrawing());
        menuBar.getMenuItem("File", "Open").setOnAction(e -> openFile());
        menuBar.getMenuItem("File", "Save").setOnAction(e -> saveFile());
        menuBar.getMenuItem("File", "Save As").setOnAction(e -> saveFileAs());
        menuBar.getMenuItem("File", "Close Tab").setOnAction(e -> closeCurrentTab());
        menuBar.getMenuItem("File", "Exit").setOnAction(e -> exit());

        // Edit menu actions would be connected to the editor
        // For now, they will use default behavior

        // View menu - Zoom controls
        menuBar.getMenuItem("View", "Zoom In").setOnAction(e -> zoomIn());
        menuBar.getMenuItem("View", "Zoom Out").setOnAction(e -> zoomOut());
        menuBar.getMenuItem("View", "Reset Zoom").setOnAction(e -> resetZoom());

        // Tools menu
        menuBar.getMenuItem("Tools", "Drawing").setOnAction(e -> createNewDrawing());
        menuBar.getMenuItem("Tools", "Decode JWT").setOnAction(e -> decodeJwt());
        menuBar.getMenuItem("Tools", "Explain Cron").setOnAction(e -> explainCron());
        menuBar.getMenuItem("Tools", "Mermaid Preview").setOnAction(e -> toggleMermaidPreview());

        // Help menu
        menuBar.getMenuItem("Help", "About").setOnAction(e -> showAbout());
    }

    private void setupToolBarActions() {
        // Connect toolbar buttons to actions
        toolBar.getNewButton().setOnAction(e -> createNewDocument());
        toolBar.getOpenButton().setOnAction(e -> openFile());
        toolBar.getSaveButton().setOnAction(e -> saveFile());
        toolBar.getSaveAllButton().setOnAction(e -> saveAllFiles());
        toolBar.getNewDrawingButton().setOnAction(e -> createNewDrawing());
        toolBar.getMermaidButton().setOnAction(e -> toggleMermaidPreview());
        toolBar.getJwtButton().setOnAction(e -> decodeJwt());
        toolBar.getCronButton().setOnAction(e -> explainCron());
    }

    private void createNewDocument() {
        Document doc = tabManager.createNewDocument();
        var tab = tabPane.createTab(doc);
        CodeEditor editor = tabPane.getEditor(tab);
        if (editor != null) {
            attachStatusBarListeners(editor);
            updateStatusBar();
        }
    }

    private void toggleMermaidPreview() {
        if (tabPane.getActiveEditor() == null) {
            showError("Open a text tab containing a Mermaid diagram first.");
        } else {
            tabPane.toggleMermaidPreview();
        }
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

        File file = fileChooser.showOpenDialog(primaryStage);

        if (file != null) {
            try {
                String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                Document doc = new Document(content, file.toPath());
                doc.setModified(false);

                if (DrawingData.isDrawingFile(file.getName())) {
                    try {
                        DrawingData.fromJson(content); // validate before opening a tab
                    } catch (IllegalArgumentException ex) {
                        showError(ex.getMessage());
                        return;
                    }
                    tabManager.addDocument(doc);
                    tabPane.createDrawingTab(doc);
                    return;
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

            } catch (IOException e) {
                showError("Failed to open file: " + e.getMessage());
            }
        }
    }

    private void saveFile() {
        Document doc = tabPane.getActiveDocument();
        if (doc == null) {
            return;
        }

        if (doc.getFilePath() == null) {
            saveFileAs();
        } else {
            try {
                Files.writeString(doc.getFilePath(), doc.getContent(), doc.getEncoding());
                doc.setModified(false);
                tabPane.updateActiveTabTitle();
                showNotification("File saved: " + doc.getFileName());
            } catch (IOException e) {
                showError("Failed to save file: " + e.getMessage());
            }
        }
    }

    private void saveFileAs() {
        Document doc = tabPane.getActiveDocument();
        if (doc == null) {
            return;
        }
        boolean drawing = tabPane.isDrawingTab(tabPane.getSelectionModel().getSelectedItem());

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Save As");
        if (drawing) {
            fileChooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("NextPad Drawing", "*." + DrawingData.FILE_EXTENSION));
            fileChooser.setInitialFileName(doc.getFileName() + "." + DrawingData.FILE_EXTENSION);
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

        File file = fileChooser.showSaveDialog(primaryStage);
        if (file != null && drawing && !DrawingData.isDrawingFile(file.getName())) {
            file = new File(file.getParentFile(), file.getName() + "." + DrawingData.FILE_EXTENSION);
        }

        if (file != null) {
            try {
                Files.writeString(file.toPath(), doc.getContent(), doc.getEncoding());
                doc.setFilePath(file.toPath());
                doc.setModified(false);
                tabPane.updateActiveTabTitle();
                showNotification("File saved: " + doc.getFileName());
            } catch (IOException e) {
                showError("Failed to save file: " + e.getMessage());
            }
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
                        Files.writeString(doc.getFilePath(), doc.getContent(), doc.getEncoding());
                        doc.setModified(false);
                        savedCount++;
                    } catch (IOException e) {
                        showError("Failed to save " + doc.getFileName() + ": " + e.getMessage());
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

    private void closeCurrentTab() {
        int selectedIndex = tabPane.getSelectionModel().getSelectedIndex();
        if (selectedIndex >= 0) {
            tabPane.getTabs().remove(selectedIndex);
        }
    }

    private void exit() {
        if (tabManager.hasModifiedDocuments()) {
            // TODO: Show confirmation dialog
        }
        primaryStage.close();
    }

    /**
     * Tools > Decode JWT: decodes the selected token (or the one under the cursor)
     * and shows the result in a new tab.
     */
    private void decodeJwt() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            showError("Open a tab containing a JWT first.");
            return;
        }
        String selected = editor.getSelectedText();
        Optional<String> token = selected.isBlank()
                ? JwtDecoder.findToken(editor.getText(), editor.getCaretPosition())
                : Optional.of(JwtDecoder.findToken(selected, -1).orElse(selected));
        if (token.isEmpty()) {
            showError("No JWT found. Select a token or put the cursor on one.");
            return;
        }
        try {
            openGeneratedDocument("JWT decoded", new JwtDecoder().decode(token.get()));
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
        }
    }

    /**
     * Tools > Explain Cron: explains the selected cron expression (or the line under the cursor)
     * and lists its next runs in a new tab.
     */
    private void explainCron() {
        CodeEditor editor = tabPane.getActiveEditor();
        if (editor == null) {
            showError("Open a tab containing a cron expression first.");
            return;
        }
        String selected = editor.getSelectedText();
        String text = selected.isBlank()
                ? editor.getParagraph(editor.getCurrentParagraph()).getText()
                : selected;
        try {
            openGeneratedDocument("Cron explained", new CronExplainer().explain(text));
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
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

    private void showAbout() {
        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.INFORMATION
        );
        alert.setTitle("About NextPad");
        alert.setHeaderText("NextPad v1.0");
        alert.setContentText("A lightweight, cross-platform text editor built with Java 21 and JavaFX.\n\n" +
                "© 2024 Y.G.");
        alert.showAndWait();
    }

    private void showError(String message) {
        javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                javafx.scene.control.Alert.AlertType.ERROR
        );
        alert.setTitle("Error");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showNotification(String message) {
        // For now, just print to console
        // TODO: Implement a proper notification system
        System.out.println("[INFO] " + message);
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
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null) {
                CodeEditor editor = tabPane.getActiveEditor();
                if (editor != null) {
                    attachStatusBarListeners(editor);
                    updateStatusBar();
                }
            }
        });
    }

    private void attachStatusBarListeners(CodeEditor editor) {
        // Remove any existing listeners by using a single listener per editor instance
        editor.caretPositionProperty().addListener((obs, oldPos, newPos) -> {
            var position = editor.getCursorPosition();
            statusBar.updatePosition(position.line(), position.column());
        });

        // Update file size when text changes
        editor.textProperty().addListener((obs, oldText, newText) -> {
            if (editor.getDocumentModel() != null) {
                statusBar.updateFileSize(editor.getDocumentModel().getSize());
            }
        });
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
        }
    }

    private void zoomIn() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.zoomIn();
        }
    }

    private void zoomOut() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.zoomOut();
        }
    }

    private void resetZoom() {
        CodeEditor activeEditor = tabPane.getActiveEditor();
        if (activeEditor != null) {
            activeEditor.resetZoom();
        }
    }
}
