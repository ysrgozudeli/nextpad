package com.maislog.nextpad.plugin.api;

import javafx.scene.Node;

/**
 * Provides plugins access to the editor functionality.
 */
public interface EditorContext {
    /**
     * Gets the current text content from the active editor.
     */
    String getText();

    /**
     * Sets the text content in the active editor.
     */
    void setText(String text);

    /**
     * Gets the selected text in the active editor.
     */
    String getSelectedText();

    /**
     * Replaces the selected text in the active editor.
     */
    void replaceSelection(String text);

    /**
     * Adds a menu item to the application menu.
     *
     * @param path Menu path (e.g., "Tools/My Plugin/Action")
     * @param action The action to execute when clicked
     */
    void addMenuItem(String path, Runnable action);

    /**
     * Adds a sidebar panel to the editor.
     *
     * @param title The title of the sidebar panel
     * @param node The JavaFX node to display
     */
    void addSidebar(String title, Node node);

    /**
     * Shows a notification message to the user.
     */
    void showNotification(String message);

    /**
     * Shows an error message to the user.
     */
    void showError(String message);
}
