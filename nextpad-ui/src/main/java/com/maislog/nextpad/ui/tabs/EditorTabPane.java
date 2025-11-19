package com.maislog.nextpad.ui.tabs;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.tab.TabManager;
import com.maislog.nextpad.ui.editor.CodeEditor;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

import java.util.HashMap;
import java.util.Map;

/**
 * Tab pane for managing editor tabs.
 */
public class EditorTabPane extends TabPane {
    private final TabManager tabManager;
    private final Map<Tab, CodeEditor> editorMap;

    public EditorTabPane(TabManager tabManager) {
        this.tabManager = tabManager;
        this.editorMap = new HashMap<>();

        setTabClosingPolicy(TabClosingPolicy.ALL_TABS);

        // Listen to tab selection changes
        getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> {
            if (newIndex != null && newIndex.intValue() >= 0) {
                tabManager.setActiveIndex(newIndex.intValue());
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
        tab.setText(document.getFileName());
        tab.setContent(editor);

        // Update tab title when document is modified
        document.setModified(false); // Reset modified state
        editor.textProperty().addListener((obs, oldText, newText) -> {
            updateTabTitle(tab, document);
        });

        // Store tab reference in document user data for external updates
        tab.setUserData(document);

        // Handle tab close
        tab.setOnCloseRequest(event -> {
            if (document.isModified()) {
                // TODO: Show confirmation dialog
                // For now, just allow close
            }
            int index = getTabs().indexOf(tab);
            tabManager.closeDocument(index);
            editorMap.remove(tab);
        });

        editorMap.put(tab, editor);
        getTabs().add(tab);
        getSelectionModel().select(tab);

        return tab;
    }

    /**
     * Updates the tab title to show modified indicator.
     */
    private void updateTabTitle(Tab tab, Document document) {
        String title = document.getFileName();
        if (document.isModified()) {
            title = "● " + title;
        }
        tab.setText(title);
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
        tabManager.closeAll();
    }
}
