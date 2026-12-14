package com.maislog.nextpad.ui.drawing;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.drawing.DrawingData;
import com.maislog.nextpad.core.drawing.DrawingData.Point;
import com.maislog.nextpad.core.drawing.DrawingData.Shape;
import com.maislog.nextpad.core.drawing.DrawingData.ShapeType;
import com.maislog.nextpad.core.drawing.DrawingOps;
import com.maislog.nextpad.ui.dialog.AppDialog;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.BoundingBox;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.input.ScrollEvent;
import javafx.scene.transform.Scale;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.util.Base64;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A drawing tab: a vector canvas with pen, line, arrow, rectangle, ellipse, text,
 * eraser and select/move tools. The shapes are kept in the bound {@link Document}
 * as .npdraw JSON, so saving, the unsaved marker and Save All work like text tabs.
 *
 * <p>Keys (when the canvas has focus): V P L A R E T X select tools, Ctrl+Z / Ctrl+Y
 * undo/redo, Delete removes the selected shape, Esc deselects. Shift while drawing
 * snaps lines to 45 degrees and makes squares/circles.
 */
public class DrawingPane extends BorderPane {

    public enum Tool {
        SELECT("Select", "V"), PEN("Pen", "P"), LINE("Line", "L"), ARROW("Arrow", "A"),
        RECTANGLE("Rectangle", "R"), ELLIPSE("Ellipse", "E"), TEXT("Text", "T"), ERASER("Eraser", "X");

        final String label;
        final String key;

        Tool(String label, String key) {
            this.label = label;
            this.key = key;
        }
    }

    private static final double CANVAS_WIDTH = 2400;
    private static final double CANVAS_HEIGHT = 1600;
    private static final double GRID = 20;
    private static final double HIT_TOLERANCE = 6;
    private static final double EXPORT_MARGIN = 20;
    private static final int MAX_UNDO = 200;
    private static final String FONT_FAMILY = "Segoe UI";
    private static final double HANDLE_SIZE = 8;
    private static final DataFormat SHAPES_FORMAT = shapesFormat();

    private final Document document;
    private final Canvas canvas = new Canvas(CANVAS_WIDTH, CANVAS_HEIGHT);
    private final Pane surface = new Pane(canvas);
    private final Map<Tool, ToggleButton> toolButtons = new EnumMap<>(Tool.class);
    private final ColorPicker colorPicker = new ColorPicker(Color.web("#1e1e1e"));
    private final ColorPicker fillColorPicker = new ColorPicker(Color.web("#cfe2ff"));
    private final ComboBox<Integer> widthBox = new ComboBox<>();
    private final ComboBox<Integer> fontSizeBox = new ComboBox<>();
    private final ToggleButton fillBox = new ToggleButton();
    private boolean syncingControls;
    private ScrollPane scroll;

    // Zoom: the surface is scaled, so mouse events and shapes stay in drawing units. When zoomed in,
    // the canvas is rendered at a higher resolution (up to MAX_RENDER_SCALE) so lines stay sharp.
    private static final double MIN_ZOOM = 0.25;
    private static final double MAX_ZOOM = 4.0;
    private static final double MAX_RENDER_SCALE = 2.0;
    private static final double[] ZOOM_STEPS = {0.25, 0.33, 0.5, 0.67, 0.75, 0.9, 1, 1.1, 1.25, 1.5, 1.75, 2, 2.5, 3, 4};
    private final Scale surfaceScale = new Scale(1, 1, 0, 0);
    private final Scale canvasScale = new Scale(1, 1, 0, 0);
    private double zoom = 1;
    private double renderScale = 1;
    private final Map<String, Image> imageCache = new java.util.HashMap<>();
    private int resizeHandle = -1;
    private Shape resizeOriginal;
    /** For scaling a selection (text, pen, groups, several shapes): originals and their box. */
    private List<Shape> scaleOriginals;
    private Bounds scaleBox;

    private final List<Shape> shapes = new ArrayList<>();
    private final Deque<List<Shape>> undoStack = new ArrayDeque<>();
    private final Deque<List<Shape>> redoStack = new ArrayDeque<>();

    private Tool tool = Tool.PEN;
    private Shape preview;
    private Point dragStart;
    private List<Point> penPoints;
    /** Ids of the selected shapes; clicking a group member selects the whole group. */
    private final Set<String> selection = new LinkedHashSet<>();
    private Point marqueeStart;
    private Point marqueeEnd;
    private Point lastDragPoint;
    private boolean gestureChanged;
    private TextField textEditor;
    private Runnable onChange = () -> { };
    private Runnable onStatusChange = () -> { };

    /**
     * @throws IllegalArgumentException if the document does not contain a valid drawing
     */
    public DrawingPane(Document document) {
        this.document = document;
        shapes.addAll(DrawingData.fromJson(document.getContent()));

        setTop(buildToolBar());

        surface.setPrefSize(CANVAS_WIDTH, CANVAS_HEIGHT);
        surface.setMinSize(CANVAS_WIDTH, CANVAS_HEIGHT);
        surface.setMaxSize(CANVAS_WIDTH, CANVAS_HEIGHT);
        surface.setFocusTraversable(true);
        surface.addEventHandler(MouseEvent.MOUSE_PRESSED, this::onPressed);
        surface.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::onDragged);
        surface.addEventHandler(MouseEvent.MOUSE_RELEASED, this::onReleased);
        // Keys are handled for the whole drawing tab, so shortcuts work wherever focus is
        // inside it (canvas, scroll area, toolbar buttons) - except while typing text.
        addEventHandler(KeyEvent.KEY_PRESSED, this::onKeyPressed);

        surface.addEventHandler(MouseEvent.MOUSE_MOVED, this::onMoved);
        surface.setOnContextMenuRequested(this::showContextMenu);
        surface.setOnDragOver(this::onDragOver);
        surface.setOnDragDropped(this::onDragDropped);

        surface.getTransforms().add(surfaceScale);
        canvas.getTransforms().add(canvasScale);
        // A Group sizes itself to the scaled surface, so the scroll bars follow the zoom.
        scroll = new ScrollPane(new Group(surface));
        scroll.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.isShortcutDown() && e.getDeltaY() != 0) {
                Point2D at = surface.sceneToLocal(e.getSceneX(), e.getSceneY());
                zoomTo(nextZoomStep(e.getDeltaY() > 0), at);
                e.consume();
            }
        });
        scroll.setFocusTraversable(false);
        scroll.setStyle("-fx-background: #d9d9d9; -fx-background-color: #d9d9d9;");
        setCenter(scroll);

        selectTool(Tool.PEN);
        redraw();
    }

    /** Called after every change to the drawing (the document content is already updated). */
    public void setOnChange(Runnable onChange) {
        this.onChange = onChange;
    }

    /** Called whenever the status line (shape count, selection, tool) may have changed. */
    public void setOnStatusChange(Runnable onStatusChange) {
        this.onStatusChange = onStatusChange;
    }

    /** E.g. "Drawing · 5 shapes · 2 selected · Select". */
    public String statusText() {
        int count = shapes.size();
        String text = "Drawing  ·  " + count + (count == 1 ? " shape" : " shapes");
        if (!selection.isEmpty()) {
            text += "  ·  " + selection.size() + " selected";
        }
        text += "  ·  " + tool.label + " tool";
        return Math.abs(zoom - 1) < 0.001 ? text : text + "  ·  " + Math.round(zoom * 100) + "%";
    }

    // Edit menu actions
    public void copy() {
        copySelection();
    }

    public void cut() {
        copySelection();
        deleteSelection();
    }

    public void pasteFromClipboard() {
        paste();
    }

    public void selectAll() {
        selectIds(shapes.stream().map(Shape::id).toList());
    }

    public void focusCanvas() {
        surface.requestFocus();
    }

    public Tool getTool() {
        return tool;
    }

    public List<Shape> getShapes() {
        return List.copyOf(shapes);
    }

    // ------------------------------------------------------------------ toolbar

    private ToolBar buildToolBar() {
        ToolBar bar = new ToolBar();
        ToggleGroup group = new ToggleGroup();
        for (Tool t : Tool.values()) {
            ToggleButton button = new ToggleButton();
            button.setGraphic(DrawingIcons.forTool(t));
            button.setToggleGroup(group);
            button.setTooltip(new Tooltip(t.label + " (" + t.key + ")"));
            button.setOnAction(e -> selectTool(t));
            toolButtons.put(t, button);
            bar.getItems().add(button);
        }
        // Keep one tool always selected.
        group.selectedToggleProperty().addListener((obs, old, now) -> {
            if (now == null && old != null) {
                old.setSelected(true);
            }
        });

        // Line width picker shows the actual stroke thickness, like Paint's "Size".
        widthBox.getItems().addAll(1, 2, 3, 5, 8, 12);
        widthBox.setValue(2);
        widthBox.setTooltip(new Tooltip("Line width"));
        widthBox.setCellFactory(list -> new WidthCell(false));
        widthBox.setButtonCell(new WidthCell(true));
        widthBox.setPrefWidth(96); // compact, so the toolbar fits narrower windows

        fontSizeBox.getItems().addAll(8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 32, 36, 48, 60, 72);
        fontSizeBox.setValue(16);
        fontSizeBox.setTooltip(new Tooltip("Font size"));
        fontSizeBox.setVisibleRowCount(12);

        colorPicker.setTooltip(new Tooltip("Outline and text colour"));
        colorPicker.setStyle("-fx-color-label-visible: false;"); // compact swatch, no hex text
        fillColorPicker.setTooltip(new Tooltip("Fill colour"));
        fillColorPicker.setStyle("-fx-color-label-visible: false;");

        fillBox.setTooltip(new Tooltip("Fill shapes on/off"));
        updateFillIcon();

        Button undoButton = iconButton(DrawingIcons.undo(), "Undo (Ctrl+Z)", () -> { undo(); focusCanvas(); });
        Button redoButton = iconButton(DrawingIcons.redo(), "Redo (Ctrl+Y)", () -> { redo(); focusCanvas(); });
        Button clearButton = iconButton(DrawingIcons.clear(), "Clear drawing", () -> { clear(); focusCanvas(); });
        Button exportButton = iconButton(DrawingIcons.export(), "Export as PNG image...", this::exportPngWithDialog);

        // Changing a style applies it to the selected shape (if any) and to new shapes.
        // (Value listeners rather than onAction, so every way of changing a control counts.)
        colorPicker.valueProperty().addListener((obs, old, now) -> styleControlChanged());
        widthBox.valueProperty().addListener((obs, old, now) -> styleControlChanged());
        fontSizeBox.valueProperty().addListener((obs, old, now) -> styleControlChanged());
        fillBox.selectedProperty().addListener((obs, old, now) -> styleControlChanged());
        fillColorPicker.valueProperty().addListener((obs, old, now) -> {
            if (!syncingControls) {
                fillBox.setSelected(true); // picking a fill colour turns fill on
            }
            styleControlChanged();
        });

        Button insertImageButton = iconButton(DrawingIcons.insertImage(),
                "Insert image... (or paste a screenshot with Ctrl+V, or drop a file)", this::insertImageWithDialog);
        Button frontButton = iconButton(DrawingIcons.bringToFront(), "Bring to front (Ctrl+Shift+])", () -> { bringToFront(); focusCanvas(); });
        Button backButton = iconButton(DrawingIcons.sendToBack(), "Send to back (Ctrl+Shift+[)", () -> { sendToBack(); focusCanvas(); });
        Button groupButton = iconButton(DrawingIcons.group(), "Group (Ctrl+G)", () -> { groupSelection(); focusCanvas(); });
        Button ungroupButton = iconButton(DrawingIcons.ungroup(), "Ungroup (Ctrl+Shift+G)", () -> { ungroupSelection(); focusCanvas(); });
        bar.getItems().addAll(insertImageButton, new Separator(),
                frontButton, backButton, groupButton, ungroupButton, new Separator(),
                colorPicker, widthBox,
                new Separator(),
                fillBox, fillColorPicker,
                new Separator(),
                DrawingIcons.fontSize(), fontSizeBox,
                new Separator(), undoButton, redoButton, clearButton, new Separator(), exportButton);
        return bar;
    }

    private static Button iconButton(javafx.scene.Node icon, String tooltip, Runnable action) {
        Button button = new Button();
        button.setGraphic(icon);
        button.setTooltip(new Tooltip(tooltip));
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Shows a line of the given thickness plus its size, e.g. "━━ 3 px". */
    private static final class WidthCell extends javafx.scene.control.ListCell<Integer> {
        private final boolean compact;

        WidthCell(boolean compact) {
            this.compact = compact;
        }

        @Override
        protected void updateItem(Integer width, boolean empty) {
            super.updateItem(width, empty);
            setText(empty || width == null ? null : compact ? String.valueOf(width) : width + " px");
            setGraphic(empty || width == null ? null : DrawingIcons.lineWidth(width));
        }
    }

    /** The bucket icon shows the current fill colour. */
    private void updateFillIcon() {
        fillBox.setGraphic(DrawingIcons.fill(fillColorPicker.getValue()));
    }

    private void styleControlChanged() {
        updateFillIcon();
        if (syncingControls) {
            return;
        }
        applyStyleToSelection();
        focusCanvas();
    }

    /** Applies the toolbar style to the selected shape, as one undo step. */
    private void applyStyleToSelection() {
        if (selection.isEmpty()) {
            return;
        }
        List<Shape> updated = new ArrayList<>(shapes);
        boolean anyChange = false;
        for (int i = 0; i < shapes.size(); i++) {
            Shape s = shapes.get(i);
            if (!selection.contains(s.id()) || s.type() == ShapeType.IMAGE) {
                continue; // pictures have no outline, fill or font
            }
            boolean fillable = s.isNode();
            Shape restyled = s.withStyle(
                    toHex(colorPicker.getValue()),
                    widthBox.getValue(),
                    fillable && fillBox.isSelected(),
                    fillable ? toHex(fillColorPicker.getValue()) : s.fillColor(),
                    s.type() == ShapeType.TEXT ? fontSizeBox.getValue() : s.fontSize());
            if (!restyled.equals(s)) {
                updated.set(i, restyled);
                anyChange = true;
            }
        }
        if (anyChange) {
            pushUndo();
            shapes.clear();
            shapes.addAll(updated);
            changed();
        }
    }

    /** Shows the selected shape's style in the toolbar. */
    private void syncControlsFromSelection() {
        Shape s = shapes.stream()
                .filter(x -> selection.contains(x.id()) && x.type() != ShapeType.IMAGE) // pictures have no style
                .findFirst().orElse(null);
        if (s == null) {
            return;
        }
        syncingControls = true;
        try {
            colorPicker.setValue(Color.web(s.color()));
            int width = Math.max(1, (int) Math.round(s.strokeWidth()));
            if (!widthBox.getItems().contains(width)) {
                widthBox.getItems().add(width);
                widthBox.getItems().sort(Integer::compare);
            }
            widthBox.setValue(width);
            if (s.isNode()) {
                fillBox.setSelected(s.filled());
                fillColorPicker.setValue(Color.web(s.effectiveFillColor()));
            }
            if (s.type() == ShapeType.TEXT) {
                int size = (int) Math.round(s.fontSize());
                if (!fontSizeBox.getItems().contains(size)) {
                    fontSizeBox.getItems().add(size);
                    fontSizeBox.getItems().sort(Integer::compare);
                }
                fontSizeBox.setValue(size);
            }
            updateFillIcon();
        } finally {
            syncingControls = false;
        }
    }

    public void selectTool(Tool newTool) {
        commitTextEditor();
        tool = newTool;
        toolButtons.get(newTool).setSelected(true);
        if (newTool != Tool.SELECT) {
            selection.clear();
        }
        surface.setCursor(switch (newTool) {
            case SELECT -> Cursor.DEFAULT;
            case TEXT -> Cursor.TEXT;
            case ERASER -> Cursor.HAND;
            default -> Cursor.CROSSHAIR;
        });
        redraw();
        focusCanvas();
    }

    // ------------------------------------------------------------------ mouse

    private void onPressed(MouseEvent e) {
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        // Stop the press here: otherwise the ScrollPane takes keyboard focus from the canvas.
        e.consume();
        commitTextEditor();
        surface.requestFocus();
        Point p = new Point(e.getX(), e.getY());
        gestureChanged = false;
        switch (tool) {
            case SELECT -> {
                int handle = handleAt(p);
                if (handle >= 0) {
                    resizeHandle = handle; // resize the selected shape(s)
                    if (hasOwnHandles(singleSelected())) {
                        resizeOriginal = singleSelected();
                    } else {
                        scaleOriginals = selectedShapes();
                        scaleBox = selectionBounds();
                    }
                    lastDragPoint = null;
                    return;
                }
                resizeHandle = -1;
                int hit = hitIndex(p);
                if (hit < 0) {
                    // Empty space: start a selection box (Shift keeps the current selection).
                    if (!e.isShiftDown()) {
                        selection.clear();
                    }
                    marqueeStart = p;
                    marqueeEnd = p;
                    lastDragPoint = null;
                    redraw();
                    return;
                }
                Set<String> members = DrawingOps.expandToGroups(shapes, List.of(shapes.get(hit).id()));
                if (e.isShiftDown()) {
                    if (selection.containsAll(members)) {
                        selection.removeAll(members);
                    } else {
                        selection.addAll(members);
                    }
                } else if (!selection.contains(shapes.get(hit).id())) {
                    selection.clear();
                    selection.addAll(members);
                }
                lastDragPoint = p;
                syncControlsFromSelection();
                redraw();
            }
            case PEN -> {
                penPoints = new ArrayList<>(List.of(p));
                preview = newShape(ShapeType.PEN, penPoints);
                redraw();
            }
            case LINE, ARROW, RECTANGLE, ELLIPSE -> {
                dragStart = p;
                preview = newShape(shapeType(tool), List.of(p, p));
                redraw();
            }
            case TEXT -> openTextEditor(p);
            case ERASER -> eraseAt(p);
        }
    }

    private void onDragged(MouseEvent e) {
        if (!e.isPrimaryButtonDown()) {
            return;
        }
        Point p = new Point(clamp(e.getX(), 0, CANVAS_WIDTH), clamp(e.getY(), 0, CANVAS_HEIGHT));
        switch (tool) {
            case SELECT -> {
                if (resizeHandle >= 0 && resizeOriginal != null) {
                    if (!gestureChanged) {
                        pushUndo(); // one undo step per resize
                        gestureChanged = true;
                    }
                    int index = indexOf(resizeOriginal.id());
                    if (index >= 0) {
                        shapes.set(index, resized(resizeOriginal, resizeHandle, p, e.isShiftDown()));
                    }
                    redraw();
                } else if (resizeHandle >= 0 && scaleOriginals != null) {
                    if (!gestureChanged) {
                        pushUndo(); // one undo step per resize
                        gestureChanged = true;
                    }
                    scaleSelection(p, e.isShiftDown());
                    redraw();
                } else if (marqueeStart != null) {
                    marqueeEnd = p;
                    redraw();
                } else if (!selection.isEmpty() && lastDragPoint != null) {
                    if (!gestureChanged) {
                        pushUndo(); // one undo step per move
                        gestureChanged = true;
                    }
                    double dx = p.x() - lastDragPoint.x();
                    double dy = p.y() - lastDragPoint.y();
                    for (int i = 0; i < shapes.size(); i++) {
                        if (selection.contains(shapes.get(i).id())) {
                            shapes.set(i, shapes.get(i).translate(dx, dy));
                        }
                    }
                    lastDragPoint = p;
                    redraw();
                }
            }
            case PEN -> {
                if (penPoints != null) {
                    Point last = penPoints.get(penPoints.size() - 1);
                    if (Math.hypot(p.x() - last.x(), p.y() - last.y()) >= 1.5) {
                        penPoints.add(p);
                        preview = newShape(ShapeType.PEN, penPoints);
                        redraw();
                    }
                }
            }
            case LINE, ARROW, RECTANGLE, ELLIPSE -> {
                if (dragStart != null) {
                    Point end = e.isShiftDown() ? constrain(dragStart, p, tool) : p;
                    preview = newShape(shapeType(tool), List.of(dragStart, end));
                    redraw();
                }
            }
            case ERASER -> eraseAt(p);
            default -> { }
        }
    }

    private void onReleased(MouseEvent e) {
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        switch (tool) {
            case SELECT -> {
                lastDragPoint = null;
                resizeHandle = -1;
                resizeOriginal = null;
                scaleOriginals = null;
                scaleBox = null;
                if (marqueeStart != null) {
                    Bounds area = box(marqueeStart, marqueeEnd);
                    if (area.getWidth() > 2 || area.getHeight() > 2) {
                        List<String> inside = new ArrayList<>();
                        for (Shape s : shapes) {
                            Bounds b = bounds(s);
                            if (area.contains(b.getMinX(), b.getMinY()) && area.contains(b.getMaxX(), b.getMaxY())) {
                                inside.add(s.id());
                            }
                        }
                        selection.addAll(DrawingOps.expandToGroups(shapes, inside));
                    }
                    marqueeStart = null;
                    marqueeEnd = null;
                    syncControlsFromSelection();
                    redraw();
                }
                if (gestureChanged) {
                    changed();
                }
            }
            case PEN -> {
                if (penPoints != null) {
                    if (penPoints.size() == 1) {
                        penPoints.add(penPoints.get(0)); // a click draws a dot
                    }
                    addShape(newShape(ShapeType.PEN, penPoints));
                }
                penPoints = null;
                preview = null;
            }
            case LINE, ARROW, RECTANGLE, ELLIPSE -> {
                if (preview != null) {
                    Point a = preview.points().get(0);
                    Point b = preview.points().get(1);
                    if (Math.hypot(b.x() - a.x(), b.y() - a.y()) > 2) {
                        addShape(preview);
                    }
                }
                preview = null;
                dragStart = null;
                redraw();
            }
            case ERASER -> {
                if (gestureChanged) {
                    changed();
                }
            }
            default -> { }
        }
    }

    private void eraseAt(Point p) {
        int index = hitIndex(p);
        if (index >= 0) {
            if (!gestureChanged) {
                pushUndo(); // one undo step per eraser stroke
                gestureChanged = true;
            }
            shapes.remove(index);
            redraw();
        }
    }

    // ------------------------------------------------------------------ keyboard

    private void onKeyPressed(KeyEvent e) {
        if (textEditor != null || e.getTarget() instanceof javafx.scene.control.TextInputControl) {
            return; // keys belong to the text being typed
        }
        KeyCode code = e.getCode();
        if (e.isShortcutDown()) {
            if (code == KeyCode.Z && !e.isShiftDown()) {
                undo();
                e.consume();
            } else if (code == KeyCode.Y || (code == KeyCode.Z && e.isShiftDown())) {
                redo();
                e.consume();
            } else if (code == KeyCode.C) {
                copySelection();
                e.consume();
            } else if (code == KeyCode.X) {
                copySelection();
                deleteSelection();
                e.consume();
            } else if (code == KeyCode.V) {
                paste();
                e.consume();
            } else if (code == KeyCode.D) {
                duplicateSelection();
                e.consume();
            } else if (code == KeyCode.A) {
                selectIds(shapes.stream().map(Shape::id).toList());
                e.consume();
            } else if (code == KeyCode.G) {
                if (e.isShiftDown()) {
                    ungroupSelection();
                } else {
                    groupSelection();
                }
                e.consume();
            } else if (code == KeyCode.CLOSE_BRACKET) {
                reorder(e.isShiftDown() ? DrawingOps::bringToFront : DrawingOps::bringForward);
                e.consume();
            } else if (code == KeyCode.OPEN_BRACKET) {
                reorder(e.isShiftDown() ? DrawingOps::sendToBack : DrawingOps::sendBackward);
                e.consume();
            }
            return;
        }
        if ((code == KeyCode.DELETE || code == KeyCode.BACK_SPACE) && !selection.isEmpty()) {
            deleteSelection();
            e.consume();
        } else if (code == KeyCode.ESCAPE) {
            selection.clear();
            redraw();
            e.consume();
        } else if (!e.isAltDown()) {
            for (Tool t : Tool.values()) {
                if (code.getName().equalsIgnoreCase(t.key)) {
                    selectTool(t);
                    e.consume();
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------------ text tool

    private void openTextEditor(Point p) {
        TextField field = new TextField();
        double fontSize = textSize();
        field.setFont(Font.font(FONT_FAMILY, fontSize));
        field.setStyle("-fx-background-color: rgba(255,255,255,0.85); -fx-border-color: #4a90d9; -fx-padding: 0 2 0 2;"
                + "-fx-text-fill: " + toHex(colorPicker.getValue()) + ";");
        field.setPrefColumnCount(16);
        field.relocate(p.x() - 3, p.y() - 2);
        field.setUserData(p);
        field.setOnKeyPressed(k -> {
            if (k.getCode() == KeyCode.ENTER) {
                commitTextEditor();
                focusCanvas();
                k.consume();
            } else if (k.getCode() == KeyCode.ESCAPE) {
                cancelTextEditor();
                focusCanvas();
                k.consume();
            }
        });
        field.focusedProperty().addListener((obs, was, is) -> {
            if (!is && textEditor == field) {
                Platform.runLater(this::commitTextEditor);
            }
        });
        textEditor = field;
        surface.getChildren().add(field);
        Platform.runLater(field::requestFocus);
    }

    private void commitTextEditor() {
        TextField field = textEditor;
        if (field == null) {
            return;
        }
        textEditor = null;
        surface.getChildren().remove(field);
        String text = field.getText();
        if (text != null && !text.isBlank()) {
            Point p = (Point) field.getUserData();
            addShape(Shape.of(ShapeType.TEXT, toHex(colorPicker.getValue()), widthBox.getValue(), false,
                    List.of(p), text, field.getFont().getSize()));
        }
    }

    private void cancelTextEditor() {
        if (textEditor != null) {
            surface.getChildren().remove(textEditor);
            textEditor = null;
        }
    }

    // ------------------------------------------------------------------ model changes

    private Shape newShape(ShapeType type, List<Point> points) {
        boolean fillable = type.isNode();
        return Shape.of(type, toHex(colorPicker.getValue()), widthBox.getValue(),
                fillable && fillBox.isSelected(), points, null, 0)
                .withStyle(toHex(colorPicker.getValue()), widthBox.getValue(), fillable && fillBox.isSelected(),
                        fillable ? toHex(fillColorPicker.getValue()) : null, 0);
    }

    private void addShape(Shape shape) {
        pushUndo();
        shapes.add(shape);
        changed();
    }

    public void undo() {
        if (undoStack.isEmpty()) {
            return;
        }
        redoStack.push(List.copyOf(shapes));
        replaceShapes(undoStack.pop());
    }

    public void redo() {
        if (redoStack.isEmpty()) {
            return;
        }
        undoStack.push(List.copyOf(shapes));
        replaceShapes(redoStack.pop());
    }

    public void clear() {
        if (!shapes.isEmpty()) {
            pushUndo();
            replaceShapes(List.of());
        }
    }

    private void replaceShapes(List<Shape> newShapes) {
        shapes.clear();
        shapes.addAll(newShapes);
        // Keep the shapes that still exist selected, e.g. across undo/redo.
        Set<String> existing = new java.util.HashSet<>();
        shapes.forEach(x -> existing.add(x.id()));
        selection.retainAll(existing);
        syncControlsFromSelection();
        changed();
    }

    private void pushUndo() {
        undoStack.push(List.copyOf(shapes));
        if (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    private void changed() {
        redraw();
        document.setContent(DrawingData.toJson(shapes));
        onChange.run();
    }

    // ------------------------------------------------------------------ rendering

    private void redraw() {
        onStatusChange.run();
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setTransform(renderScale, 0, 0, renderScale, 0, 0); // draw in drawing units at the render resolution
        gc.setFill(Color.WHITE);
        gc.fillRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
        gc.setStroke(Color.web("#eef0f3"));
        gc.setLineWidth(1);
        for (double x = GRID; x < CANVAS_WIDTH; x += GRID) {
            gc.strokeLine(x + 0.5, 0, x + 0.5, CANVAS_HEIGHT);
        }
        for (double y = GRID; y < CANVAS_HEIGHT; y += GRID) {
            gc.strokeLine(0, y + 0.5, CANVAS_WIDTH, y + 0.5);
        }
        for (Shape s : shapes) {
            drawShape(gc, s);
        }
        if (preview != null) {
            drawShape(gc, preview);
        }
        // One dashed frame per selected shape, or per group.
        Map<String, Bounds> frames = new java.util.LinkedHashMap<>();
        for (Shape s : shapes) {
            if (selection.contains(s.id())) {
                frames.merge(s.groupId() != null ? s.groupId() : s.id(), bounds(s), DrawingPane::union);
            }
        }
        gc.setStroke(Color.web("#2f80ed"));
        gc.setLineWidth(1);
        gc.setLineDashes(5, 4);
        for (Bounds b : frames.values()) {
            gc.strokeRect(b.getMinX() - 4, b.getMinY() - 4, b.getWidth() + 8, b.getHeight() + 8);
        }
        gc.setLineDashes((double[]) null);
        if (marqueeStart != null && marqueeEnd != null) {
            Bounds m = box(marqueeStart, marqueeEnd);
            gc.setFill(Color.web("#2f80ed", 0.08));
            gc.fillRect(m.getMinX(), m.getMinY(), m.getWidth(), m.getHeight());
            gc.setLineDashes(4, 3);
            gc.strokeRect(m.getMinX(), m.getMinY(), m.getWidth(), m.getHeight());
            gc.setLineDashes((double[]) null);
        }
        if (!selection.isEmpty()) {
            for (Point h : selectionHandles()) {
                gc.setFill(Color.WHITE);
                gc.fillRect(h.x() - HANDLE_SIZE / 2, h.y() - HANDLE_SIZE / 2, HANDLE_SIZE, HANDLE_SIZE);
                gc.setStroke(Color.web("#2f80ed"));
                gc.strokeRect(h.x() - HANDLE_SIZE / 2, h.y() - HANDLE_SIZE / 2, HANDLE_SIZE, HANDLE_SIZE);
            }
        }
    }

    private void drawShape(GraphicsContext gc, Shape s) {
        Color color = Color.web(s.color());
        double w = s.strokeWidth();
        gc.setStroke(color);
        gc.setFill(color);
        gc.setLineWidth(w);
        gc.setLineCap(StrokeLineCap.ROUND);
        gc.setLineJoin(StrokeLineJoin.ROUND);
        List<Point> pts = s.points();
        switch (s.type()) {
            case PEN -> {
                if (pts.size() == 2 && pts.get(0).equals(pts.get(1))) {
                    gc.fillOval(pts.get(0).x() - w / 2, pts.get(0).y() - w / 2, w, w);
                    return;
                }
                gc.beginPath();
                gc.moveTo(pts.get(0).x(), pts.get(0).y());
                for (int i = 1; i < pts.size(); i++) {
                    gc.lineTo(pts.get(i).x(), pts.get(i).y());
                }
                gc.stroke();
            }
            case LINE -> gc.strokeLine(pts.get(0).x(), pts.get(0).y(), pts.get(1).x(), pts.get(1).y());
            case ARROW -> drawArrow(gc, pts.get(0), pts.get(1), w);
            case RECTANGLE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                if (s.filled()) {
                    gc.setFill(Color.web(s.effectiveFillColor()));
                    gc.fillRect(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
                }
                gc.strokeRect(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
            }
            case ELLIPSE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                if (s.filled()) {
                    gc.setFill(Color.web(s.effectiveFillColor()));
                    gc.fillOval(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
                }
                gc.strokeOval(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
            }
            case IMAGE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                Image image = decodeImage(s.image());
                if (image != null) {
                    gc.drawImage(image, b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
                } else { // unreadable picture: grey box with a cross
                    gc.setStroke(Color.GRAY);
                    gc.setLineWidth(1);
                    gc.strokeRect(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
                    gc.strokeLine(b.getMinX(), b.getMinY(), b.getMaxX(), b.getMaxY());
                    gc.strokeLine(b.getMaxX(), b.getMinY(), b.getMinX(), b.getMaxY());
                }
            }
            case TEXT -> {
                gc.setFont(Font.font(FONT_FAMILY, s.fontSize()));
                gc.setTextBaseline(VPos.TOP);
                gc.fillText(s.text(), pts.get(0).x(), pts.get(0).y());
            }
        }
    }

    private static void drawArrow(GraphicsContext gc, Point from, Point to, double w) {
        double angle = Math.atan2(to.y() - from.y(), to.x() - from.x());
        double head = 10 + w * 2.5;
        double spread = Math.toRadians(25);
        // Stop the shaft at the base of the head so the tip stays sharp.
        double baseX = to.x() - Math.cos(angle) * head * 0.8;
        double baseY = to.y() - Math.sin(angle) * head * 0.8;
        gc.strokeLine(from.x(), from.y(), baseX, baseY);
        gc.fillPolygon(
                new double[]{to.x(), to.x() - head * Math.cos(angle - spread), to.x() - head * Math.cos(angle + spread)},
                new double[]{to.y(), to.y() - head * Math.sin(angle - spread), to.y() - head * Math.sin(angle + spread)},
                3);
    }

    // ------------------------------------------------------------------ selection, resize, clipboard

    /** The selected shape when exactly one shape is selected, else null. */
    private Shape singleSelected() {
        if (selection.size() != 1) {
            return null;
        }
        int index = indexOf(selection.iterator().next());
        return index >= 0 ? shapes.get(index) : null;
    }

    private List<Shape> selectedShapes() {
        return shapes.stream().filter(x -> selection.contains(x.id())).toList();
    }

    private int indexOf(String id) {
        for (int i = 0; i < shapes.size(); i++) {
            if (shapes.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    /** Selects the given shapes (and their groups) with the Select tool. */
    public void selectIds(java.util.Collection<String> ids) {
        if (tool != Tool.SELECT) {
            selectTool(Tool.SELECT);
        }
        selection.clear();
        selection.addAll(DrawingOps.expandToGroups(shapes, ids));
        syncControlsFromSelection();
        redraw();
        focusCanvas();
    }

    public Set<String> getSelection() {
        return Set.copyOf(selection);
    }

    private void selectLast() {
        selectIds(List.of(shapes.get(shapes.size() - 1).id()));
    }

    private void deleteSelection() {
        if (selection.isEmpty()) {
            return;
        }
        pushUndo();
        shapes.removeIf(x -> selection.contains(x.id()));
        selection.clear();
        changed();
    }

    private void copySelection() {
        if (selection.isEmpty()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.put(SHAPES_FORMAT, DrawingData.toJson(selectedShapes()));
        Clipboard.getSystemClipboard().setContent(content);
    }

    private void duplicateSelection() {
        if (!selection.isEmpty()) {
            addCopies(selectedShapes());
        }
    }

    /** Adds copies (new ids, own groups) offset by 20px, and selects them. */
    private void addCopies(List<Shape> originals) {
        Map<String, String> newGroups = new java.util.HashMap<>();
        List<String> ids = new ArrayList<>();
        pushUndo();
        for (Shape s : originals) {
            String group = s.groupId() == null ? null : newGroups.computeIfAbsent(s.groupId(), g -> "g" + DrawingData.newId());
            Shape copy = s.withId(DrawingData.newId()).withGroup(group).translate(20, 20);
            shapes.add(copy);
            ids.add(copy.id());
        }
        changed();
        selectIds(ids);
    }

    // ------------------------------------------------------------------ stacking order and groups

    private void reorder(java.util.function.BiFunction<List<Shape>, Set<String>, List<Shape>> operation) {
        if (selection.isEmpty()) {
            return;
        }
        List<Shape> reordered = operation.apply(List.copyOf(shapes), Set.copyOf(selection));
        if (!reordered.equals(shapes)) {
            pushUndo();
            shapes.clear();
            shapes.addAll(reordered);
            changed();
        }
    }

    public void bringToFront() {
        reorder(DrawingOps::bringToFront);
    }

    public void sendToBack() {
        reorder(DrawingOps::sendToBack);
    }

    public void groupSelection() {
        if (selection.size() < 2) {
            return;
        }
        reorder(DrawingOps::group);
        selection.addAll(DrawingOps.expandToGroups(shapes, selection));
        redraw();
    }

    public void ungroupSelection() {
        boolean grouped = selectedShapes().stream().anyMatch(x -> x.groupId() != null);
        if (grouped) {
            reorder(DrawingOps::ungroup);
        }
    }

    /** Right-click menu: clipboard, order and grouping, like Office. */
    private void showContextMenu(javafx.scene.input.ContextMenuEvent e) {
        Point p = new Point(e.getX(), e.getY());
        int hit = hitIndex(p);
        if (hit >= 0 && !selection.contains(shapes.get(hit).id())) {
            selectIds(List.of(shapes.get(hit).id()));
        } else if (tool != Tool.SELECT) {
            selectTool(Tool.SELECT);
        }
        boolean none = selection.isEmpty();
        boolean grouped = selectedShapes().stream().anyMatch(x -> x.groupId() != null);
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(
                menuItem("Cut", "Ctrl+X", none, () -> { copySelection(); deleteSelection(); }),
                menuItem("Copy", "Ctrl+C", none, this::copySelection),
                menuItem("Paste", "Ctrl+V", false, this::paste),
                menuItem("Duplicate", "Ctrl+D", none, this::duplicateSelection),
                menuItem("Delete", "Del", none, this::deleteSelection),
                new javafx.scene.control.SeparatorMenuItem(),
                menuItem("Bring to Front", "Ctrl+Shift+]", none, this::bringToFront),
                menuItem("Bring Forward", "Ctrl+]", none, () -> reorder(DrawingOps::bringForward)),
                menuItem("Send Backward", "Ctrl+[", none, () -> reorder(DrawingOps::sendBackward)),
                menuItem("Send to Back", "Ctrl+Shift+[", none, this::sendToBack),
                new javafx.scene.control.SeparatorMenuItem(),
                menuItem("Group", "Ctrl+G", selection.size() < 2, this::groupSelection),
                menuItem("Ungroup", "Ctrl+Shift+G", !grouped, this::ungroupSelection),
                new javafx.scene.control.SeparatorMenuItem(),
                menuItem("Select All", "Ctrl+A", shapes.isEmpty(), () -> selectIds(shapes.stream().map(Shape::id).toList())));
        menu.show(surface, e.getScreenX(), e.getScreenY());
        e.consume();
    }

    private static javafx.scene.control.MenuItem menuItem(String text, String shortcut, boolean disabled, Runnable action) {
        javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(text);
        if (shortcut != null) {
            // Shown right-aligned, like Office; the keys themselves are handled by onKeyPressed.
            item.setAccelerator(javafx.scene.input.KeyCombination.valueOf(shortcut
                    .replace("Ctrl", "Shortcut").replace("]", "CLOSE_BRACKET").replace("[", "OPEN_BRACKET")
                    .replace("Del", "DELETE")));
        }
        item.setDisable(disabled);
        item.setOnAction(ev -> action.run());
        return item;
    }

    private static Bounds union(Bounds a, Bounds b) {
        double minX = Math.min(a.getMinX(), b.getMinX());
        double minY = Math.min(a.getMinY(), b.getMinY());
        return new BoundingBox(minX, minY, Math.max(a.getMaxX(), b.getMaxX()) - minX, Math.max(a.getMaxY(), b.getMaxY()) - minY);
    }

    /**
     * Ctrl+V: shapes copied in NextPad, an image (e.g. a screenshot), an image file copied in
     * Explorer, or plain text (as a text shape).
     */
    private void paste() {
        Clipboard cb = Clipboard.getSystemClipboard();
        try {
            if (cb.hasContent(SHAPES_FORMAT)) {
                List<Shape> pasted = DrawingData.fromJson((String) cb.getContent(SHAPES_FORMAT));
                if (!pasted.isEmpty()) {
                    addCopies(pasted);
                }
            } else if (cb.hasImage()) {
                insertImageBytes(toPng(cb.getImage()), "image/png", null);
            } else if (cb.hasFiles()) {
                for (File f : cb.getFiles()) {
                    if (imageMimeType(f.getName()) != null) {
                        insertImageFile(f, null);
                        return;
                    }
                }
            } else if (cb.hasString() && !cb.getString().isBlank()) {
                Bounds view = visibleArea();
                addShape(Shape.of(ShapeType.TEXT, toHex(colorPicker.getValue()), widthBox.getValue(), false,
                        List.of(new Point(view.getMinX() + 40, view.getMinY() + 40)), cb.getString().strip(),
                        fontSizeBox.getValue()));
                selectLast();
            }
        } catch (IOException | IllegalArgumentException ex) {
            AppDialog.error(window(), "Couldn't paste", ex.getMessage());
        }
    }

    /** Corner handles for boxes and images, end handles for lines and arrows. */
    private static List<Point> handles(Shape s) {
        List<Point> pts = s.points();
        if (s.type() == ShapeType.LINE || s.type() == ShapeType.ARROW) {
            return pts;
        }
        if (s.isNode() || s.type() == ShapeType.IMAGE) {
            Bounds b = box(pts.get(0), pts.get(1));
            return List.of(new Point(b.getMinX(), b.getMinY()), new Point(b.getMaxX(), b.getMinY()),
                    new Point(b.getMaxX(), b.getMaxY()), new Point(b.getMinX(), b.getMaxY()));
        }
        return List.of();
    }

    /** Shapes that are resized through their own geometry (boxes, images, lines, arrows). */
    private static boolean hasOwnHandles(Shape s) {
        return s != null && !handles(s).isEmpty();
    }

    /**
     * Handles for the current selection: the shape's own handles for a single box/image/line,
     * otherwise the four corners of the selection's bounding box (text, pen, groups, several shapes).
     */
    private List<Point> selectionHandles() {
        Shape single = singleSelected();
        if (hasOwnHandles(single)) {
            return handles(single);
        }
        Bounds b = selectionBounds();
        if (b == null) {
            return List.of();
        }
        return List.of(new Point(b.getMinX(), b.getMinY()), new Point(b.getMaxX(), b.getMinY()),
                new Point(b.getMaxX(), b.getMaxY()), new Point(b.getMinX(), b.getMaxY()));
    }

    private Bounds selectionBounds() {
        Bounds result = null;
        for (Shape s : selectedShapes()) {
            result = result == null ? bounds(s) : union(result, bounds(s));
        }
        return result;
    }

    /**
     * Scales the selection by dragging corner {@code resizeHandle} to {@code p}, keeping the opposite
     * corner fixed. Text alone keeps its proportions (its font is scaled); otherwise Shift keeps them.
     */
    private void scaleSelection(Point p, boolean shift) {
        Bounds b = scaleBox;
        Point[] corners = {new Point(b.getMinX(), b.getMinY()), new Point(b.getMaxX(), b.getMinY()),
                new Point(b.getMaxX(), b.getMaxY()), new Point(b.getMinX(), b.getMaxY())};
        Point fixed = corners[(resizeHandle + 2) % 4];
        Point corner = corners[resizeHandle];
        double spanX = corner.x() - fixed.x();
        double spanY = corner.y() - fixed.y();
        double sx = spanX == 0 ? 1 : (p.x() - fixed.x()) / spanX;
        double sy = spanY == 0 ? 1 : (p.y() - fixed.y()) / spanY;
        boolean onlyText = scaleOriginals.stream().allMatch(x -> x.type() == ShapeType.TEXT);
        if (onlyText || shift) {
            double scale = Math.max(Math.abs(sx), Math.abs(sy));
            sx = scale;
            sy = scale;
        }
        sx = Math.max(0.05, sx); // no flipping, no collapsing to nothing
        sy = Math.max(0.05, sy);
        for (Shape original : scaleOriginals) {
            int index = indexOf(original.id());
            if (index >= 0) {
                shapes.set(index, scaled(original, fixed, sx, sy));
            }
        }
    }

    private static Shape scaled(Shape s, Point fixed, double sx, double sy) {
        List<Point> moved = new ArrayList<>(s.points().size());
        for (Point q : s.points()) {
            moved.add(new Point(fixed.x() + (q.x() - fixed.x()) * sx, fixed.y() + (q.y() - fixed.y()) * sy));
        }
        Shape result = s.withPoints(moved);
        if (s.type() == ShapeType.TEXT) {
            double fontSize = Math.max(4, Math.round(s.fontSize() * Math.min(sx, sy) * 10) / 10.0);
            result = result.withStyle(s.color(), s.strokeWidth(), s.filled(), s.fillColor(), fontSize);
        }
        return result;
    }

    private int handleAt(Point p) {
        if (selection.isEmpty()) {
            return -1;
        }
        List<Point> hs = selectionHandles();
        for (int i = 0; i < hs.size(); i++) {
            if (Math.abs(p.x() - hs.get(i).x()) <= HANDLE_SIZE && Math.abs(p.y() - hs.get(i).y()) <= HANDLE_SIZE) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Resizes by dragging handle {@code h} to {@code p}. Images keep their proportions unless Shift
     * is held; other boxes resize freely unless Shift is held.
     */
    private static Shape resized(Shape orig, int h, Point p, boolean shift) {
        List<Point> pts = orig.points();
        if (orig.type() == ShapeType.LINE || orig.type() == ShapeType.ARROW) {
            Point other = pts.get(1 - h);
            Point moved = shift ? constrain(other, p, Tool.LINE) : p;
            return orig.withPoints(h == 0 ? List.of(moved, other) : List.of(other, moved));
        }
        Bounds b = box(pts.get(0), pts.get(1));
        Point[] corners = {new Point(b.getMinX(), b.getMinY()), new Point(b.getMaxX(), b.getMinY()),
                new Point(b.getMaxX(), b.getMaxY()), new Point(b.getMinX(), b.getMaxY())};
        Point fixed = corners[(h + 2) % 4];
        double dx = p.x() - fixed.x();
        double dy = p.y() - fixed.y();
        boolean keepRatio = (orig.type() == ShapeType.IMAGE) != shift;
        if (keepRatio && b.getWidth() > 0 && b.getHeight() > 0) {
            double scale = Math.max(Math.abs(dx) / b.getWidth(), Math.abs(dy) / b.getHeight());
            double sx = (h == 1 || h == 2) ? 1 : -1;
            double sy = (h >= 2) ? 1 : -1;
            dx = sx * Math.max(4, b.getWidth() * scale);
            dy = sy * Math.max(4, b.getHeight() * scale);
        }
        if (Math.abs(dx) < 4) {
            dx = Math.copySign(4, dx == 0 ? 1 : dx);
        }
        if (Math.abs(dy) < 4) {
            dy = Math.copySign(4, dy == 0 ? 1 : dy);
        }
        return orig.withPoints(List.of(fixed, new Point(fixed.x() + dx, fixed.y() + dy)));
    }

    /** Select tool: resize cursors over handles, move cursor over shapes. */
    private void onMoved(MouseEvent e) {
        if (tool != Tool.SELECT) {
            return;
        }
        Point p = new Point(e.getX(), e.getY());
        int handle = handleAt(p);
        if (handle >= 0) {
            Shape single = singleSelected();
            boolean lineEnd = single != null && (single.type() == ShapeType.LINE || single.type() == ShapeType.ARROW);
            surface.setCursor(lineEnd ? Cursor.CROSSHAIR : switch (handle) {
                case 0 -> Cursor.NW_RESIZE;
                case 1 -> Cursor.NE_RESIZE;
                case 2 -> Cursor.SE_RESIZE;
                default -> Cursor.SW_RESIZE;
            });
        } else {
            surface.setCursor(hitIndex(p) >= 0 ? Cursor.MOVE : Cursor.DEFAULT);
        }
    }

    // ------------------------------------------------------------------ images

    private void insertImageWithDialog() {
        commitTextEditor();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Insert Image");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
        File file = chooser.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            focusCanvas();
            return;
        }
        try {
            insertImageFile(file, null);
        } catch (IOException | IllegalArgumentException ex) {
            AppDialog.error(window(), "Couldn't insert the image", ex.getMessage());
        }
    }

    /** Inserts an image file centred on {@code at}, or in the middle of the visible area. */
    public void insertImageFile(File file, Point at) throws IOException {
        String mime = imageMimeType(file.getName());
        if (mime == null) {
            throw new IllegalArgumentException("only PNG, JPG, GIF and BMP images are supported.");
        }
        insertImageBytes(Files.readAllBytes(file.toPath()), mime, at);
    }

    private void insertImageBytes(byte[] bytes, String mime, Point at) {
        Image image = new Image(new ByteArrayInputStream(bytes));
        if (image.isError() || image.getWidth() <= 0) {
            throw new IllegalArgumentException("the file could not be read as an image.");
        }
        String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
        imageCache.put(dataUrl, image);

        // Large pictures are scaled down to fit the visible area.
        Bounds view = visibleArea();
        double scale = Math.min(1, Math.min(view.getWidth() * 0.8 / image.getWidth(), view.getHeight() * 0.8 / image.getHeight()));
        double w = image.getWidth() * scale;
        double h = image.getHeight() * scale;
        Point center = at != null ? at : new Point(view.getCenterX(), view.getCenterY());
        double x = clamp(center.x() - w / 2, 0, Math.max(0, CANVAS_WIDTH - w));
        double y = clamp(center.y() - h / 2, 0, Math.max(0, CANVAS_HEIGHT - h));
        addShape(Shape.image(dataUrl, new Point(x, y), new Point(x + w, y + h)));
        selectLast(); // ready to move or resize
    }

    private Image decodeImage(String dataUrl) {
        if (dataUrl == null) {
            return null;
        }
        Image cached = imageCache.get(dataUrl);
        if (cached != null || imageCache.containsKey(dataUrl)) {
            return cached;
        }
        Image image = null;
        try {
            int comma = dataUrl.indexOf(',');
            byte[] bytes = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
            Image decoded = new Image(new ByteArrayInputStream(bytes));
            image = decoded.isError() ? null : decoded;
        } catch (IllegalArgumentException e) {
            // invalid base64: drawn as a placeholder
        }
        imageCache.put(dataUrl, image);
        return image;
    }

    private static String imageMimeType(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (name.endsWith(".gif")) {
            return "image/gif";
        }
        if (name.endsWith(".bmp")) {
            return "image/bmp";
        }
        return null;
    }

    private static byte[] toPng(Image image) throws IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        int[] argb = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), argb, 0, w);
        BufferedImage buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        buffered.setRGB(0, 0, w, h, argb, 0, w);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(buffered, "png", out);
        return out.toByteArray();
    }

    /** The part of the canvas currently visible in the scroll pane, in drawing units. */
    private Bounds visibleArea() {
        Bounds viewport = scroll.getViewportBounds();
        double vw = viewport.getWidth() > 0 ? viewport.getWidth() : 800;
        double vh = viewport.getHeight() > 0 ? viewport.getHeight() : 500;
        double x = scroll.getHvalue() * Math.max(0, CANVAS_WIDTH * zoom - vw);
        double y = scroll.getVvalue() * Math.max(0, CANVAS_HEIGHT * zoom - vh);
        return new BoundingBox(x / zoom, y / zoom, Math.min(vw / zoom, CANVAS_WIDTH), Math.min(vh / zoom, CANVAS_HEIGHT));
    }

    // ------------------------------------------------------------------ zoom

    public void zoomIn() {
        zoomTo(nextZoomStep(true), null);
    }

    public void zoomOut() {
        zoomTo(nextZoomStep(false), null);
    }

    public void resetZoom() {
        zoomTo(1, null);
    }

    public double getZoom() {
        return zoom;
    }

    private double nextZoomStep(boolean in) {
        if (in) {
            for (double step : ZOOM_STEPS) {
                if (step > zoom + 0.001) {
                    return step;
                }
            }
            return MAX_ZOOM;
        }
        for (int i = ZOOM_STEPS.length - 1; i >= 0; i--) {
            if (ZOOM_STEPS[i] < zoom - 0.001) {
                return ZOOM_STEPS[i];
            }
        }
        return MIN_ZOOM;
    }

    /**
     * Zooms so that the drawing point {@code anchor} stays where it is on screen
     * (the centre of the visible area when null).
     */
    private void zoomTo(double newZoom, Point2D anchor) {
        newZoom = clamp(newZoom, MIN_ZOOM, MAX_ZOOM);
        if (Math.abs(newZoom - zoom) < 0.0001) {
            return;
        }
        Bounds viewport = scroll.getViewportBounds();
        double vw = viewport.getWidth();
        double vh = viewport.getHeight();
        Bounds visible = visibleArea();
        if (anchor == null) {
            anchor = new Point2D(visible.getCenterX(), visible.getCenterY());
        }
        // Where the anchor is inside the viewport, in screen pixels.
        double ax = (anchor.getX() - visible.getMinX()) * zoom;
        double ay = (anchor.getY() - visible.getMinY()) * zoom;

        zoom = newZoom;
        surfaceScale.setX(zoom);
        surfaceScale.setY(zoom);
        double newRenderScale = clamp(zoom, 1, MAX_RENDER_SCALE);
        if (newRenderScale != renderScale) {
            renderScale = newRenderScale;
            canvas.setWidth(CANVAS_WIDTH * renderScale);
            canvas.setHeight(CANVAS_HEIGHT * renderScale);
            canvasScale.setX(1 / renderScale);
            canvasScale.setY(1 / renderScale);
            redraw();
        }
        scroll.layout();

        double maxX = CANVAS_WIDTH * zoom - vw;
        double maxY = CANVAS_HEIGHT * zoom - vh;
        scroll.setHvalue(maxX > 0 ? clamp((anchor.getX() * zoom - ax) / maxX, 0, 1) : 0);
        scroll.setVvalue(maxY > 0 ? clamp((anchor.getY() * zoom - ay) / maxY, 0, 1) : 0);
        onStatusChange.run();
    }

    private void onDragOver(DragEvent e) {
        Dragboard db = e.getDragboard();
        boolean imageFile = db.hasFiles() && db.getFiles().stream().anyMatch(f -> imageMimeType(f.getName()) != null);
        if (imageFile || db.hasImage()) {
            e.acceptTransferModes(TransferMode.COPY);
        }
        e.consume();
    }

    private void onDragDropped(DragEvent e) {
        Dragboard db = e.getDragboard();
        Point at = new Point(e.getX(), e.getY());
        boolean done = false;
        try {
            if (db.hasFiles()) {
                for (File f : db.getFiles()) {
                    if (imageMimeType(f.getName()) != null) {
                        insertImageFile(f, at);
                        done = true;
                        break;
                    }
                }
            }
            if (!done && db.hasImage()) {
                insertImageBytes(toPng(db.getImage()), "image/png", at);
                done = true;
            }
        } catch (IOException | IllegalArgumentException ex) {
            AppDialog.error(window(), "Couldn't insert the image", ex.getMessage());
        }
        e.setDropCompleted(done);
        e.consume();
    }

    private static DataFormat shapesFormat() {
        String mime = "application/x-nextpad-shapes";
        DataFormat existing = DataFormat.lookupMimeType(mime);
        return existing != null ? existing : new DataFormat(mime);
    }

    // ------------------------------------------------------------------ geometry

    private int hitIndex(Point p) {
        for (int i = shapes.size() - 1; i >= 0; i--) {
            if (hits(shapes.get(i), p)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean hits(Shape s, Point p) {
        double tol = HIT_TOLERANCE + s.strokeWidth() / 2;
        List<Point> pts = s.points();
        switch (s.type()) {
            case PEN -> {
                for (int i = 1; i < pts.size(); i++) {
                    if (segmentDistance(p, pts.get(i - 1), pts.get(i)) <= tol) {
                        return true;
                    }
                }
                return pts.size() == 1 && Math.hypot(p.x() - pts.get(0).x(), p.y() - pts.get(0).y()) <= tol;
            }
            case LINE, ARROW -> {
                return segmentDistance(p, pts.get(0), pts.get(1)) <= tol;
            }
            case RECTANGLE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                boolean inOuter = p.x() >= b.getMinX() - tol && p.x() <= b.getMaxX() + tol
                        && p.y() >= b.getMinY() - tol && p.y() <= b.getMaxY() + tol;
                if (s.filled()) {
                    return inOuter;
                }
                boolean inInner = p.x() > b.getMinX() + tol && p.x() < b.getMaxX() - tol
                        && p.y() > b.getMinY() + tol && p.y() < b.getMaxY() - tol;
                return inOuter && !inInner;
            }
            case ELLIPSE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                double rx = Math.max(b.getWidth() / 2, 0.5);
                double ry = Math.max(b.getHeight() / 2, 0.5);
                double nx = (p.x() - b.getCenterX()) / rx;
                double ny = (p.y() - b.getCenterY()) / ry;
                double d = Math.sqrt(nx * nx + ny * ny);
                double r = Math.min(rx, ry);
                return s.filled() ? d <= 1 + tol / r : Math.abs(d - 1) * r <= tol;
            }
            case TEXT -> {
                return bounds(s).contains(p.x(), p.y());
            }
            case IMAGE -> {
                Bounds b = box(pts.get(0), pts.get(1));
                return p.x() >= b.getMinX() && p.x() <= b.getMaxX() && p.y() >= b.getMinY() && p.y() <= b.getMaxY();
            }
        }
        return false;
    }

    private static Bounds bounds(Shape s) {
        List<Point> pts = s.points();
        if (s.type() == ShapeType.TEXT) {
            Text t = new Text(s.text());
            t.setFont(Font.font(FONT_FAMILY, s.fontSize()));
            Bounds tb = t.getLayoutBounds();
            return new BoundingBox(pts.get(0).x(), pts.get(0).y(), tb.getWidth(), tb.getHeight());
        }
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Point p : pts) {
            minX = Math.min(minX, p.x());
            minY = Math.min(minY, p.y());
            maxX = Math.max(maxX, p.x());
            maxY = Math.max(maxY, p.y());
        }
        double pad = s.strokeWidth() / 2 + (s.type() == ShapeType.ARROW ? 10 + s.strokeWidth() * 2.5 : 0);
        return new BoundingBox(minX - pad, minY - pad, maxX - minX + 2 * pad, maxY - minY + 2 * pad);
    }

    private static Bounds box(Point a, Point b) {
        return new BoundingBox(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()),
                Math.abs(b.x() - a.x()), Math.abs(b.y() - a.y()));
    }

    private static double segmentDistance(Point p, Point a, Point b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double lengthSq = dx * dx + dy * dy;
        double t = lengthSq == 0 ? 0 : Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.y() - a.y()) * dy) / lengthSq));
        return Math.hypot(p.x() - (a.x() + t * dx), p.y() - (a.y() + t * dy));
    }

    /** Shift: lines snap to 45 degrees, rectangles/ellipses become squares/circles. */
    private static Point constrain(Point start, Point p, Tool tool) {
        double dx = p.x() - start.x();
        double dy = p.y() - start.y();
        if (tool == Tool.LINE || tool == Tool.ARROW) {
            double angle = Math.round(Math.atan2(dy, dx) / (Math.PI / 4)) * (Math.PI / 4);
            double length = Math.hypot(dx, dy);
            return new Point(start.x() + Math.cos(angle) * length, start.y() + Math.sin(angle) * length);
        }
        double side = Math.max(Math.abs(dx), Math.abs(dy));
        return new Point(start.x() + Math.copySign(side, dx), start.y() + Math.copySign(side, dy));
    }

    private static ShapeType shapeType(Tool tool) {
        return switch (tool) {
            case LINE -> ShapeType.LINE;
            case ARROW -> ShapeType.ARROW;
            case RECTANGLE -> ShapeType.RECTANGLE;
            case ELLIPSE -> ShapeType.ELLIPSE;
            default -> ShapeType.PEN;
        };
    }

    private double textSize() {
        return fontSizeBox.getValue();
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String toHex(Color c) {
        return String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255),
                Math.round(c.getBlue() * 255));
    }

    private javafx.stage.Window window() {
        return getScene() == null ? null : getScene().getWindow();
    }

    // ------------------------------------------------------------------ export

    private void exportPngWithDialog() {
        commitTextEditor();
        if (shapes.isEmpty()) {
            AppDialog.info(window(), "Nothing to export", "Draw something first, then export it as a PNG image.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export PNG");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image", "*.png"));
        String base = document.getFileName().replaceFirst("\\.[^.]+$", "");
        chooser.setInitialFileName(base + ".png");
        File file = chooser.showSaveDialog(getScene() == null ? null : getScene().getWindow());
        if (file == null) {
            return;
        }
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".png")) {
            file = new File(file.getParentFile(), file.getName() + ".png");
        }
        try {
            exportPng(file);
        } catch (IOException ex) {
            AppDialog.error(window(), "Couldn't export the image", ex.getMessage());
        }
        focusCanvas();
    }

    /** Writes the drawing, cropped to its content plus a margin, on a white background. */
    public void exportPng(File file) throws IOException {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Shape s : shapes) {
            Bounds b = bounds(s);
            minX = Math.min(minX, b.getMinX());
            minY = Math.min(minY, b.getMinY());
            maxX = Math.max(maxX, b.getMaxX());
            maxY = Math.max(maxY, b.getMaxY());
        }
        double x0 = minX - EXPORT_MARGIN;
        double y0 = minY - EXPORT_MARGIN;
        int width = (int) Math.ceil(maxX - minX + 2 * EXPORT_MARGIN);
        int height = (int) Math.ceil(maxY - minY + 2 * EXPORT_MARGIN);

        Canvas out = new Canvas(width, height);
        GraphicsContext gc = out.getGraphicsContext2D();
        gc.setFill(Color.WHITE);
        gc.fillRect(0, 0, width, height);
        gc.translate(-x0, -y0);
        for (Shape s : shapes) {
            drawShape(gc, s);
        }
        WritableImage image = out.snapshot(null, null);
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buffered.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(buffered, "png", file);
    }
}
