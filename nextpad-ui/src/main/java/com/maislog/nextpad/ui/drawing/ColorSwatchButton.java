package com.maislog.nextpad.ui.drawing;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.stage.Popup;

import java.util.Locale;
import java.util.function.Function;

/**
 * A toolbar colour button in the Office style: an icon with a bar of the current colour under it and a
 * drop-down arrow. The drop-down has a palette, a hex field and a custom picker; with {@code allowNone}
 * it also offers "No colour", shown everywhere as a white swatch with a red slash. The value is
 * {@code null} for no colour.
 */
final class ColorSwatchButton extends Button {

    private static final double CELL = 16;
    /** Columns of the palette: grey, then hues from red round to pink. */
    private static final String[] HUES = {
            "#7f7f7f", "#e03131", "#f08c00", "#f2c200", "#2f9e44", "#0c8599", "#1971c2", "#6741d9", "#c2255c"};

    private final ObjectProperty<Color> value = new SimpleObjectProperty<>(this, "value");
    private final boolean allowNone;
    private final String noneText;
    private final Function<Color, Node> icon;
    private final Popup popup = new Popup();
    private final TextField hexField = new TextField();
    private final ColorPicker customPicker = new ColorPicker();
    private boolean updatingPopup;
    /** Palette cells by colour, to ring the current one. */
    private final java.util.Map<String, StackPane> cells = new java.util.HashMap<>();
    private static final String CELL_STYLE = "-fx-border-color: transparent; -fx-border-width: 1;";
    private static final String CELL_HOVER = "-fx-border-color: #1971c2; -fx-border-width: 1;";
    private static final String CELL_CURRENT = "-fx-border-color: #1e1e1e; -fx-border-width: 1.5;";

    /**
     * @param icon      builds the icon for a colour (null: no colour)
     * @param allowNone whether "No colour" is offered (labelled {@code noneText}, e.g. "No fill")
     */
    ColorSwatchButton(Color initial, Function<Color, Node> icon, boolean allowNone, String noneText, String tooltip) {
        this.icon = icon;
        this.allowNone = allowNone;
        this.noneText = noneText;
        value.set(initial);
        setTooltip(new Tooltip(tooltip));
        getStyleClass().add("color-swatch-button");
        setStyle("-fx-padding: 2 4 2 5;");
        value.addListener((obs, old, now) -> updateGraphic());
        updateGraphic();
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        popup.getContent().add(buildPopupContent());
        setOnAction(e -> togglePopup());
    }

    ObjectProperty<Color> valueProperty() {
        return value;
    }

    Color getValue() {
        return value.get();
    }

    void setValue(Color color) {
        value.set(allowNone || color != null ? color : value.get());
    }

    private void updateGraphic() {
        SVGPath arrow = new SVGPath();
        arrow.setContent("M0 0 L7 0 L3.5 4 Z");
        arrow.setFill(Color.web("#555555"));
        VBox iconAndBar = new VBox(1, icon.apply(value.get()), colorBar(value.get(), 18, 4));
        iconAndBar.setAlignment(Pos.CENTER);
        HBox graphic = new HBox(4, iconAndBar, arrow);
        graphic.setAlignment(Pos.CENTER);
        setGraphic(graphic);
    }

    /** A bar of the colour; no colour is white with a red slash. */
    static Node colorBar(Color color, double width, double height) {
        Rectangle bar = new Rectangle(width, height, color == null ? Color.WHITE : color);
        bar.setStroke(Color.web("#8a8a8a"));
        bar.setStrokeWidth(0.8);
        if (color != null) {
            return bar;
        }
        Line slash = new Line(1, height - 0.5, width - 1, 0.5);
        slash.setStroke(Color.web("#e03131"));
        slash.setStrokeWidth(1.4);
        StackPane pane = new StackPane(bar, slash);
        pane.setMaxSize(width, height);
        return pane;
    }

    private void togglePopup() {
        if (popup.isShowing()) {
            popup.hide();
            return;
        }
        updatingPopup = true;
        try {
            Color c = value.get();
            hexField.setText(c == null ? "" : toHex(c));
            if (c != null) {
                customPicker.setValue(c);
            }
            String current = c == null ? null : toHex(c);
            cells.forEach((hex, cell) -> cell.setStyle(hex.equals(current) ? CELL_CURRENT : CELL_STYLE));
        } finally {
            updatingPopup = false;
        }
        Bounds b = localToScreen(getBoundsInLocal());
        popup.show(this, b.getMinX(), b.getMaxY() + 2);
    }

    private void pick(Color color) {
        popup.hide();
        value.set(color);
    }

    private Node buildPopupContent() {
        VBox box = new VBox(8);
        box.setPadding(new Insets(8));
        box.setStyle("-fx-background-color: white; -fx-border-color: #b8b8b8; -fx-border-width: 1;"
                + " -fx-font-size: 12px;");
        box.setEffect(new DropShadow(8, Color.rgb(0, 0, 0, 0.25)));

        if (allowNone) {
            Button none = new Button(noneText, colorCellGraphic(null));
            none.setMaxWidth(Double.MAX_VALUE);
            none.setAlignment(Pos.CENTER_LEFT);
            none.setGraphicTextGap(8);
            none.setFocusTraversable(false);
            none.setOnAction(e -> pick(null));
            box.getChildren().add(none);
        }

        GridPane grid = new GridPane();
        grid.setHgap(3);
        grid.setVgap(3);
        // Each column runs from a light tint through the colour to a dark shade.
        double[] mix = {0.85, 0.65, 0.4, 0, -0.3, -0.55};
        for (int col = 0; col < HUES.length; col++) {
            Color base = Color.web(HUES[col]);
            for (int row = 0; row < mix.length; row++) {
                Color c = mix[row] >= 0 ? base.interpolate(Color.WHITE, mix[row]) : base.interpolate(Color.BLACK, -mix[row]);
                if (col == 0) { // the grey column goes from white to black
                    c = Color.gray(new double[]{1, 0.85, 0.65, 0.45, 0.25, 0.08}[row]);
                }
                grid.add(colorCell(c), col, row);
            }
        }
        box.getChildren().add(grid);

        hexField.setPromptText("#rrggbb");
        hexField.setPrefColumnCount(7);
        hexField.setTooltip(new Tooltip("A colour as hex (#1971c2) or a CSS name (teal); Enter applies it"));
        hexField.setOnAction(e -> {
            try {
                pick(Color.web(hexField.getText().strip()));
            } catch (IllegalArgumentException ex) {
                hexField.setStyle("-fx-border-color: #e03131;");
            }
        });
        hexField.textProperty().addListener((obs, old, now) -> hexField.setStyle(""));

        customPicker.getStyleClass().add(ColorPicker.STYLE_CLASS_BUTTON);
        customPicker.setStyle("-fx-color-label-visible: false;");
        customPicker.setTooltip(new Tooltip("More colours..."));
        customPicker.valueProperty().addListener((obs, old, now) -> {
            if (!updatingPopup && now != null) {
                pick(now);
            }
        });

        Label hexLabel = new Label("Hex");
        HBox custom = new HBox(6, hexLabel, hexField, customPicker);
        custom.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(hexField, Priority.ALWAYS);
        box.getChildren().add(custom);
        return box;
    }

    private Node colorCell(Color color) {
        StackPane cell = new StackPane(colorCellGraphic(color));
        cell.setPadding(new Insets(1));
        cell.setStyle(CELL_STYLE);
        String hex = toHex(color);
        cells.put(hex, cell);
        cell.setOnMouseEntered(e -> cell.setStyle(CELL_HOVER));
        cell.setOnMouseExited(e -> cell.setStyle(value.get() != null && hex.equals(toHex(value.get())) ? CELL_CURRENT : CELL_STYLE));
        cell.setOnMouseClicked(e -> pick(color));
        Tooltip.install(cell, new Tooltip(toHex(color)));
        return cell;
    }

    private static Node colorCellGraphic(Color color) {
        return colorBar(color, CELL, CELL);
    }

    static String toHex(Color c) {
        return String.format(Locale.ROOT, "#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255),
                Math.round(c.getBlue() * 255));
    }
}
