package com.maislog.nextpad.ui.tabs;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.tab.TabManager;
import com.maislog.nextpad.ui.drawing.DrawingPane;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.preview.MermaidPreview;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

import java.util.HashMap;
import java.util.Map;

/**
 * Tab pane for managing editor tabs.
 */
public class EditorTabPane extends TabPane {
    private static final String MODIFIED_STYLE_CLASS = "modified";
    private final TabManager tabManager;
    private final Map<Tab, CodeEditor> editorMap;
    private final Map<Tab, Runnable> previewDisposers = new HashMap<>();
    private final Map<Tab, DrawingPane> drawingMap = new HashMap<>();

    public EditorTabPane(TabManager tabManager) {
        this.tabManager = tabManager;
        this.editorMap = new HashMap<>();

        setTabClosingPolicy(TabClosingPolicy.ALL_TABS);
        getStylesheets().add(getClass().getResource("/tabs.css").toExternalForm());

        // Listen to tab selection changes
        getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> {
            if (newIndex != null && newIndex.intValue() >= 0) {
                tabManager.setActiveIndex(newIndex.intValue());
            }
        });

        // Put the cursor in the editor whenever a tab becomes active (new file, open, switch),
        // so the user can type or paste immediately without clicking into it.
        getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null) {
                focusEditor(newTab);
            }
        });
    }

    /**
     * Creates a new editor tab for a document.
     */
    public Tab createTab(Document document) {
        CodeEditor editor = new CodeEditor();
        editor.bindDocument(document);

        Tab tab = new Tab();
        tab.setContent(editor);
        updateTabTitle(tab, document);

        // Update tab title when document is modified
        document.setModified(false); // Reset modified state
        editor.textProperty().addListener((obs, oldText, newText) -> {
            updateTabTitle(tab, document);
        });

        // Store tab reference in document user data for external updates
        tab.setUserData(document);

        installCloseHandler(tab, document);

        editorMap.put(tab, editor);
        getTabs().add(tab);
        getSelectionModel().select(tab);
        focusEditor(tab); // also covers the case where the tab was already selected (e.g. the first tab)

        return tab;
    }

    /**
     * Creates a drawing tab for a document holding .npdraw JSON.
     *
     * @throws IllegalArgumentException if the document is not a valid drawing
     */
    public Tab createDrawingTab(Document document) {
        DrawingPane drawing = new DrawingPane(document);
        Tab tab = new Tab();
        tab.setContent(drawing);
        tab.setUserData(document);
        document.setModified(false);
        updateTabTitle(tab, document);
        drawing.setOnChange(() -> updateTabTitle(tab, document));
        installCloseHandler(tab, document);

        drawingMap.put(tab, drawing);
        getTabs().add(tab);
        getSelectionModel().select(tab);
        focusEditor(tab);
        return tab;
    }

    private void installCloseHandler(Tab tab, Document document) {
        tab.setOnCloseRequest(event -> {
            if (document.isModified()) {
                // TODO: Show confirmation dialog
                // For now, just allow close
            }
            int index = getTabs().indexOf(tab);
            tabManager.closeDocument(index);
            Runnable disposePreview = previewDisposers.remove(tab);
            if (disposePreview != null) {
                disposePreview.run();
            }
            editorMap.remove(tab);
            drawingMap.remove(tab);
        });
    }

    /**
     * The document shown in a tab (text or drawing).
     */
    public Document getDocument(Tab tab) {
        return tab != null && tab.getUserData() instanceof Document document ? document : null;
    }

    /**
     * The document of the active tab (text or drawing).
     */
    public Document getActiveDocument() {
        return getDocument(getSelectionModel().getSelectedItem());
    }

    /**
     * Whether a tab is a drawing tab.
     */
    public boolean isDrawingTab(Tab tab) {
        return drawingMap.containsKey(tab);
    }

    /**
     * Shows or hides a live Mermaid diagram preview next to the active tab's editor.
     *
     * @return true if the preview is now shown, false if it was closed (or there is no tab)
     */
    public boolean toggleMermaidPreview() {
        Tab tab = getSelectionModel().getSelectedItem();
        CodeEditor editor = tab == null ? null : editorMap.get(tab);
        if (editor == null) {
            return false;
        }

        Runnable disposePreview = previewDisposers.remove(tab);
        if (disposePreview != null) {
            disposePreview.run();
            tab.setContent(editor);
            focusEditor(tab);
            return false;
        }

        MermaidPreview preview = new MermaidPreview();
        SplitPane split = new SplitPane(editor, preview);
        split.setDividerPositions(0.5);
        ChangeListener<String> onTextChange = (obs, oldText, newText) -> preview.setText(newText);
        editor.textProperty().addListener(onTextChange);
        preview.renderNow(editor.getText());
        tab.setContent(split);

        previewDisposers.put(tab, () -> {
            editor.textProperty().removeListener(onTextChange);
            split.getItems().clear(); // release the editor so it can go back into the tab
        });
        focusEditor(tab);
        return true;
    }

    /**
     * Whether the active tab currently shows a Mermaid preview.
     */
    public boolean isMermaidPreviewShown() {
        Tab tab = getSelectionModel().getSelectedItem();
        return tab != null && previewDisposers.containsKey(tab);
    }

    /**
     * Gives keyboard focus to the editor of the given tab. Deferred so it runs after the
     * tab content is attached to the scene and after the menu/toolbar action that triggered it.
     */
    private void focusEditor(Tab tab) {
        javafx.application.Platform.runLater(() -> {
            CodeEditor editor = editorMap.get(tab);
            DrawingPane drawing = drawingMap.get(tab);
            if (editor != null && editor.getScene() != null) {
                editor.requestFocus();
            } else if (drawing != null && drawing.getScene() != null) {
                drawing.focusCanvas();
            }
        });
    }

    /**
     * Updates the tab title to show modified indicator.
     */
    private void updateTabTitle(Tab tab, Document document) {
        String title = document.getFileName();
        if (document.isModified()) {
            title = "● " + title;
            if (!tab.getStyleClass().contains(MODIFIED_STYLE_CLASS)) {
                tab.getStyleClass().add(MODIFIED_STYLE_CLASS); // bold title, see tabs.css
            }
        } else {
            tab.getStyleClass().remove(MODIFIED_STYLE_CLASS);
        }
        tab.setText(title);
    }

    /**
     * Refreshes every tab title (e.g. after Save All).
     */
    public void refreshAllTabTitles() {
        for (Tab tab : getTabs()) {
            if (tab.getUserData() instanceof Document document) {
                updateTabTitle(tab, document);
            }
        }
    }

    /**
     * Gets the editor for a specific tab.
     */
    public CodeEditor getEditor(Tab tab) {
        return editorMap.get(tab);
    }

    /**
     * Gets the currently active editor.
     */
    public CodeEditor getActiveEditor() {
        Tab selectedTab = getSelectionModel().getSelectedItem();
        return selectedTab != null ? editorMap.get(selectedTab) : null;
    }

    /**
     * Updates the title of the active tab.
     * Useful when the document's file path changes (e.g., after Save As).
     */
    public void updateActiveTabTitle() {
        Tab selectedTab = getSelectionModel().getSelectedItem();
        if (selectedTab != null && selectedTab.getUserData() instanceof Document document) {
            updateTabTitle(selectedTab, document);
        }
    }

    /**
     * Closes all tabs.
     */
    public void closeAllTabs() {
        getTabs().clear();
        editorMap.clear();
        drawingMap.clear();
        tabManager.closeAll();
    }
}
