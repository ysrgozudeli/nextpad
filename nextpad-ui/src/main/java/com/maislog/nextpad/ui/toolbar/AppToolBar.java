package com.maislog.nextpad.ui.toolbar;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Separator;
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
    private Button newDrawingButton;
    private Button mermaidButton;
    private Button jwtButton;
    private Button cronButton;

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

        // Tools
        newDrawingButton = createIconButton(createDrawingIcon(), "New drawing (Ctrl+Shift+N)");
        mermaidButton = createIconButton(createMermaidIcon(), "Mermaid preview (Ctrl+Shift+M)");
        jwtButton = createIconButton(createJwtIcon(), "Decode JWT (Ctrl+Shift+J)");
        cronButton = createIconButton(createCronIcon(), "Explain cron expression (Ctrl+Shift+E)");

        // Add spacing
        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        getItems().addAll(
            newButton,
            openButton,
            new Separator(),
            saveButton,
            saveAllButton,
            new Separator(),
            newDrawingButton,
            mermaidButton,
            jwtButton,
            cronButton,
            spacer
        );
    }

    private StackPane createNewFileIcon() {
        StackPane icon = new StackPane();

        // File shape
        Rectangle file = new Rectangle(16, 20);
        file.setFill(Color.TRANSPARENT);
        file.setStroke(Color.web("#333333"));
        file.setStrokeWidth(1.5);

        // Plus sign
        Line hLine = new Line(-4, 0, 4, 0);
        hLine.setStroke(Color.web("#333333"));
        hLine.setStrokeWidth(1.5);

        Line vLine = new Line(0, -4, 0, 4);
        vLine.setStroke(Color.web("#333333"));
        vLine.setStrokeWidth(1.5);

        Group plus = new Group(hLine, vLine);

        icon.getChildren().addAll(file, plus);
        return icon;
    }

    private StackPane createOpenFileIcon() {
        StackPane icon = new StackPane();

        // Folder shape
        Polygon folder = new Polygon(
            0, 6,
            0, 20,
            20, 20,
            20, 6,
            14, 6,
            12, 3,
            6, 3,
            4, 6
        );
        folder.setFill(Color.TRANSPARENT);
        folder.setStroke(Color.web("#333333"));
        folder.setStrokeWidth(1.5);

        icon.getChildren().add(folder);
        icon.setTranslateY(-2);
        return icon;
    }

    private StackPane createSaveIcon() {
        StackPane icon = new StackPane();

        // Floppy disk shape
        Rectangle disk = new Rectangle(18, 18);
        disk.setFill(Color.TRANSPARENT);
        disk.setStroke(Color.web("#333333"));
        disk.setStrokeWidth(1.5);

        Rectangle notch = new Rectangle(6, 5);
        notch.setFill(Color.TRANSPARENT);
        notch.setStroke(Color.web("#333333"));
        notch.setStrokeWidth(1.5);
        notch.setTranslateY(-6.5);

        Rectangle label = new Rectangle(10, 3);
        label.setFill(Color.web("#333333"));
        label.setTranslateY(4);

        icon.getChildren().addAll(disk, notch, label);
        return icon;
    }

    private StackPane createSaveAllIcon() {
        StackPane icon = new StackPane();

        // Two overlapping floppy disks
        Rectangle disk1 = new Rectangle(14, 14);
        disk1.setFill(Color.TRANSPARENT);
        disk1.setStroke(Color.web("#333333"));
        disk1.setStrokeWidth(1.5);
        disk1.setTranslateX(-2);
        disk1.setTranslateY(-2);

        Rectangle disk2 = new Rectangle(14, 14);
        disk2.setFill(Color.web("#f0f0f0"));
        disk2.setStroke(Color.web("#333333"));
        disk2.setStrokeWidth(1.5);
        disk2.setTranslateX(2);
        disk2.setTranslateY(2);

        Rectangle label = new Rectangle(8, 2);
        label.setFill(Color.web("#333333"));
        label.setTranslateX(2);
        label.setTranslateY(4);

        icon.getChildren().addAll(disk1, disk2, label);
        return icon;
    }

    private static final Color ICON = Color.web("#333333");

    private static <T extends javafx.scene.shape.Shape> T stroked(T shape) {
        shape.setFill(Color.TRANSPARENT);
        shape.setStroke(ICON);
        shape.setStrokeWidth(1.5);
        return shape;
    }

    /** A small canvas with a pencil stroke and a square: "drawing". */
    private StackPane createDrawingIcon() {
        Rectangle box = stroked(new Rectangle(0, 8, 9, 9));
        Circle circle = stroked(new Circle(15, 5, 4));
        CubicCurve squiggle = stroked(new CubicCurve(2, 19, 6, 13, 12, 23, 19, 15));
        return new StackPane(new Group(box, circle, squiggle));
    }

    /** Three boxes connected by lines: "diagram". */
    private StackPane createMermaidIcon() {
        Rectangle top = stroked(new Rectangle(6, 0, 8, 6));
        Rectangle left = stroked(new Rectangle(0, 14, 8, 6));
        Rectangle right = stroked(new Rectangle(12, 14, 8, 6));
        Line a = stroked(new Line(10, 6, 4, 14));
        Line b = stroked(new Line(10, 6, 16, 14));
        return new StackPane(new Group(top, left, right, a, b));
    }

    /** A key: "token". */
    private StackPane createJwtIcon() {
        Circle head = stroked(new Circle(5, 10, 4.5));
        Line shaft = stroked(new Line(9.5, 10, 20, 10));
        Line tooth1 = stroked(new Line(16, 10, 16, 14));
        Line tooth2 = stroked(new Line(19, 10, 19, 13));
        return new StackPane(new Group(head, shaft, tooth1, tooth2));
    }

    /** A clock: "schedule". */
    private StackPane createCronIcon() {
        Circle face = stroked(new Circle(10, 10, 9));
        Line hour = stroked(new Line(10, 10, 10, 4.5));
        Line minute = stroked(new Line(10, 10, 14.5, 12.5));
        return new StackPane(new Group(face, hour, minute));
    }

    private Button createIconButton(StackPane icon, String tooltipText) {
        Button button = new Button();
        button.setGraphic(icon);

        // Create tooltip with lighter background
        Tooltip tooltip = new Tooltip(tooltipText);
        tooltip.setStyle("-fx-background-color: #e0e0e0; -fx-text-fill: #000000; -fx-font-size: 12px;");
        button.setTooltip(tooltip);

        button.setFocusTraversable(false);
        button.setStyle("-fx-background-color: transparent; -fx-padding: 6;");

        // Hover effect - lighter gray
        button.setOnMouseEntered(e ->
            button.setStyle("-fx-background-color: #f8f8f8; -fx-padding: 6; -fx-background-radius: 3;")
        );
        button.setOnMouseExited(e ->
            button.setStyle("-fx-background-color: transparent; -fx-padding: 6;")
        );

        return button;
    }

    private void styleToolBar() {
        setPadding(new Insets(5, 5, 5, 5));
        setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #d0d0d0; -fx-border-width: 0 0 1 0;");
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

    public Button getNewDrawingButton() {
        return newDrawingButton;
    }

    public Button getMermaidButton() {
        return mermaidButton;
    }

    public Button getJwtButton() {
        return jwtButton;
    }

    public Button getCronButton() {
        return cronButton;
    }
}
