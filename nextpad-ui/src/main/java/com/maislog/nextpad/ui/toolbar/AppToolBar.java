package com.maislog.nextpad.ui.toolbar;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.CubicCurve;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.Group;

/**
 * Application toolbar with quick access buttons.
 */
public class AppToolBar extends ToolBar {

    private Button newButton;
    private Button openButton;
    private Button saveButton;
    private Button saveAllButton;
    private Button cutButton;
    private Button copyButton;
    private Button pasteButton;
    private Button undoButton;
    private Button redoButton;
    private Button findButton;
    private Button replaceButton;
    private Button closeButton;
    private Button zoomInButton;
    private Button zoomOutButton;
    private ToggleButton showChangedLinesButton;
    private Button formatJsonButton;
    private Button newDrawingButton;
    private Button mermaidButton;
    private Button markdownButton;
    private Button drawOnScreenButton;
    private ToggleButton showAllCharactersButton;
    private ToggleButton wordWrapButton;

    public AppToolBar() {
        createToolBar();
        styleToolBar();
    }

    private void createToolBar() {
        // New File button
        newButton = createIconButton(createNewFileIcon(), "Create a new file (Ctrl+N)");

        // Open File button
        openButton = createIconButton(createOpenFileIcon(), "Open an existing file (Ctrl+O)");

        // Save File button
        saveButton = createIconButton(createSaveIcon(), "Save current file (Ctrl+S)");

        // Save All Files button
        saveAllButton = createIconButton(createSaveAllIcon(), "Save all modified files");

        // Clipboard, history and search: they fire the Edit and Search menu items, so they act on
        // the active text tab or drawing exactly as the menu and the shortcuts do.
        cutButton = createIconButton(createCutIcon(), "Cut (Ctrl+X)");
        copyButton = createIconButton(createCopyIcon(), "Copy (Ctrl+C)");
        pasteButton = createIconButton(createPasteIcon(), "Paste (Ctrl+V)");
        undoButton = createIconButton(createUndoIcon(false), "Undo (Ctrl+Z)");
        redoButton = createIconButton(createUndoIcon(true), "Redo (Ctrl+Y)");
        findButton = createIconButton(createFindIcon(), "Find (Ctrl+F)");
        replaceButton = createIconButton(createReplaceIcon(), "Replace (Ctrl+H)");
        closeButton = createIconButton(createCloseIcon(), "Close tab (Ctrl+W)");
        zoomInButton = createIconButton(createZoomIcon(true), "Zoom in (Ctrl+Plus, or Ctrl+mouse wheel)");
        zoomOutButton = createIconButton(createZoomIcon(false), "Zoom out (Ctrl+Minus, or Ctrl+mouse wheel)");
        showChangedLinesButton = createToggleButton(createChangedLinesIcon(),
                "Show changed lines: orange until saved, green once saved in this session");
        formatJsonButton = createIconButton(createFormatJsonIcon(), "Format JSON (Ctrl+Shift+B)");

        // Tools
        newDrawingButton = createIconButton(createDrawingIcon(), "New drawing (Ctrl+Shift+N)");
        mermaidButton = createIconButton(createMermaidIcon(), "Mermaid preview (Ctrl+Shift+M)");
        markdownButton = createIconButton(createMarkdownIcon(), "Markdown preview (Ctrl+Shift+V)");
        drawOnScreenButton = createIconButton(createHighlighterIcon(), "Draw on screen: point at code with a pen or highlighter (Ctrl+Shift+H)");
        showAllCharactersButton = createToggleButton(createPilcrowIcon(), "Show all characters: spaces, tabs and line ends");
        wordWrapButton = createToggleButton(createWordWrapIcon(), "Word wrap: long lines continue on the next row (Alt+Z)");

        // Add spacing
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Grouped like Notepad++: file, clipboard, history, search, view, document tools, drawing.
        getItems().addAll(
            newButton, openButton, saveButton, saveAllButton, closeButton,
            new Separator(),
            cutButton, copyButton, pasteButton,
            new Separator(),
            undoButton, redoButton,
            new Separator(),
            findButton, replaceButton,
            new Separator(),
            zoomInButton, zoomOutButton,
            new Separator(),
            wordWrapButton, showAllCharactersButton, showChangedLinesButton,
            new Separator(),
            formatJsonButton, markdownButton, mermaidButton,
            new Separator(),
            newDrawingButton, drawOnScreenButton,
            spacer
        );
    }

    // Soft, Office-like colours: dark outlines with gentle coloured fills.
    private static final Color BLUE = Color.web("#2f6fd6");
    private static final Color BLUE_FILL = Color.web("#dbe7fb");

    private static <T extends javafx.scene.shape.Shape> T paint(T shape, Color stroke, Color fill) {
        shape.setStroke(stroke);
        shape.setFill(fill);
        shape.setStrokeWidth(1.5);
        shape.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        shape.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        return shape;
    }

    /** White page with a green plus. */
    private StackPane createNewFileIcon() {
        Polygon page = paint(new Polygon(0, 0, 11, 0, 16, 5, 16, 20, 0, 20), Color.web("#5f6b7a"), Color.WHITE);
        Polygon fold = paint(new Polygon(11, 0, 11, 5, 16, 5), Color.web("#5f6b7a"), Color.web("#e6e9ee"));
        Line h = paint(new Line(4.5, 12.5, 11.5, 12.5), Color.web("#2e9d5b"), null);
        Line v = paint(new Line(8, 9, 8, 16), Color.web("#2e9d5b"), null);
        h.setStrokeWidth(2);
        v.setStrokeWidth(2);
        return icon(new Group(page, fold, h, v));
    }

    /** Amber folder. */
    private StackPane createOpenFileIcon() {
        Polygon back = paint(new Polygon(0, 3, 7, 3, 9, 5.5, 20, 5.5, 20, 18, 0, 18), Color.web("#b8862b"), Color.web("#f9d57e"));
        Polygon front = paint(new Polygon(0, 18, 3, 8.5, 22, 8.5, 19.5, 18), Color.web("#b8862b"), Color.web("#fbe3a6"));
        return icon(new Group(back, front));
    }

    /** Blue floppy disk. */
    private StackPane createSaveIcon() {
        Polygon disk = paint(new Polygon(0, 0, 14, 0, 18, 4, 18, 18, 0, 18), BLUE, BLUE_FILL);
        Rectangle shutter = paint(new Rectangle(4, 0, 8, 5.5), BLUE, Color.WHITE);
        Rectangle label = paint(new Rectangle(3.5, 10.5, 11, 7.5), BLUE, Color.WHITE);
        return icon(new Group(disk, shutter, label));
    }

    /** Two blue floppy disks. */
    private StackPane createSaveAllIcon() {
        Polygon back = paint(new Polygon(0, 0, 11, 0, 14, 3, 14, 14, 0, 14), BLUE, Color.web("#eef3fc"));
        Polygon front = paint(new Polygon(5, 5, 16, 5, 19, 8, 19, 19, 5, 19), BLUE, BLUE_FILL);
        Rectangle label = paint(new Rectangle(8, 13, 8, 6), BLUE, Color.WHITE);
        return icon(new Group(back, front, label));
    }


    /** Blue square, yellow circle and a pink pen stroke: "drawing". */
    private StackPane createDrawingIcon() {
        Rectangle box = paint(new Rectangle(0, 7, 10, 10), BLUE, BLUE_FILL);
        Circle circle = paint(new Circle(15, 5, 4.5), Color.web("#c8930e"), Color.web("#ffe08a"));
        CubicCurve squiggle = paint(new CubicCurve(3, 20, 7, 14, 12, 24, 20, 15), Color.web("#e2557a"), Color.TRANSPARENT);
        squiggle.setStrokeWidth(2);
        return icon(new Group(box, circle, squiggle));
    }

    /** Three teal boxes connected by lines: "diagram". */
    private StackPane createMermaidIcon() {
        Color teal = Color.web("#1f8a70");
        Color tealFill = Color.web("#d5f0e8");
        Line a = paint(new Line(10, 6, 4, 14), teal, null);
        Line b = paint(new Line(10, 6, 16, 14), teal, null);
        Rectangle top = paint(new Rectangle(6, 0, 8, 6), teal, tealFill);
        Rectangle left = paint(new Rectangle(0, 14, 8, 6), teal, tealFill);
        Rectangle right = paint(new Rectangle(12, 14, 8, 6), teal, tealFill);
        return icon(new Group(a, b, top, left, right));
    }

    private static final Color INK = Color.web("#3c4652");

    /** Scissors with red handles. */
    private StackPane createCutIcon() {
        Line bladeA = paint(new Line(6.5, 13, 15, 1), INK, null);
        Line bladeB = paint(new Line(13.5, 13, 5, 1), INK, null);
        Color red = Color.web("#d64545");
        Circle left = paint(new Circle(5, 16, 3), red, Color.web("#fde2e2"));
        Circle right = paint(new Circle(15, 16, 3), red, Color.web("#fde2e2"));
        return icon(new Group(bladeA, bladeB, left, right));
    }

    /** Two pages, the front one with lines of text. */
    private StackPane createCopyIcon() {
        Color grey = Color.web("#5f6b7a");
        Rectangle back = paint(new Rectangle(0, 0, 11, 14), grey, Color.web("#eef1f5"));
        Rectangle front = paint(new Rectangle(6, 5, 11, 14), BLUE, Color.WHITE);
        Line l1 = paint(new Line(9, 9.5, 14, 9.5), BLUE, null);
        Line l2 = paint(new Line(9, 12.5, 14, 12.5), BLUE, null);
        Line l3 = paint(new Line(9, 15.5, 12.5, 15.5), BLUE, null);
        for (Line l : new Line[] {l1, l2, l3}) {
            l.setStrokeWidth(1.2);
        }
        return icon(new Group(back, front, l1, l2, l3));
    }

    /** A clipboard with a page on it. */
    private StackPane createPasteIcon() {
        Rectangle board = paint(new Rectangle(0, 2, 14, 17), Color.web("#b8862b"), Color.web("#f9d57e"));
        board.setArcWidth(3);
        board.setArcHeight(3);
        Rectangle clip = paint(new Rectangle(4, 0, 6, 4), Color.web("#5f6b7a"), Color.web("#d5dae1"));
        Rectangle page = paint(new Rectangle(7, 7, 11, 13), BLUE, Color.WHITE);
        Line l1 = paint(new Line(10, 11.5, 15, 11.5), BLUE, null);
        Line l2 = paint(new Line(10, 14.5, 15, 14.5), BLUE, null);
        l1.setStrokeWidth(1.2);
        l2.setStrokeWidth(1.2);
        return icon(new Group(board, clip, page, l1, l2));
    }

    /** A blue arrow that turns back to the left (undo), or the same mirrored (redo). */
    private StackPane createUndoIcon(boolean redo) {
        javafx.scene.shape.Path hook = new javafx.scene.shape.Path(
                new javafx.scene.shape.MoveTo(6, 6),
                new javafx.scene.shape.LineTo(12, 6),
                new javafx.scene.shape.ArcTo(6, 6, 0, 12, 18, false, true),
                new javafx.scene.shape.LineTo(7, 18));
        paint(hook, BLUE, null);
        hook.setStrokeWidth(2);
        Polygon head = paint(new Polygon(0.5, 6, 6.5, 1.5, 6.5, 10.5), BLUE, BLUE);
        head.setStrokeWidth(1);
        Group arrow = new Group(hook, head);
        if (redo) {
            arrow.setScaleX(-1);
        }
        return icon(new Group(arrow));
    }

    /** A magnifying glass. */
    private StackPane createFindIcon() {
        Circle lens = paint(new Circle(8, 8, 6), BLUE, Color.web("#eef4fd"));
        Line handle = paint(new Line(12.5, 12.5, 18.5, 18.5), INK, null);
        handle.setStrokeWidth(3);
        return icon(new Group(handle, lens));
    }

    /** A smaller magnifying glass and a green arrow: find, then put something else in its place. */
    private StackPane createReplaceIcon() {
        Circle lens = paint(new Circle(6, 6, 4.5), BLUE, Color.web("#eef4fd"));
        Line handle = paint(new Line(9.5, 9.5, 13, 13), INK, null);
        handle.setStrokeWidth(2.5);
        Color green = Color.web("#2e9d5b");
        Line shaft = paint(new Line(4, 17.5, 16, 17.5), green, null);
        shaft.setStrokeWidth(2);
        Polygon head = paint(new Polygon(15, 14, 20, 17.5, 15, 21), green, green);
        head.setStrokeWidth(1);
        return icon(new Group(handle, lens, shaft, head));
    }

    /** A page with a red cross: "close". */
    private StackPane createCloseIcon() {
        Polygon page = paint(new Polygon(0, 0, 11, 0, 16, 5, 16, 20, 0, 20), Color.web("#5f6b7a"), Color.WHITE);
        Polygon fold = paint(new Polygon(11, 0, 11, 5, 16, 5), Color.web("#5f6b7a"), Color.web("#e6e9ee"));
        Color red = Color.web("#d64545");
        Line a = paint(new Line(4.5, 9, 11.5, 16), red, null);
        Line b = paint(new Line(11.5, 9, 4.5, 16), red, null);
        a.setStrokeWidth(2.2);
        b.setStrokeWidth(2.2);
        return icon(new Group(page, fold, a, b));
    }

    /** A magnifying glass with + (zoom in) or − (zoom out) in the lens. */
    private StackPane createZoomIcon(boolean in) {
        Color green = Color.web("#2e9d5b");
        Circle lens = paint(new Circle(8, 8, 6.5), INK, Color.WHITE);
        Line handle = paint(new Line(13, 13, 19, 19), INK, null);
        handle.setStrokeWidth(3);
        Line h = paint(new Line(5, 8, 11, 8), green, null);
        h.setStrokeWidth(2);
        Group drawing = new Group(handle, lens, h);
        if (in) {
            Line v = paint(new Line(8, 5, 8, 11), green, null);
            v.setStrokeWidth(2);
            drawing.getChildren().add(v);
        }
        return icon(drawing);
    }

    /** The line-number gutter with an orange and a green stripe beside lines of text. */
    private StackPane createChangedLinesIcon() {
        Rectangle gutter = new Rectangle(0, 0, 6, 20);
        gutter.setFill(Color.web("#e3e6ea"));
        Rectangle orange = new Rectangle(0, 2, 2.5, 7);
        orange.setFill(Color.web("#f0883e"));
        Rectangle green = new Rectangle(0, 12, 2.5, 6);
        green.setFill(Color.web("#3fb950"));
        Group drawing = new Group(gutter, orange, green);
        double[] widths = {11, 8, 12, 6, 10};
        for (int i = 0; i < widths.length; i++) {
            Line text = paint(new Line(9, 2.5 + i * 3.8, 9 + widths[i], 2.5 + i * 3.8), INK, null);
            text.setStrokeWidth(1.4);
            drawing.getChildren().add(text);
        }
        return icon(drawing);
    }

    /** Curly braces around indented lines: "format JSON". */
    private StackPane createFormatJsonIcon() {
        Color purple = Color.web("#7a4cc2");
        javafx.scene.shape.Path left = new javafx.scene.shape.Path(
                new javafx.scene.shape.MoveTo(5, 1),
                new javafx.scene.shape.QuadCurveTo(2.5, 1, 2.5, 4),
                new javafx.scene.shape.LineTo(2.5, 8),
                new javafx.scene.shape.QuadCurveTo(2.5, 10, 0.5, 10),
                new javafx.scene.shape.QuadCurveTo(2.5, 10, 2.5, 12),
                new javafx.scene.shape.LineTo(2.5, 16),
                new javafx.scene.shape.QuadCurveTo(2.5, 19, 5, 19));
        paint(left, purple, null);
        javafx.scene.shape.Path right = new javafx.scene.shape.Path(
                new javafx.scene.shape.MoveTo(15, 1),
                new javafx.scene.shape.QuadCurveTo(17.5, 1, 17.5, 4),
                new javafx.scene.shape.LineTo(17.5, 8),
                new javafx.scene.shape.QuadCurveTo(17.5, 10, 19.5, 10),
                new javafx.scene.shape.QuadCurveTo(17.5, 10, 17.5, 12),
                new javafx.scene.shape.LineTo(17.5, 16),
                new javafx.scene.shape.QuadCurveTo(17.5, 19, 15, 19));
        paint(right, purple, null);
        Line l1 = paint(new Line(6, 6, 12, 6), INK, null);
        Line l2 = paint(new Line(8.5, 10, 14, 10), INK, null);
        Line l3 = paint(new Line(6, 14, 11, 14), INK, null);
        return icon(new Group(left, right, l1, l2, l3));
    }

    /** Icon size in pixels, like Notepad++'s small toolbar icons. */
    private static final double ICON_SIZE = 16;

    /** Scales an icon drawn at any size into a fixed ICON_SIZE box, so all buttons are the same size. */
    private static StackPane icon(Group drawing) {
        double w = drawing.getLayoutBounds().getWidth();
        double h = drawing.getLayoutBounds().getHeight();
        double scale = Math.min(1, ICON_SIZE / Math.max(w, h));
        drawing.setScaleX(scale);
        drawing.setScaleY(scale);
        StackPane box = new StackPane(new Group(drawing));
        box.setMinSize(ICON_SIZE, ICON_SIZE);
        box.setPrefSize(ICON_SIZE, ICON_SIZE);
        box.setMaxSize(ICON_SIZE, ICON_SIZE);
        return box;
    }

    private static final String BUTTON_STYLE =
        "-fx-padding: 3; -fx-background-radius: 2; -fx-border-radius: 2; -fx-border-width: 1;";
    private static final String BUTTON_IDLE =
        BUTTON_STYLE + "-fx-background-color: transparent; -fx-border-color: transparent;";
    private static final String BUTTON_HOVER =
        BUTTON_STYLE + "-fx-background-color: #e5f1fb; -fx-border-color: #a8c8ec;";
    private static final String BUTTON_PRESSED =
        BUTTON_STYLE + "-fx-background-color: #cce4f7; -fx-border-color: #7eb4ea;";

    /** A yellow highlighter over a marked stroke: "draw on screen". */
    private StackPane createHighlighterIcon() {
        Rectangle mark = new Rectangle(0, 13, 20, 6);
        mark.setFill(Color.web("#ffd400"));
        mark.setOpacity(0.65);
        Polygon body = paint(new Polygon(4, 13, 13, 2, 19, 7, 10, 17), Color.web("#3c4652"), Color.web("#fff3a8"));
        Polygon tip = paint(new Polygon(4, 13, 10, 17, 6, 19, 2, 17), Color.web("#3c4652"), Color.web("#ffd400"));
        return icon(new Group(mark, body, tip));
    }

    /** The Markdown mark: "M" and a down arrow in a rounded frame. */
    private StackPane createMarkdownIcon() {
        Color ink = Color.web("#3c4652");
        Rectangle frame = paint(new Rectangle(0, 0, 22, 14), ink, Color.WHITE);
        frame.setArcWidth(4);
        frame.setArcHeight(4);
        javafx.scene.shape.Polyline m = paint(new javafx.scene.shape.Polyline(4, 10.5, 4, 3.5, 7, 7, 10, 3.5, 10, 10.5), ink, null);
        Line stem = paint(new Line(16, 3.5, 16, 9), ink, null);
        Polygon head = paint(new Polygon(13.5, 7.5, 18.5, 7.5, 16, 10.5), ink, ink);
        head.setStrokeWidth(1);
        return icon(new Group(frame, m, stem, head));
    }

    /** The pilcrow (¶), as in Word and Notepad++: "show all characters". */
    private StackPane createPilcrowIcon() {
        Color ink = Color.web("#3c4652");
        Circle bowl = new Circle(6, 5.5, 4.5, ink);
        Rectangle left = new Rectangle(8.5, 1, 1.8, 17);
        left.setFill(ink);
        Rectangle right = new Rectangle(12.5, 1, 1.8, 17);
        right.setFill(ink);
        Rectangle top = new Rectangle(6, 1, 9, 1.8);
        top.setFill(ink);
        return icon(new Group(bowl, left, right, top));
    }

    /** A line of text that runs to the edge and turns back (blue arrow) onto the next row: "word wrap". */
    private StackPane createWordWrapIcon() {
        Color ink = Color.web("#3c4652");
        Line top = paint(new Line(1, 2, 19, 2), ink, null);
        Line bottom = paint(new Line(1, 18, 5, 18), ink, null);
        javafx.scene.shape.Path turn = new javafx.scene.shape.Path(
                new javafx.scene.shape.MoveTo(1, 9),
                new javafx.scene.shape.LineTo(15, 9),
                new javafx.scene.shape.ArcTo(4.5, 4.5, 0, 15, 18, false, true),
                new javafx.scene.shape.LineTo(11, 18));
        paint(turn, BLUE, null);
        Polygon head = paint(new Polygon(8, 18, 11.5, 15, 11.5, 21), BLUE, BLUE);
        head.setStrokeWidth(1);
        return icon(new Group(top, bottom, turn, head));
    }

    /** Like {@link #createIconButton}, but stays pressed while selected. */
    private ToggleButton createToggleButton(StackPane icon, String tooltipText) {
        ToggleButton button = new ToggleButton();
        button.setGraphic(icon);
        Tooltip tooltip = new Tooltip(tooltipText);
        tooltip.setStyle("-fx-background-color: #e0e0e0; -fx-text-fill: #000000; -fx-font-size: 12px;");
        button.setTooltip(tooltip);
        button.setFocusTraversable(false);
        button.setStyle(BUTTON_IDLE);
        Runnable restyle = () -> button.setStyle(button.isSelected() || button.isPressed() ? BUTTON_PRESSED
                : button.isHover() ? BUTTON_HOVER : BUTTON_IDLE);
        button.hoverProperty().addListener((obs, was, is) -> restyle.run());
        button.pressedProperty().addListener((obs, was, is) -> restyle.run());
        button.selectedProperty().addListener((obs, was, is) -> restyle.run());
        return button;
    }

    public ToggleButton getShowAllCharactersButton() {
        return showAllCharactersButton;
    }

    public ToggleButton getWordWrapButton() {
        return wordWrapButton;
    }

    private Button createIconButton(StackPane icon, String tooltipText) {
        Button button = new Button();
        button.setGraphic(icon);

        Tooltip tooltip = new Tooltip(tooltipText);
        tooltip.setStyle("-fx-background-color: #e0e0e0; -fx-text-fill: #000000; -fx-font-size: 12px;");
        button.setTooltip(tooltip);

        button.setFocusTraversable(false);
        button.setStyle(BUTTON_IDLE);
        Runnable restyle = () -> button.setStyle(
            button.isPressed() ? BUTTON_PRESSED : button.isHover() ? BUTTON_HOVER : BUTTON_IDLE);
        button.hoverProperty().addListener((obs, was, is) -> restyle.run());
        button.pressedProperty().addListener((obs, was, is) -> restyle.run());

        return button;
    }

    private void styleToolBar() {
        setPadding(new Insets(1, 3, 1, 3));
        setStyle("-fx-spacing: 1; -fx-background-color: #f0f0f0; -fx-border-color: #d0d0d0; -fx-border-width: 0 0 1 0;");
    }

    public Button getNewButton() {
        return newButton;
    }

    public Button getOpenButton() {
        return openButton;
    }

    public Button getSaveButton() {
        return saveButton;
    }

    public Button getSaveAllButton() {
        return saveAllButton;
    }

    public Button getCutButton() {
        return cutButton;
    }

    public Button getCopyButton() {
        return copyButton;
    }

    public Button getPasteButton() {
        return pasteButton;
    }

    public Button getUndoButton() {
        return undoButton;
    }

    public Button getRedoButton() {
        return redoButton;
    }

    public Button getFindButton() {
        return findButton;
    }

    public Button getReplaceButton() {
        return replaceButton;
    }

    public Button getCloseButton() {
        return closeButton;
    }

    public Button getZoomInButton() {
        return zoomInButton;
    }

    public Button getZoomOutButton() {
        return zoomOutButton;
    }

    public ToggleButton getShowChangedLinesButton() {
        return showChangedLinesButton;
    }

    public Button getFormatJsonButton() {
        return formatJsonButton;
    }

    public Button getNewDrawingButton() {
        return newDrawingButton;
    }

    public Button getMermaidButton() {
        return mermaidButton;
    }

    public Button getMarkdownButton() {
        return markdownButton;
    }

    public Button getDrawOnScreenButton() {
        return drawOnScreenButton;
    }

}
