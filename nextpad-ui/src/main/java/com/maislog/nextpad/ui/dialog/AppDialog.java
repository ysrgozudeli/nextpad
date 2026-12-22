package com.maislog.nextpad.ui.dialog;

import javafx.animation.FadeTransition;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.TextAlignment;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/**
 * NextPad's dialog: a rounded white card with a soft shadow, an icon on top, a bold title,
 * a short message and clearly ranked buttons (filled primary, outlined secondary, red destructive).
 * Enter triggers the primary button, Esc cancels. It opens centred on its window with a quick fade.
 */
public final class AppDialog {

    public enum Kind { INFO, SUCCESS, WARNING, ERROR }

    public enum ButtonStyle { PRIMARY, SECONDARY, DANGER }

    /** A button: {@code id} is returned when it is clicked. */
    public record Choice(String id, String label, ButtonStyle style) {
    }

    public enum SaveChoice { SAVE, DONT_SAVE, CANCEL }

    private static final String STYLESHEET = AppDialog.class.getResource("/dialog.css").toExternalForm();
    private static final double CARD_WIDTH = 400;
    /** Key in the extra node's properties: the card width it needs, when wider than the default. */
    public static final String WIDTH_PROPERTY = "appDialog.width";

    private AppDialog() {
    }

    public static void info(Window owner, String title, String message) {
        show(owner, Kind.INFO, null, title, message, List.of(new Choice("ok", "OK", ButtonStyle.PRIMARY)), "ok", "ok");
    }

    public static void warning(Window owner, String title, String message) {
        show(owner, Kind.WARNING, null, title, message, List.of(new Choice("ok", "OK", ButtonStyle.PRIMARY)), "ok", "ok");
    }

    public static void error(Window owner, String title, String message) {
        show(owner, Kind.ERROR, null, title, message, List.of(new Choice("ok", "OK", ButtonStyle.PRIMARY)), "ok", "ok");
    }

    /** A dialog with a custom icon on top (e.g. the app icon for "About"). */
    public static void message(Window owner, Node icon, String title, String message) {
        message(owner, icon, title, message, null);
    }

    /** Like {@link #message}, with extra content (e.g. links) below the message. */
    public static void message(Window owner, Node icon, String title, String message, Node extra) {
        show(owner, Kind.INFO, icon, title, message, extra,
                List.of(new Choice("ok", "OK", ButtonStyle.PRIMARY)), "ok", "ok");
    }

    /** "Save changes to "x"?" with Save / Don't Save / Cancel. */
    public static SaveChoice confirmSave(Window owner, String fileName) {
        String answer = show(owner, Kind.WARNING, null,
                "Save changes to “" + fileName + "”?",
                "Your changes will be lost if you don't save them.",
                List.of(new Choice("dont", "Don't Save", ButtonStyle.DANGER),
                        new Choice("cancel", "Cancel", ButtonStyle.SECONDARY),
                        new Choice("save", "Save", ButtonStyle.PRIMARY)),
                "save", "cancel");
        return switch (answer) {
            case "save" -> SaveChoice.SAVE;
            case "dont" -> SaveChoice.DONT_SAVE;
            default -> SaveChoice.CANCEL;
        };
    }

    /**
     * Shows a dialog and waits for an answer.
     *
     * @param icon      a custom icon, or null for the icon of {@code kind}
     * @param defaultId the choice triggered by Enter (gets focus)
     * @param cancelId  the choice returned for Esc
     * @return the id of the chosen button
     */
    public static String show(Window owner, Kind kind, Node icon, String title, String message,
                              List<Choice> choices, String defaultId, String cancelId) {
        return show(owner, kind, icon, title, message, null, choices, defaultId, cancelId);
    }

    /** As {@link #show(Window, Kind, Node, String, String, List, String, String)}, with extra content. */
    public static String show(Window owner, Kind kind, Node icon, String title, String message, Node extra,
                              List<Choice> choices, String defaultId, String cancelId) {
        return show(owner, kind, icon, title, message, extra, choices, defaultId, cancelId, null, null);
    }

    /**
     * As above, for dialogs with input: {@code accept} is asked before a button closes the dialog and
     * may keep it open (e.g. to show what is wrong with the input) by returning false. Esc always closes.
     * {@code initialFocus} gets the keyboard focus instead of the default button (e.g. a text field).
     */
    public static String show(Window owner, Kind kind, Node icon, String title, String message, Node extra,
                              List<Choice> choices, String defaultId, String cancelId,
                              java.util.function.Predicate<String> accept, Node initialFocusNode) {
        Stage stage = new Stage(StageStyle.TRANSPARENT);
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        stage.setTitle(title);
        String[] result = {cancelId};

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("np-dialog-title");
        titleLabel.setWrapText(true);
        titleLabel.setTextAlignment(TextAlignment.CENTER);
        titleLabel.setAlignment(Pos.CENTER); // centred even when it fits on one line
        titleLabel.setMaxWidth(CARD_WIDTH - 56);

        VBox card = new VBox(12);
        card.getStyleClass().add("np-dialog-card");
        card.setAlignment(Pos.TOP_CENTER);
        card.setPadding(new Insets(28, 28, 22, 28));
        // Wide content (e.g. a list) asks for a wider card by putting WIDTH_PROPERTY on the extra node.
        double cardWidth = extra != null && extra.getProperties().get(WIDTH_PROPERTY) instanceof Number n
                ? Math.max(CARD_WIDTH, n.doubleValue()) : CARD_WIDTH;
        card.setPrefWidth(cardWidth);
        card.setMaxWidth(cardWidth);
        card.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.rgb(0, 0, 0, 0.22), 26, 0, 0, 6));
        card.getChildren().addAll(icon != null ? icon : kindIcon(kind), titleLabel);

        if (message != null && !message.isBlank()) {
            Label messageLabel = new Label(capitalize(message));
            messageLabel.getStyleClass().add("np-dialog-message");
            messageLabel.setWrapText(true);
            messageLabel.setTextAlignment(TextAlignment.CENTER);
            messageLabel.setAlignment(Pos.CENTER);
            messageLabel.setMaxWidth(CARD_WIDTH - 56);
            card.getChildren().add(messageLabel);
        }

        if (extra != null) {
            card.getChildren().add(extra);
        }

        // Buttons: a destructive choice sits on the left, apart from the others (macOS/Office style).
        HBox buttons = new HBox(8);
        buttons.setPadding(new Insets(10, 0, 0, 0));
        List<Button> others = new ArrayList<>();
        Button danger = null;
        Button focus = null;
        for (Choice choice : choices) {
            Button button = new Button(choice.label());
            button.getStyleClass().addAll("np-btn", switch (choice.style()) {
                case PRIMARY -> "np-btn-primary";
                case SECONDARY -> "np-btn-secondary";
                case DANGER -> "np-btn-danger";
            });
            button.setOnAction(e -> {
                if (accept != null && !choice.id().equals(cancelId) && !accept.test(choice.id())) {
                    return;
                }
                result[0] = choice.id();
                stage.close();
            });
            if (choice.id().equals(defaultId)) {
                button.setDefaultButton(true);
                focus = button;
            }
            if (choice.id().equals(cancelId)) {
                button.setCancelButton(true);
            }
            if (choice.style() == ButtonStyle.DANGER && choices.size() > 2) {
                danger = button;
            } else {
                others.add(button);
            }
        }
        if (danger != null) {
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            buttons.getChildren().addAll(danger, spacer);
            buttons.getChildren().addAll(others);
            buttons.setAlignment(Pos.CENTER_LEFT);
        } else {
            buttons.getChildren().addAll(others);
            buttons.setAlignment(Pos.CENTER);
            if (others.size() == 1) {
                others.get(0).setMinWidth(140); // a lone OK reads better a little wider
            }
        }
        card.getChildren().add(buttons);

        StackPane root = new StackPane(card);
        root.setPadding(new Insets(30)); // room for the shadow
        root.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(STYLESHEET);
        stage.setScene(scene);

        Node initialFocus = initialFocusNode != null ? initialFocusNode : focus;
        stage.setOnShown(e -> {
            if (owner != null) { // centre on the app window, slightly above the middle
                stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
                stage.setY(owner.getY() + (owner.getHeight() - stage.getHeight()) / 2 - 40);
            }
            if (initialFocus != null) {
                initialFocus.requestFocus();
            }
            FadeTransition fade = new FadeTransition(Duration.millis(140), card);
            fade.setFromValue(0);
            fade.setToValue(1);
            ScaleTransition scale = new ScaleTransition(Duration.millis(140), card);
            scale.setFromX(0.96);
            scale.setFromY(0.96);
            scale.setToX(1);
            scale.setToY(1);
            new ParallelTransition(fade, scale).play();
        });
        stage.showAndWait();
        return result[0];
    }

    /** The round icon on top: a soft tinted circle with a glyph in the kind's colour. */
    static Node kindIcon(Kind kind) {
        Color color = color(kind);
        Circle background = new Circle(26, color.deriveColor(0, 1, 1, 0.13));
        SVGPath glyph = new SVGPath();
        glyph.setContent(switch (kind) {
            case INFO -> "M12 11 L12 17.5 M12 6.9 L12 7.1";
            case SUCCESS -> "M6.5 12.5 L10.3 16.2 L17.5 8.3";
            case WARNING -> "M12 6.5 L12 13.2 M12 17 L12 17.2";
            case ERROR -> "M7.8 7.8 L16.2 16.2 M16.2 7.8 L7.8 16.2";
        });
        glyph.setFill(Color.TRANSPARENT);
        glyph.setStroke(color);
        glyph.setStrokeWidth(2.6);
        glyph.setStrokeLineCap(StrokeLineCap.ROUND);
        glyph.setStrokeLineJoin(StrokeLineJoin.ROUND);
        glyph.setScaleX(1.35);
        glyph.setScaleY(1.35);
        return new StackPane(background, glyph);
    }

    static Color color(Kind kind) {
        return switch (kind) {
            case INFO -> Color.web("#2f6fd6");
            case SUCCESS -> Color.web("#2e7d32");
            case WARNING -> Color.web("#e09400");
            case ERROR -> Color.web("#d32f2f");
        };
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
