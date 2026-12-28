package com.maislog.nextpad.ui.menu;

import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.KeyCombination;

/**
 * Main application menu bar.
 */
public class AppMenuBar extends MenuBar {

    private javafx.scene.control.CheckMenuItem showAllCharactersItem;
    private javafx.scene.control.CheckMenuItem wordWrapItem;
    private javafx.scene.control.CheckMenuItem showChangedLinesItem;
    private Menu recentFilesMenu;

    public AppMenuBar() {
        createMenus();
    }

    private void createMenus() {
        // File Menu
        Menu fileMenu = new Menu("File");
        MenuItem newItem = createMenuItem("New", "Ctrl+N");
        MenuItem newDrawingItem = createMenuItem("New Drawing", "Ctrl+Shift+N");
        MenuItem openItem = createMenuItem("Open", "Ctrl+O");
        MenuItem importNppItem = createMenuItem("Import Notepad++ Session...", null);
        MenuItem saveItem = createMenuItem("Save", "Ctrl+S");
        MenuItem saveAsItem = createMenuItem("Save As", "Ctrl+Shift+S");
        MenuItem newSecureItem = createMenuItem("New Secure Note", null);
        MenuItem protectItem = createMenuItem("Protect with Password...", "Ctrl+Shift+P");
        MenuItem lockItem = createMenuItem("Lock Secure Notes", "Ctrl+Shift+L");
        MenuItem closeItem = createMenuItem("Close Tab", "Ctrl+W");
        MenuItem reopenClosedItem = createMenuItem("Reopen Closed Tab", "Shortcut+Shift+T");
        MenuItem exitItem = createMenuItem("Exit", "Alt+F4");

        recentFilesMenu = new Menu("Recent Files"); // filled by the application

        fileMenu.getItems().addAll(
                newItem, newDrawingItem, openItem, recentFilesMenu, importNppItem,
                new SeparatorMenuItem(),
                saveItem, saveAsItem,
                new SeparatorMenuItem(),
                newSecureItem, protectItem, lockItem,
                new SeparatorMenuItem(),
                closeItem, reopenClosedItem,
                new SeparatorMenuItem(),
                exitItem
        );

        // Edit Menu
        Menu editMenu = new Menu("Edit");
        MenuItem undoItem = createMenuItem("Undo", "Ctrl+Z");
        MenuItem redoItem = createMenuItem("Redo", "Ctrl+Y");
        MenuItem cutItem = createMenuItem("Cut", "Ctrl+X");
        MenuItem copyItem = createMenuItem("Copy", "Ctrl+C");
        MenuItem pasteItem = createMenuItem("Paste", "Ctrl+V");
        MenuItem selectAllItem = createMenuItem("Select All", "Ctrl+A");

        editMenu.getItems().addAll(
                undoItem, redoItem,
                new SeparatorMenuItem(),
                cutItem, copyItem, pasteItem,
                new SeparatorMenuItem(),
                selectAllItem
        );

        // Search Menu
        Menu searchMenu = new Menu("Search");
        MenuItem findItem = createMenuItem("Find", "Ctrl+F");
        MenuItem replaceItem = createMenuItem("Replace", "Ctrl+H");
        MenuItem findNextItem = createMenuItem("Find Next", "F3");
        MenuItem findPreviousItem = createMenuItem("Find Previous", "Shift+F3");

        searchMenu.getItems().addAll(findItem, replaceItem, new SeparatorMenuItem(), findNextItem, findPreviousItem);

        // View Menu
        Menu viewMenu = new Menu("View");
        MenuItem zoomInItem = createMenuItem("Zoom In", "Ctrl+Plus");
        MenuItem zoomOutItem = createMenuItem("Zoom Out", "Ctrl+Minus");
        MenuItem resetZoomItem = createMenuItem("Reset Zoom", "Ctrl+0");

        showAllCharactersItem = new javafx.scene.control.CheckMenuItem("Show All Characters");
        wordWrapItem = new javafx.scene.control.CheckMenuItem("Word Wrap");
        wordWrapItem.setAccelerator(KeyCombination.valueOf("Alt+Z"));
        showChangedLinesItem = new javafx.scene.control.CheckMenuItem("Show Changed Lines");

        viewMenu.getItems().addAll(zoomInItem, zoomOutItem, resetZoomItem, new SeparatorMenuItem(),
                wordWrapItem, showAllCharactersItem, showChangedLinesItem);

        // Tools Menu
        Menu toolsMenu = new Menu("Tools");
        MenuItem drawingItem = createMenuItem("Drawing", null); // same as File > New Drawing
        MenuItem newChecklistItem = createMenuItem("New Checklist", null);
        // Ctrl+Enter is handled by the editor itself; shown here so people can find it.
        MenuItem toggleTaskItem = createMenuItem("Toggle Checklist Item", "Shortcut+Enter");
        MenuItem decodeJwtItem = createMenuItem("Decode JWT", "Ctrl+Shift+J");
        MenuItem insertPasswordItem = createMenuItem("Insert Strong Password", "Ctrl+Shift+K");
        MenuItem settingsItem = createMenuItem("Settings", "Ctrl+,");

        MenuItem explainCronItem = createMenuItem("Explain Cron", "Ctrl+Shift+E");
        MenuItem formatJsonItem = createMenuItem("Format JSON", "Ctrl+Shift+B");
        MenuItem minifyJsonItem = createMenuItem("Minify JSON", null);
        MenuItem mermaidPreviewItem = createMenuItem("Mermaid Preview", "Ctrl+Shift+M");
        MenuItem markdownPreviewItem = createMenuItem("Markdown Preview", "Ctrl+Shift+V");
        MenuItem drawOnScreenItem = createMenuItem("Draw on Screen", "Ctrl+Shift+H");

        toolsMenu.getItems().addAll(drawingItem, new SeparatorMenuItem(), newChecklistItem, toggleTaskItem, new SeparatorMenuItem(), formatJsonItem, minifyJsonItem, decodeJwtItem, explainCronItem, insertPasswordItem, mermaidPreviewItem, markdownPreviewItem,
                new SeparatorMenuItem(), drawOnScreenItem,
                new SeparatorMenuItem(), settingsItem);

        // Help Menu
        Menu helpMenu = new Menu("Help");
        MenuItem aboutItem = createMenuItem("About", null);

        MenuItem updatesItem = createMenuItem("Check for Updates...", null);
        helpMenu.getItems().addAll(updatesItem, new SeparatorMenuItem(), aboutItem);

        getMenus().addAll(fileMenu, editMenu, searchMenu, viewMenu, toolsMenu, helpMenu);
    }

    private MenuItem createMenuItem(String text, String accelerator) {
        MenuItem item = new MenuItem(text);
        if (accelerator != null) {
            item.setAccelerator(KeyCombination.valueOf(accelerator));
        }
        return item;
    }

    /**
     * Gets a menu item by its text for setting actions.
     */
    /** File > Recent Files; the application fills it. */
    public Menu getRecentFilesMenu() {
        return recentFilesMenu;
    }

    /** View > Show All Characters (spaces, tabs, line ends). */
    public javafx.scene.control.CheckMenuItem getShowAllCharactersItem() {
        return showAllCharactersItem;
    }

    /** View > Word Wrap (Alt+Z). */
    public javafx.scene.control.CheckMenuItem getWordWrapItem() {
        return wordWrapItem;
    }

    /** View > Show Changed Lines: a stripe beside the lines changed since the last save. */
    public javafx.scene.control.CheckMenuItem getShowChangedLinesItem() {
        return showChangedLinesItem;
    }

    public MenuItem getMenuItem(String menuText, String itemText) {
        for (Menu menu : getMenus()) {
            if (menu.getText().equals(menuText)) {
                for (var item : menu.getItems()) {
                    if (item instanceof MenuItem menuItem &&
                        menuItem.getText() != null &&
                        menuItem.getText().equals(itemText)) {
                        return menuItem;
                    }
                }
            }
        }
        return null;
    }
}
