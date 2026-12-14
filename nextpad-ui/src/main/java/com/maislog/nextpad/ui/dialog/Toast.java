package com.maislog.nextpad.ui.dialog;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * A small dark pill at the bottom of the window ("✓ File saved: notes.md") that fades away by
 * itself. For confirmations that should not interrupt the user, unlike a dialog.
 */
public final class Toast {

    private static Popup current;

    private Toast() {
    }

    public static void success(Window owner, String message) {
        show(owner, AppDialog.Kind.SUCCESS, message);
    }

    public static void info(Window owner, String message) {
        show(owner, AppDialog.Kind.INFO, message);
    }

    public static void show(Window owner, AppDialog.Kind kind, String message) {
        show(owner, kind, message, null, null, Duration.millis(1900));
    }

    /**
     * A toast with a button, e.g. "Closed 7 old tabs · Undo". It stays longer (8 s), and as long as the
     * mouse is over it. Clicking the button runs the action and hides the toast.
     */
    public static void withAction(Window owner, String message, String actionLabel, Runnable action) {
        show(owner, AppDialog.Kind.INFO, message, actionLabel, action, Duration.seconds(8));
    }

    private static void show(Window owner, AppDialog.Kind kind, String message, String actionLabel,
                             Runnable action, Duration stay) {
        if (owner == null || !owner.isShowing()) {
            return;
        }
        if (current != null) {
            current.hide(); // one toast at a time
        }
        SVGPath glyph = new SVGPath();
        glyph.setContent(kind == AppDialog.Kind.SUCCESS ? "M2 7.5 L5.5 11 L12 3.5" : "M7 6 L7 11 M7 2.6 L7 2.8");
        glyph.setFill(Color.TRANSPARENT);
        glyph.setStroke(kind == AppDialog.Kind.SUCCESS ? Color.web("#7ee08a") : Color.web("#9cc2ff"));
        glyph.setStrokeWidth(2.2);
        glyph.setStrokeLineCap(StrokeLineCap.ROUND);

        Label text = new Label(message);
        text.getStyleClass().add("np-toast-text");
        HBox pill = new HBox(10, glyph, text);
        Popup[] self = {null};
        if (actionLabel != null && action != null) {
            Button button = new Button(actionLabel);
            button.getStyleClass().add("np-toast-action");
            button.setOnAction(e -> {
                if (self[0] != null) {
                    self[0].hide();
                }
                action.run();
            });
            pill.getChildren().add(button);
        }
        pill.setAlignment(Pos.CENTER_LEFT);
        pill.getStyleClass().add("np-toast");
        pill.getStylesheets().add(Toast.class.getResource("/dialog.css").toExternalForm());

        Popup popup = new Popup();
        self[0] = popup;
        popup.getContent().add(pill);
        popup.setAutoHide(false);
        popup.setOnShown(e -> {
            popup.setX(owner.getX() + (owner.getWidth() - popup.getWidth()) / 2);
            popup.setY(owner.getY() + owner.getHeight() - popup.getHeight() - 64); // above the status bar
        });
        popup.show(owner);
        current = popup;

        pill.setOpacity(0);
        FadeTransition in = new FadeTransition(Duration.millis(160), pill);
        in.setToValue(1);
        FadeTransition out = new FadeTransition(Duration.millis(400), pill);
        out.setToValue(0);
        SequentialTransition life = new SequentialTransition(in, new PauseTransition(stay), out);
        pill.hoverProperty().addListener((obs, was, hover) -> { // hold still while the mouse is on it
            if (hover) {
                life.pause();
                pill.setOpacity(1);
            } else {
                life.play();
            }
        });
        life.setOnFinished(e -> {
            popup.hide();
            if (current == popup) {
                current = null;
            }
        });
        life.play();
    }
}
