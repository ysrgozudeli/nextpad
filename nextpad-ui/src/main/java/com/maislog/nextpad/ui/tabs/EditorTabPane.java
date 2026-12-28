package com.maislog.nextpad.ui.tabs;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.tab.TabManager;
import com.maislog.nextpad.ui.drawing.DrawingPane;
import com.maislog.nextpad.ui.editor.CodeEditor;
import com.maislog.nextpad.ui.preview.MarkdownPreview;
import com.maislog.nextpad.ui.preview.MermaidPreview;
import com.maislog.nextpad.ui.preview.WebPreview;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Tab pane for managing editor tabs.
 */
public class EditorTabPane extends TabPane {
    private static final String MODIFIED_STYLE_CLASS = "modified";
    private final TabManager tabManager;
    private final Map<Tab, CodeEditor> editorMap;
    private final Map<Tab, OpenPreview> previews = new HashMap<>();
    private final Map<Tab, DrawingPane> drawingMap = new HashMap<>();
    /** Decides whether a tab may close (e.g. asks to save unsaved changes). */
    private java.util.function.Predicate<Tab> closeGuard = tab -> true;
    /** Opens links clicked in a Markdown preview. */
    private Consumer<String> linkOpener = url -> { };
    /** When each tab was last on screen (epoch millis); used to auto-close tabs nobody looks at. */
    private final Map<Tab, Long> lastViewed = new HashMap<>();
    private final java.util.Set<Tab> pinned = new java.util.HashSet<>();
    private Consumer<Tab> onTabClosed = tab -> { };

    /** The kinds of live preview a text tab can show next to its editor. */
    public enum PreviewKind { MERMAID, MARKDOWN }

    /** A preview shown in a tab, and how to take it down again. */
    private record OpenPreview(PreviewKind kind, Runnable dispose) { }

    public EditorTabPane(TabManager tabManager) {
        this.tabManager = tabManager;
        this.editorMap = new HashMap<>();

        setTabClosingPolicy(TabClosingPolicy.ALL_TABS);
        setTabDragPolicy(TabDragPolicy.REORDER); // drag tabs to change their order
        getStylesheets().add(getClass().getResource("/tabs.css").toExternalForm());

        // Listen to tab selection changes
        getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> {
            if (newIndex != null && newIndex.intValue() >= 0) {
                tabManager.setActiveIndex(newIndex.intValue());
            }
        });

        // However a tab disappears (close button, Ctrl+W, close all), release what belongs to it.
        // Deferred: dragging a tab to a new position removes and re-adds it, which is not a close.
        getTabs().addListener((javafx.collections.ListChangeListener<Tab>) change -> {
            List<Tab> removed = new java.util.ArrayList<>();
            while (change.next()) {
                removed.addAll(change.getRemoved());
            }
            javafx.application.Platform.runLater(() -> {
                for (Tab tab : removed) {
                    if (!getTabs().contains(tab)) {
                        releaseTab(tab);
                    }
                }
                syncDocumentOrder();
            });
        });

        // Middle-click on a tab closes it. Handled here because tab headers are rebuilt when reordered.
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_CLICKED, e -> {
            if (e.getButton() != javafx.scene.input.MouseButton.MIDDLE || !(e.getTarget() instanceof javafx.scene.Node node)) {
                return;
            }
            while (node != null && !node.getStyleClass().contains("tab")) {
                node = node.getParent();
            }
            if (node != null && node.getParent() != null) {
                int index = node.getParent().getChildrenUnmodifiable().indexOf(node); // headers are in tab order
                if (index >= 0 && index < getTabs().size()) {
                    closeTab(getTabs().get(index));
                    e.consume();
                }
            }
        });

        // Put the cursor in the editor whenever a tab becomes active (new file, open, switch),
        // so the user can type or paste immediately without clicking into it.
        getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            long now = System.currentTimeMillis();
            if (oldTab != null && getTabs().contains(oldTab)) {
                lastViewed.put(oldTab, now); // looked at until now
            }
            if (newTab != null) {
                lastViewed.put(newTab, now);
                focusEditor(newTab);
            }
        });
    }

    private boolean showAllCharacters;

    /** View > Show All Characters, for every text tab (open now or later). */
    public void setShowAllCharacters(boolean show) {
        showAllCharacters = show;
        editorMap.values().forEach(editor -> editor.setShowAllCharacters(show));
    }

    private boolean wordWrap;

    /** View > Word Wrap, for every text tab (open now or later). */
    public void setWordWrap(boolean wrap) {
        wordWrap = wrap;
        editorMap.values().forEach(editor -> editor.setWordWrap(wrap));
    }

    private boolean showChangedLines = true;

    /** View > Show Changed Lines, for every text tab (open now or later). */
    public void setShowChangedLines(boolean show) {
        showChangedLines = show;
        editorMap.values().forEach(editor -> editor.setShowChangedLines(show));
    }

    /** A document was saved: its change stripes are compared against the new baseline. */
    public void markDocumentSaved(Document document) {
        for (var tab : editorMap.keySet()) {
            if (getDocument(tab) == document) {
                editorMap.get(tab).markDocumentSaved();
            }
        }
    }

    /** Settings > Editor font: changes every open editor and the ones opened later. */
    public void setEditorFont(String family) {
        CodeEditor.setDefaultFontFamily(family);
        editorMap.values().forEach(editor -> editor.setFontFamily(family));
    }

    /**
     * Creates a new editor tab for a document.
     */
    public Tab createTab(Document document) {
        Tab tab = new Tab();
        // Store tab reference in document user data for external updates
        tab.setUserData(document);
        attachEditor(tab, document);
        document.setModified(false); // Reset modified state
        updateTabTitle(tab, document);

        installCloseHandler(tab, document);

        getTabs().add(tab);
        getSelectionModel().select(tab);
        focusEditor(tab); // also covers the case where the tab was already selected (e.g. the first tab)

        return tab;
    }

    /** A new editor for the document, shown in the tab. Keeps the document's modified flag. */
    private CodeEditor attachEditor(Tab tab, Document document) {
        boolean modified = document.isModified();
        CodeEditor editor = new CodeEditor();
        editor.bindDocument(document);
        document.setModified(modified);
        editor.setShowAllCharacters(showAllCharacters);
        editor.setWordWrap(wordWrap);
        editor.setShowChangedLines(showChangedLines);
        // Update tab title when document is modified
        editor.textProperty().addListener((obs, oldText, newText) -> updateTabTitle(tab, document));
        tab.setContent(editor);
        editorMap.put(tab, editor);
        return editor;
    }

    // ------------------------------------------------------------------ secure notes

    /** A tab for a locked secure note, showing the given lock screen instead of an editor. */
    public Tab createLockedTab(Document document, javafx.scene.Node lockScreen) {
        Tab tab = new Tab();
        tab.setUserData(document);
        tab.setContent(lockScreen);
        updateTabTitle(tab, document);
        installCloseHandler(tab, document);
        getTabs().add(tab);
        getSelectionModel().select(tab);
        focusEditor(tab);
        return tab;
    }

    /** Locks a text tab: its preview closes, its editor goes away and the lock screen takes its place. */
    public void showLocked(Tab tab, javafx.scene.Node lockScreen) {
        OpenPreview preview = previews.remove(tab);
        if (preview != null) {
            preview.dispose().run();
        }
        editorMap.remove(tab);
        tab.setContent(lockScreen);
        updateTabTitle(tab, getDocument(tab));
        if (getSelectionModel().getSelectedItem() == tab) {
            focusEditor(tab);
        }
    }

    /** Unlocks a tab: an editor for its (now decrypted) document replaces the lock screen, fading in. */
    public CodeEditor showUnlocked(Tab tab) {
        Document document = getDocument(tab);
        CodeEditor editor = attachEditor(tab, document);
        updateTabTitle(tab, document);
        javafx.animation.FadeTransition fade = new javafx.animation.FadeTransition(javafx.util.Duration.millis(180), editor);
        fade.setFromValue(0.2);
        fade.setToValue(1);
        fade.play();
        if (getSelectionModel().getSelectedItem() == tab) {
            focusEditor(tab);
        }
        return editor;
    }

    private java.util.function.Function<Tab, List<javafx.scene.control.MenuItem>> tabMenuExtras = tab -> List.of();

    /** Extra items at the top of every tab's right-click menu (e.g. "Protect with Password..."). */
    public void setTabMenuExtras(java.util.function.Function<Tab, List<javafx.scene.control.MenuItem>> extras) {
        this.tabMenuExtras = extras == null ? tab -> List.of() : extras;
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
        lastViewed.put(tab, System.currentTimeMillis());
        // The tab's close button asks the guard first (unsaved changes); cleanup happens in releaseTab.
        tab.setOnCloseRequest(event -> {
            if (!closeGuard.test(tab)) {
                event.consume();
            } else {
                onTabClosed.accept(tab);
            }
        });

        // Right-click menu on the tab, like Notepad++ / VS Code.
        javafx.scene.control.MenuItem close = new javafx.scene.control.MenuItem("Close");
        close.setOnAction(e -> closeTab(tab));
        // "Close Others / to the Right / All" leave pinned tabs open, as browsers and VS Code do.
        javafx.scene.control.MenuItem closeOthers = new javafx.scene.control.MenuItem("Close Others");
        closeOthers.setOnAction(e -> closeTabs(getTabs().stream().filter(t -> t != tab && !isPinned(t)).toList()));
        javafx.scene.control.MenuItem closeRight = new javafx.scene.control.MenuItem("Close Tabs to the Right");
        closeRight.setOnAction(e -> closeTabs(getTabs().subList(getTabs().indexOf(tab) + 1, getTabs().size())
                .stream().filter(t -> !isPinned(t)).toList()));
        javafx.scene.control.MenuItem closeAll = new javafx.scene.control.MenuItem("Close All");
        closeAll.setOnAction(e -> closeTabs(getTabs().stream().filter(t -> !isPinned(t)).toList()));
        javafx.scene.control.MenuItem pin = new javafx.scene.control.MenuItem("Pin Tab");
        pin.setOnAction(e -> setPinned(tab, !isPinned(tab)));
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(
                pin, new javafx.scene.control.SeparatorMenuItem(),
                close, closeOthers, closeRight, new javafx.scene.control.SeparatorMenuItem(), closeAll);
        List<javafx.scene.control.MenuItem> extras = new java.util.ArrayList<>();
        menu.setOnShowing(e -> {
            menu.getItems().removeAll(extras);
            extras.clear();
            List<javafx.scene.control.MenuItem> now = tabMenuExtras.apply(tab);
            if (!now.isEmpty()) {
                extras.addAll(now);
                extras.add(new javafx.scene.control.SeparatorMenuItem());
                menu.getItems().addAll(0, extras);
            }
            int index = getTabs().indexOf(tab);
            pin.setText(isPinned(tab) ? "Unpin Tab" : "Pin Tab");
            closeOthers.setDisable(getTabs().size() < 2);
            closeRight.setDisable(index < 0 || index == getTabs().size() - 1);
        });
        tab.setContextMenu(menu);
    }

    /** Closes several tabs, asking about each unsaved one; stops if the user cancels. */
    public void closeTabs(List<Tab> tabs) {
        for (Tab tab : new java.util.ArrayList<>(tabs)) {
            if (!closeTab(tab)) {
                return;
            }
        }
    }

    /** Keeps the TabManager's documents in the same order as the tabs on screen. */
    private void syncDocumentOrder() {
        List<Document> order = new java.util.ArrayList<>();
        for (Tab tab : getTabs()) {
            Document document = getDocument(tab);
            if (document != null) {
                order.add(document);
            }
        }
        tabManager.syncWith(order);
        int selected = getSelectionModel().getSelectedIndex();
        if (selected >= 0) {
            tabManager.setActiveIndex(selected);
        }
    }

    private void releaseTab(Tab tab) {
        OpenPreview preview = previews.remove(tab);
        if (preview != null) {
            preview.dispose().run();
        }
        editorMap.remove(tab);
        drawingMap.remove(tab);
        lastViewed.remove(tab);
        pinned.remove(tab);
    }

    /**
     * Sets what decides whether a tab may close, e.g. a "save changes?" dialog.
     */
    public void setCloseGuard(java.util.function.Predicate<Tab> closeGuard) {
        this.closeGuard = closeGuard;
    }

    /**
     * Closes a tab after checking the close guard.
     *
     * @return true if the tab was closed
     */
    public boolean closeTab(Tab tab) {
        if (tab == null || !closeGuard.test(tab)) {
            return false;
        }
        onTabClosed.accept(tab);
        getTabs().remove(tab);
        return true;
    }

    /** Called for every tab the user (or auto-close) closes, before it goes; not when the app quits. */
    public void setOnTabClosed(Consumer<Tab> onTabClosed) {
        this.onTabClosed = onTabClosed == null ? tab -> { } : onTabClosed;
    }

    // ------------------------------------------------------------------ pinning, view times

    public boolean isPinned(Tab tab) {
        return pinned.contains(tab);
    }

    /**
     * A pinned tab moves to the front (after other pinned tabs), loses its close button and is left open by
     * "Close Others/All" and by auto-close. Ctrl+W still closes it.
     */
    public void setPinned(Tab tab, boolean pin) {
        if (pin == isPinned(tab) || !getTabs().contains(tab)) {
            return;
        }
        boolean wasSelected = getSelectionModel().getSelectedItem() == tab;
        if (pin) {
            pinned.add(tab);
        } else {
            pinned.remove(tab);
        }
        tab.setClosable(!pin);
        updateTabGraphic(tab);
        // Pinned tabs first, keeping the order within each group.
        List<Tab> order = new java.util.ArrayList<>(getTabs());
        order.sort(java.util.Comparator.comparing(t -> !isPinned(t))); // stable sort
        if (!order.equals(getTabs())) {
            getTabs().setAll(order); // removed and re-added in one go: not a close (see the tabs listener)
        }
        if (wasSelected) {
            getSelectionModel().select(tab);
        }
    }

    private static javafx.scene.Node pinIcon() {
        javafx.scene.shape.SVGPath pin = new javafx.scene.shape.SVGPath();
        pin.setContent("M4 1 H10 L9 2 V6 L11 8 V9 H7.5 V13 L7 14 L6.5 13 V9 H3 V8 L5 6 V2 Z");
        pin.setFill(javafx.scene.paint.Color.web("#5a6470"));
        pin.setScaleX(0.85);
        pin.setScaleY(0.85);
        return pin;
    }

    /** When the tab was last on screen (epoch millis); now for the selected tab. */
    public long getLastViewed(Tab tab) {
        if (tab == getSelectionModel().getSelectedItem()) {
            return System.currentTimeMillis();
        }
        return lastViewed.getOrDefault(tab, System.currentTimeMillis());
    }

    /** Restores a remembered view time (from the last session). */
    public void setLastViewed(Tab tab, long millis) {
        if (millis > 0) {
            lastViewed.put(tab, millis);
        }
    }

    /** The preview open next to a tab's editor, or null. */
    public PreviewKind getPreviewKind(Tab tab) {
        OpenPreview open = previews.get(tab);
        return open == null ? null : open.kind();
    }

    /** Shows the given preview next to the tab's editor, or none (null). The tab must be selected. */
    public void setPreview(Tab tab, PreviewKind kind) {
        PreviewKind current = getPreviewKind(tab);
        if (current == kind || getSelectionModel().getSelectedItem() != tab) {
            return;
        }
        togglePreview(kind != null ? kind : current); // swaps, opens, or closes the current one
    }

    /**
     * The drawing in a tab, or null for text tabs.
     */
    public DrawingPane getDrawing(Tab tab) {
        return drawingMap.get(tab);
    }

    /**
     * The drawing in the active tab, or null.
     */
    public DrawingPane getActiveDrawing() {
        return getDrawing(getSelectionModel().getSelectedItem());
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

    /** Sets what happens when a link in a Markdown preview is clicked (receives the absolute URL). */
    public void setLinkOpener(Consumer<String> linkOpener) {
        this.linkOpener = linkOpener == null ? url -> { } : linkOpener;
    }

    /**
     * Shows or hides a live preview of the given kind next to the active tab's editor.
     * If the tab shows the other kind of preview, it is swapped.
     *
     * @return true if the preview is now shown, false if it was closed (or there is no text tab)
     */
    public boolean togglePreview(PreviewKind kind) {
        Tab tab = getSelectionModel().getSelectedItem();
        CodeEditor editor = tab == null ? null : editorMap.get(tab);
        if (editor == null) {
            return false;
        }

        OpenPreview open = previews.remove(tab);
        if (open != null) {
            open.dispose().run();
            tab.setContent(editor);
            if (open.kind() == kind) {
                focusEditor(tab);
                return false;
            }
        }

        WebPreview preview = switch (kind) {
            case MERMAID -> new MermaidPreview();
            case MARKDOWN -> new MarkdownPreview(() -> {
                Document document = getDocument(tab);
                return document == null ? null : document.getFilePath();
            }, url -> linkOpener.accept(url));
        };
        SplitPane split = new SplitPane(editor, preview);
        split.setDividerPositions(0.5);
        ChangeListener<String> onTextChange = (obs, oldText, newText) -> preview.setText(newText);
        editor.textProperty().addListener(onTextChange);
        preview.renderNow(editor.getText());
        tab.setContent(split);

        // Markdown: editor and preview scroll together.
        Runnable stopScrollSync = preview instanceof MarkdownPreview markdown ? syncScrolling(editor, markdown) : () -> { };

        previews.put(tab, new OpenPreview(kind, () -> {
            stopScrollSync.run();
            editor.textProperty().removeListener(onTextChange);
            split.getItems().clear(); // release the editor so it can go back into the tab
        }));
        focusEditor(tab);
        return true;
    }

    /**
     * Keeps a Markdown preview at the same place as the editor, both ways: scrolling the editor scrolls
     * the preview to the same source line, and scrolling the preview scrolls the editor. A scroll caused
     * by the other side is not echoed back. Returns the clean-up.
     */
    private Runnable syncScrolling(CodeEditor editor, MarkdownPreview preview) {
        long[] ignoreEditorUntil = {0};
        boolean[] editorMoved = {true}; // true: also sync once at the start
        double[] lastSent = {-1};
        ChangeListener<Double> onEditorScroll = (obs, oldY, newY) -> {
            if (System.currentTimeMillis() >= ignoreEditorUntil[0]) {
                editorMoved[0] = true;
                javafx.application.Platform.requestNextPulse();
            }
        };
        // The editor's top line is only right once the frame has been laid out.
        Runnable afterLayout = () -> {
            if (!editorMoved[0] || editor.getScene() == null) {
                return;
            }
            editorMoved[0] = false;
            double line = editor.topLine();
            if (Math.abs(line - lastSent[0]) > 0.01) {
                lastSent[0] = line;
                preview.scrollToLine(line);
            }
        };
        javafx.scene.Scene scene = getScene();
        editor.estimatedScrollYProperty().addListener(onEditorScroll);
        if (scene != null) {
            scene.addPostLayoutPulseListener(afterLayout);
            javafx.application.Platform.requestNextPulse();
        }
        preview.setOnScrolled(line -> {
            ignoreEditorUntil[0] = System.currentTimeMillis() + 250; // don't echo the editor's move back
            lastSent[0] = line;
            editor.scrollToLine(line);
        });
        return () -> {
            editor.estimatedScrollYProperty().removeListener(onEditorScroll);
            if (scene != null) {
                scene.removePostLayoutPulseListener(afterLayout);
            }
            preview.setOnScrolled(null);
        };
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
            } else if (tab.getContent() instanceof com.maislog.nextpad.ui.secure.LockView lock) {
                lock.focusPassword();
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
        updateTabGraphic(tab);
    }

    /** The icons in front of a tab's title: a pin for pinned tabs, a gold padlock for secure notes. */
    private void updateTabGraphic(Tab tab) {
        Document document = getDocument(tab);
        boolean secure = document != null && document.isSecure();
        String key = (isPinned(tab) ? "pin" : "") + (secure ? "lock" : "");
        if (key.equals(tab.getProperties().get("np-graphic"))) {
            return; // unchanged (this runs on every keystroke)
        }
        tab.getProperties().put("np-graphic", key);
        javafx.scene.layout.HBox icons = new javafx.scene.layout.HBox(3);
        icons.setAlignment(javafx.geometry.Pos.CENTER);
        if (isPinned(tab)) {
            icons.getChildren().add(pinIcon());
        }
        if (secure) {
            icons.getChildren().add(com.maislog.nextpad.ui.secure.LockView.tabIcon());
        }
        tab.setGraphic(icons.getChildren().isEmpty() ? null : icons);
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
        getTabs().clear(); // releaseTab cleans each one up
        tabManager.closeAll();
    }
}
