package com.maislog.nextpad.ui.secure;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.util.Duration;

import java.util.function.Consumer;

/**
 * What a locked secure note shows instead of its text: a calm card with the note's name and a password
 * field, right in the tab (no popup). Enter unlocks. Wrong passwords shake the card; after a few, the
 * field waits a little longer each time.
 */
public class LockView extends StackPane {

    /** The gold used for everything "secure" (lock on the tab, badge, this screen). */
    public static final Color GOLD = Color.web("#b7861b");

    private final VBox card;
    private final PasswordField password = new PasswordField();
    private final Button unlock = new Button("Unlock");
    private final Label message = new Label();
    private Consumer<String> onUnlock = p -> { };
    private final javafx.scene.control.Hyperlink recovery = new javafx.scene.control.Hyperlink("Forgot your password? Use your recovery key");
    private Runnable onRecovery = () -> { };
    private Timeline countdown;

    public LockView(String title, String subtitle) {
        getStyleClass().add("np-lock-view");
        getStylesheets().add(LockView.class.getResource("/dialog.css").toExternalForm());
        setStyle("-fx-background-color: #f5f5f5;");

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("np-dialog-title");
        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.getStyleClass().add("np-dialog-message");

        password.setPromptText("Password");
        password.setPrefWidth(230);
        password.getStyleClass().add("np-lock-field");
        password.setOnAction(e -> submit());
        password.addEventHandler(KeyEvent.KEY_RELEASED, e -> showCapsLockHint());
        unlock.getStyleClass().addAll("np-btn", "np-btn-primary");
        unlock.setOnAction(e -> submit());
        HBox row = new HBox(8, password, unlock);
        row.setAlignment(Pos.CENTER);

        message.getStyleClass().add("np-lock-message");
        message.setMinHeight(18);

        recovery.getStyleClass().add("np-dialog-message");
        recovery.setFocusTraversable(false);
        recovery.setOnAction(e -> onRecovery.run());

        card = new VBox(10, lockBadge(30), titleLabel, subtitleLabel, spacer(6), row, message, recovery);
        card.setAlignment(Pos.CENTER);
        card.setMaxWidth(420);
        card.setPadding(new Insets(20));
        getChildren().add(card);

        sceneProperty().addListener((obs, old, scene) -> {
            if (scene != null) {
                focusPassword();
            }
        });
    }

    /** Called when the user wants to open the note with a recovery key instead of the password. */
    public void setOnRecovery(Runnable onRecovery) {
        this.onRecovery = onRecovery == null ? () -> { } : onRecovery;
    }

    /** Called with the typed password when the user presses Enter or Unlock. */
    public void setOnUnlock(Consumer<String> onUnlock) {
        this.onUnlock = onUnlock == null ? p -> { } : onUnlock;
    }

    public void focusPassword() {
        Platform.runLater(password::requestFocus);
    }

    /** While the password is being checked (it takes about half a second on purpose). */
    public void showBusy() {
        setInputDisabled(true);
        setMessage("Unlocking…", false);
    }

    /** The password was wrong: shake, clear, and after a few tries make the next one wait a little. */
    public void showWrongPassword(int failures) {
        password.clear();
        shake();
        String hint = failures >= 2 ? "Wrong password. This note may use an older password." : "Wrong password.";
        if (failures >= 3) {
            int seconds = Math.min(30, 1 << Math.min(5, failures - 3)); // 1, 2, 4, 8, 16, 30 s
            waitBeforeNextTry(seconds, hint);
        } else {
            setInputDisabled(false);
            setMessage(hint, true);
            focusPassword();
        }
    }

    /** Something other than the password went wrong (e.g. the file is damaged). */
    public void showError(String text) {
        setInputDisabled(false);
        setMessage(text, true);
    }

    private void submit() {
        if (password.isDisabled() || password.getText().isEmpty()) {
            return;
        }
        String typed = password.getText();
        showBusy();
        onUnlock.accept(typed);
    }

    private void waitBeforeNextTry(int seconds, String hint) {
        setInputDisabled(true);
        int[] left = {seconds};
        setMessage(hint + " Try again in " + left[0] + " s.", true);
        if (countdown != null) {
            countdown.stop();
        }
        countdown = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            left[0]--;
            if (left[0] > 0) {
                setMessage(hint + " Try again in " + left[0] + " s.", true);
            } else {
                setInputDisabled(false);
                setMessage(hint, true);
                focusPassword();
            }
        }));
        countdown.setCycleCount(seconds);
        countdown.play();
    }

    private void showCapsLockHint() {
        boolean capsOn = Platform.isKeyLocked(KeyCode.CAPS).orElse(false);
        if (capsOn) {
            setMessage("Caps Lock is on.", false);
        } else if ("Caps Lock is on.".equals(message.getText())) {
            setMessage("", false);
        }
    }

    private void setInputDisabled(boolean disabled) {
        password.setDisable(disabled);
        unlock.setDisable(disabled);
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setStyle(error ? "-fx-text-fill: #c62828;" : "-fx-text-fill: #6b7280;");
    }

    private void shake() {
        TranslateTransition shake = new TranslateTransition(Duration.millis(55), card);
        shake.setFromX(0);
        shake.setByX(9);
        shake.setCycleCount(6);
        shake.setAutoReverse(true);
        shake.setInterpolator(Interpolator.EASE_BOTH);
        shake.setOnFinished(e -> card.setTranslateX(0));
        shake.play();
    }

    private static Node spacer(double height) {
        StackPane spacer = new StackPane();
        spacer.setMinHeight(height);
        return spacer;
    }

    // ------------------------------------------------------------------ icons

    /** A padlock outline in the given colour, about 14 px at scale 1. */
    public static SVGPath lockGlyph(Color color, double strokeWidth) {
        SVGPath glyph = new SVGPath();
        glyph.setContent("M3.5 6.5 H10.5 V12.5 H3.5 Z M5 6.5 V4.5 A2 2 0 0 1 9 4.5 V6.5");
        glyph.setFill(Color.TRANSPARENT);
        glyph.setStroke(color);
        glyph.setStrokeWidth(strokeWidth);
        glyph.setStrokeLineCap(StrokeLineCap.ROUND);
        glyph.setStrokeLineJoin(StrokeLineJoin.ROUND);
        return glyph;
    }

    /** The round tinted badge with a padlock, as on top of dialogs. */
    public static Node lockBadge(double radius) {
        Circle background = new Circle(radius, GOLD.deriveColor(0, 1, 1, 0.14));
        SVGPath glyph = lockGlyph(GOLD, 1.5);
        double scale = radius / 13.0 * 1.25;
        glyph.setScaleX(scale);
        glyph.setScaleY(scale);
        return new StackPane(background, glyph);
    }

    /** The small gold padlock shown on a secure note's tab. */
    public static Node tabIcon() {
        SVGPath glyph = lockGlyph(GOLD, 1.6);
        glyph.setScaleX(0.9);
        glyph.setScaleY(0.9);
        return glyph;
    }
}
