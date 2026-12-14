package com.maislog.nextpad.ui.annotate;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Separator;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.List;

/**
 * Draw on the screen to point at things: a transparent, always-on-top layer over the whole monitor,
 * plus a small floating toolbox. Pen, highlighter, arrow and rectangle; Ctrl+Z undoes, Esc exits.
 * Nothing is saved: leaving removes the drawings.
 *
 * <p>While the layer is up it takes the mouse, so the apps underneath can't be clicked. The keyboard
 * still works, e.g. Alt+Tab brings another app to the front, under the drawings.
 */
public class ScreenAnnotator {

    /** Drawing tools. */
    public enum Tool { PEN, HIGHLIGHTER, ARROW, RECTANGLE }

    private static final List<Color> COLORS = List.of(
            Color.web("#e5282f"), Color.web("#ffd400"), Color.web("#22b14c"), Color.web("#1e7bff"), Color.web("#111111"));
    private static final double PEN_WIDTH = 3;
    private static final double HIGHLIGHTER_WIDTH = 20;
    private static final double HIGHLIGHTER_OPACITY = 0.4;

    private final Window owner;
    private Stage overlay;
    private Stage toolbox;
    private Pane canvas;

    private Tool tool = Tool.PEN;
    private Color penColor = COLORS.get(0);
    private Color highlighterColor = COLORS.get(1);
    private final ToggleGroup toolGroup = new ToggleGroup();
    private final ToggleGroup colorGroup = new ToggleGroup();

    // The shape being drawn
    private Node current;
    private double startX;
    private double startY;

    public ScreenAnnotator(Window owner) {
        this.owner = owner;
    }

    public boolean isActive() {
        return overlay != null;
    }

    /** Starts drawing on the monitor NextPad is on, or stops if already drawing. */
    public void toggle() {
        if (isActive()) {
            stop();
        } else {
            start();
        }
    }

    public void start() {
        if (isActive()) {
            return;
        }
        Rectangle2D bounds = screenOf(owner).getBounds();

        canvas = new Pane();
        // Fully transparent pixels let the mouse fall through to the apps below,
        // so the layer is "almost" transparent: invisible, but it catches the pen.
        canvas.setStyle("-fx-background-color: rgba(0, 0, 0, 0.01);");
        canvas.setCursor(Cursor.CROSSHAIR);
        canvas.addEventHandler(MouseEvent.MOUSE_PRESSED, this::onPressed);
        canvas.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::onDragged);
        canvas.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> current = null);

        Scene scene = new Scene(canvas, bounds.getWidth(), bounds.getHeight(), Color.TRANSPARENT);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);

        overlay = new Stage(StageStyle.TRANSPARENT);
        overlay.setTitle("NextPad - Draw on Screen");
        overlay.setAlwaysOnTop(true);
        overlay.setX(bounds.getMinX());
        overlay.setY(bounds.getMinY());
        overlay.setScene(scene);
        overlay.show();

        toolbox = buildToolbox(overlay);
        toolbox.show();
        toolbox.setX(bounds.getMinX() + (bounds.getWidth() - toolbox.getWidth()) / 2);
        toolbox.setY(bounds.getMinY() + 12);

        overlay.requestFocus();
        selectTool(Tool.PEN);
    }

    /** Removes the drawings and the layer; the screen is back to normal. */
    public void stop() {
        if (toolbox != null) {
            toolbox.close();
            toolbox = null;
        }
        if (overlay != null) {
            overlay.close();
            overlay = null;
        }
        canvas = null;
        current = null;
        if (owner instanceof Stage stage) {
            stage.requestFocus();
        }
    }

    public void undo() {
        if (canvas != null && !canvas.getChildren().isEmpty()) {
            canvas.getChildren().remove(canvas.getChildren().size() - 1);
        }
    }

    public void clear() {
        if (canvas != null) {
            canvas.getChildren().clear();
        }
    }

    // ------------------------------------------------------------------ drawing

    private void onPressed(MouseEvent e) {
        if (e.getButton() == MouseButton.SECONDARY) {
            undo(); // right-click removes the last drawing
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        startX = e.getX();
        startY = e.getY();
        current = switch (tool) {
            case PEN, HIGHLIGHTER -> {
                Polyline line = stroke(new Polyline(startX, startY, startX, startY));
                if (tool == Tool.HIGHLIGHTER) {
                    line.setStroke(highlighterColor);
                    line.setStrokeWidth(HIGHLIGHTER_WIDTH);
                    line.setStrokeLineCap(StrokeLineCap.SQUARE);
                    // Opacity on the node, not the colour, so where the stroke crosses itself it doesn't get darker.
                    line.setOpacity(HIGHLIGHTER_OPACITY);
                }
                yield line;
            }
            case ARROW -> new Group(stroke(new Line(startX, startY, startX, startY)), arrowHead());
            case RECTANGLE -> {
                Rectangle rect = stroke(new Rectangle(startX, startY, 0, 0));
                rect.setFill(null);
                rect.setArcWidth(6);
                rect.setArcHeight(6);
                yield rect;
            }
        };
        canvas.getChildren().add(current);
        e.consume();
    }

    private void onDragged(MouseEvent e) {
        if (current == null) {
            return;
        }
        double x = e.getX();
        double y = e.getY();
        if (current instanceof Polyline line) {
            line.getPoints().addAll(x, y);
        } else if (current instanceof Rectangle rect) {
            rect.setX(Math.min(startX, x));
            rect.setY(Math.min(startY, y));
            rect.setWidth(Math.abs(x - startX));
            rect.setHeight(Math.abs(y - startY));
        } else if (current instanceof Group arrow) {
            Line shaft = (Line) arrow.getChildren().get(0);
            Polygon head = (Polygon) arrow.getChildren().get(1);
            double angle = Math.atan2(y - startY, x - startX);
            double headLength = 18;
            double headWidth = 8;
            // The shaft stops at the base of the head, so its thick end doesn't poke through the tip.
            shaft.setEndX(x - Math.cos(angle) * headLength * 0.8);
            shaft.setEndY(y - Math.sin(angle) * headLength * 0.8);
            double baseX = x - Math.cos(angle) * headLength;
            double baseY = y - Math.sin(angle) * headLength;
            head.getPoints().setAll(
                    x, y,
                    baseX + Math.sin(angle) * headWidth, baseY - Math.cos(angle) * headWidth,
                    baseX - Math.sin(angle) * headWidth, baseY + Math.cos(angle) * headWidth);
        }
        e.consume();
    }

    private <T extends Shape> T stroke(T shape) {
        shape.setStroke(penColor);
        shape.setStrokeWidth(PEN_WIDTH);
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        shape.setFill(null);
        shape.setMouseTransparent(true);
        return shape;
    }

    private Polygon arrowHead() {
        Polygon head = new Polygon();
        head.setFill(penColor);
        head.setStroke(penColor);
        head.setStrokeLineJoin(StrokeLineJoin.ROUND);
        head.setMouseTransparent(true);
        return head;
    }

    // ------------------------------------------------------------------ keys and tools

    private void onKey(KeyEvent e) {
        KeyCode code = e.getCode();
        if (code == KeyCode.ESCAPE) {
            stop();
        } else if (e.isShortcutDown() && code == KeyCode.Z) {
            undo();
        } else if (e.isShortcutDown() || e.isAltDown()) {
            return; // leave e.g. Alt+Tab alone
        } else if (code == KeyCode.P) {
            selectTool(Tool.PEN);
        } else if (code == KeyCode.H) {
            selectTool(Tool.HIGHLIGHTER);
        } else if (code == KeyCode.A) {
            selectTool(Tool.ARROW);
        } else if (code == KeyCode.R) {
            selectTool(Tool.RECTANGLE);
        } else if (code == KeyCode.C || code == KeyCode.DELETE) {
            clear();
        } else if (code.isDigitKey() && code.getChar().charAt(0) >= '1' && code.getChar().charAt(0) <= '5') {
            selectColor(COLORS.get(code.getChar().charAt(0) - '1'));
        } else {
            return;
        }
        e.consume();
    }

    private void selectTool(Tool newTool) {
        tool = newTool;
        for (var toggle : toolGroup.getToggles()) {
            toggle.setSelected(toggle.getUserData() == newTool);
        }
        // Show the colour of the chosen tool (pen and highlighter remember their own).
        Color shown = newTool == Tool.HIGHLIGHTER ? highlighterColor : penColor;
        for (var toggle : colorGroup.getToggles()) {
            toggle.setSelected(shown.equals(toggle.getUserData()));
        }
    }

    private void selectColor(Color color) {
        if (tool == Tool.HIGHLIGHTER) {
            highlighterColor = color;
        } else {
            penColor = color;
        }
        selectTool(tool);
    }

    // ------------------------------------------------------------------ toolbox

    private Stage buildToolbox(Stage overlayStage) {
        HBox box = new HBox(4);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(5, 8, 5, 6));
        box.setStyle("-fx-background-color: #f7f7f7; -fx-background-radius: 8; -fx-border-radius: 8;"
                + "-fx-border-color: #b9bec6; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.35), 12, 0.2, 0, 3);");

        Region grip = new Region();
        grip.setPrefSize(8, 24);
        grip.setStyle("-fx-background-color: radial-gradient(radius 60%, #9aa1ab 30%, transparent 32%);"
                + "-fx-background-size: 4 4;");
        grip.setCursor(Cursor.MOVE);
        Tooltip.install(grip, new Tooltip("Drag to move"));
        box.getChildren().add(grip);

        box.getChildren().addAll(
                toolButton(Tool.PEN, penIcon(), "Pen (P)"),
                toolButton(Tool.HIGHLIGHTER, highlighterIcon(), "Highlighter (H)"),
                toolButton(Tool.ARROW, arrowIcon(), "Arrow (A)"),
                toolButton(Tool.RECTANGLE, rectangleIcon(), "Rectangle (R)"),
                new Separator(javafx.geometry.Orientation.VERTICAL));
        for (int i = 0; i < COLORS.size(); i++) {
            box.getChildren().add(colorButton(COLORS.get(i), "Colour (" + (i + 1) + ")"));
        }
        box.getChildren().addAll(
                new Separator(javafx.geometry.Orientation.VERTICAL),
                actionButton("Undo", "Undo the last drawing (Ctrl+Z, or right-click)", this::undo),
                actionButton("Clear", "Remove all drawings (C)", this::clear),
                actionButton("Done", "Stop drawing and go back to the normal screen (Esc)", this::stop));

        Scene scene = new Scene(box, Color.TRANSPARENT);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);

        Stage stage = new Stage(StageStyle.TRANSPARENT);
        stage.initOwner(overlayStage); // stays above the drawing layer
        stage.setAlwaysOnTop(true);
        stage.setScene(scene);

        // Drag the toolbox by its grip (or any empty part of it).
        double[] drag = new double[2];
        box.setOnMousePressed(e -> {
            drag[0] = stage.getX() - e.getScreenX();
            drag[1] = stage.getY() - e.getScreenY();
        });
        box.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() + drag[0]);
            stage.setY(e.getScreenY() + drag[1]);
        });
        // Clicking the toolbox takes the focus; give it back so keys keep working on the layer.
        box.setOnMouseReleased(e -> overlayStage.requestFocus());
        return stage;
    }

    private static final String BUTTON_STYLE = "-fx-padding: 3; -fx-background-radius: 4; -fx-border-radius: 4;"
            + "-fx-border-width: 1; -fx-focus-color: transparent; -fx-faint-focus-color: transparent;";

    private ToggleButton toolButton(Tool forTool, Node icon, String tip) {
        ToggleButton button = new ToggleButton();
        button.setGraphic(icon);
        button.setUserData(forTool);
        button.setToggleGroup(toolGroup);
        button.setTooltip(new Tooltip(tip));
        button.setFocusTraversable(false);
        styleToggle(button);
        button.setOnAction(e -> selectTool(forTool)); // also keeps one tool always selected
        return button;
    }

    private ToggleButton colorButton(Color color, String tip) {
        Circle swatch = new Circle(8, color);
        swatch.setStroke(Color.web("#00000040"));
        ToggleButton button = new ToggleButton();
        button.setGraphic(swatch);
        button.setUserData(color);
        button.setToggleGroup(colorGroup);
        button.setTooltip(new Tooltip(tip));
        button.setFocusTraversable(false);
        styleToggle(button);
        button.setOnAction(e -> selectColor(color));
        return button;
    }

    private Button actionButton(String text, String tip, Runnable action) {
        Button button = new Button(text);
        button.setTooltip(new Tooltip(tip));
        button.setFocusTraversable(false);
        button.setStyle(BUTTON_STYLE + "-fx-padding: 3 8; -fx-background-color: #ffffff; -fx-border-color: #c8ccd2;");
        button.setOnAction(e -> action.run());
        return button;
    }

    private static void styleToggle(ToggleButton button) {
        Runnable restyle = () -> button.setStyle(BUTTON_STYLE + (button.isSelected()
                ? "-fx-background-color: #cce4f7; -fx-border-color: #7eb4ea;"
                : button.isHover()
                    ? "-fx-background-color: #e5f1fb; -fx-border-color: #a8c8ec;"
                    : "-fx-background-color: transparent; -fx-border-color: transparent;"));
        button.selectedProperty().addListener((obs, was, is) -> restyle.run());
        button.hoverProperty().addListener((obs, was, is) -> restyle.run());
        restyle.run();
    }

    // ------------------------------------------------------------------ icons (18 px)

    private static Node penIcon() {
        Polygon body = new Polygon(3, 15, 12, 6, 15, 9, 6, 18, 2, 19);
        body.setFill(Color.web("#e8eef7"));
        body.setStroke(Color.web("#3c4652"));
        body.setStrokeLineJoin(StrokeLineJoin.ROUND);
        Line tip = new Line(12, 6, 15, 9);
        tip.setStroke(Color.web("#3c4652"));
        return new Group(body, tip);
    }

    private static Node highlighterIcon() {
        Rectangle mark = new Rectangle(1, 12, 17, 6);
        mark.setFill(Color.web("#ffd400"));
        mark.setOpacity(0.6);
        Polygon body = new Polygon(5, 12, 12, 3, 17, 7, 10, 15);
        body.setFill(Color.web("#fff3a8"));
        body.setStroke(Color.web("#3c4652"));
        body.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return new Group(mark, body);
    }

    private static Node arrowIcon() {
        Line shaft = new Line(3, 17, 14, 6);
        shaft.setStroke(Color.web("#3c4652"));
        shaft.setStrokeWidth(2);
        shaft.setStrokeLineCap(StrokeLineCap.ROUND);
        Polygon head = new Polygon(17, 3, 9, 5, 15, 11);
        head.setFill(Color.web("#3c4652"));
        return new Group(shaft, head);
    }

    private static Node rectangleIcon() {
        Rectangle rect = new Rectangle(2, 4, 15, 12);
        rect.setFill(null);
        rect.setStroke(Color.web("#3c4652"));
        rect.setStrokeWidth(2);
        rect.setArcWidth(3);
        rect.setArcHeight(3);
        return new Group(rect);
    }

    private static Screen screenOf(Window window) {
        if (window != null) {
            List<Screen> screens = Screen.getScreensForRectangle(
                    window.getX() + window.getWidth() / 2, window.getY() + window.getHeight() / 2, 1, 1);
            if (!screens.isEmpty()) {
                return screens.get(0);
            }
        }
        return Screen.getPrimary();
    }
}
