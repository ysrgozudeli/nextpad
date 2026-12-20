package com.maislog.nextpad.ui.secure;

import com.maislog.nextpad.core.security.PasswordTools;
import com.maislog.nextpad.core.security.RecoveryKey;
import com.maislog.nextpad.ui.dialog.AppDialog;
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.List;
import java.util.function.Predicate;

/** The password dialogs of secure notes: choosing a password, and asking for one. */
public final class PasswordPrompts {

    private static final double FIELD_WIDTH = 300;

    private PasswordPrompts() {
    }

    /**
     * "Protect with a password": a password with a strength meter, typed twice (or shown once), a way to
     * get a strong one suggested, and an honest note that a forgotten password can't be recovered.
     *
     * @param warning an extra line about what happens to the file, or null
     * @return the chosen password, or null if cancelled
     */
    public static String choosePassword(Window owner, String title, String message, String warning) {
        return choosePassword(owner, title, message, warning, null);
    }

    /**
     * As {@link #choosePassword(Window, String, String, String)}; {@code forgetNote} replaces the line about a
     * forgotten password (e.g. when a recovery key is set up), null for the default.
     */
    public static String choosePassword(Window owner, String title, String message, String warning, String forgetNote) {
        PasswordField hidden = field(new PasswordField(), "Password");
        TextField shown = field(new TextField(), "Password");
        shown.textProperty().bindBidirectional(hidden.textProperty());
        PasswordField confirm = field(new PasswordField(), "Type it again");

        CheckBox show = new CheckBox("Show password");
        show.getStyleClass().add("np-dialog-message");
        StackPane passwordBox = new StackPane(hidden, shown);
        shown.visibleProperty().bind(show.selectedProperty());
        hidden.visibleProperty().bind(show.selectedProperty().not());
        confirm.visibleProperty().bind(show.selectedProperty().not()); // seeing it is confirmation enough
        confirm.managedProperty().bind(confirm.visibleProperty());
        show.selectedProperty().addListener((obs, was, now) -> (now ? shown : hidden).requestFocus());

        Hyperlink suggest = new Hyperlink("Suggest a strong password");
        suggest.setOnAction(e -> {
            hidden.setText(PasswordTools.generatePassword(20));
            show.setSelected(true);
            shown.selectAll();
        });
        HBox options = new HBox(show, grow(), suggest);
        options.setAlignment(Pos.CENTER_LEFT);
        options.setMaxWidth(FIELD_WIDTH);

        // Strength meter: four segments that fill and change colour as the password gets better.
        Region[] segments = new Region[4];
        HBox meter = new HBox(4);
        for (int i = 0; i < segments.length; i++) {
            segments[i] = new Region();
            segments[i].setPrefHeight(4);
            HBox.setHgrow(segments[i], Priority.ALWAYS);
            meter.getChildren().add(segments[i]);
        }
        Label strengthLabel = new Label();
        strengthLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        strengthLabel.setMinWidth(64);
        strengthLabel.setAlignment(Pos.CENTER_RIGHT);
        HBox strengthRow = new HBox(8, meter, strengthLabel);
        HBox.setHgrow(meter, Priority.ALWAYS);
        strengthRow.setAlignment(Pos.CENTER);
        strengthRow.setMaxWidth(FIELD_WIDTH);
        hidden.textProperty().addListener((obs, old, now) -> {
            PasswordTools.Strength strength = PasswordTools.strength(now);
            String color = switch (strength.score()) {
                case 0, 1 -> "#d32f2f";
                case 2 -> "#e09400";
                case 3 -> "#5f9e2f";
                default -> "#2e7d32";
            };
            for (int i = 0; i < segments.length; i++) {
                boolean filled = !now.isEmpty() && i < Math.max(1, strength.score());
                segments[i].setStyle("-fx-background-radius: 2; -fx-background-color: " + (filled ? color : "#e5e7eb") + ";");
            }
            strengthLabel.setText(strength.label());
        });
        for (Region segment : segments) {
            segment.setStyle("-fx-background-radius: 2; -fx-background-color: #e5e7eb;");
        }

        Label error = new Label();
        error.setStyle("-fx-text-fill: #c62828; -fx-font-size: 12px;");
        error.setManaged(false);
        error.setVisible(false);

        Label noRecovery = new Label((warning != null ? warning + "\n\n" : "")
                + (forgetNote != null ? forgetNote
                : "If you forget this password, the note can't be opened again, by you or anyone else. "
                + "Keep it somewhere safe, such as your password manager. A recovery key (Settings) is a way back."));
        noRecovery.setWrapText(true);
        noRecovery.setMaxWidth(FIELD_WIDTH + 40);
        noRecovery.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");

        VBox content = new VBox(8, passwordBox, confirm, strengthRow, options, error, noRecovery);
        content.setAlignment(Pos.CENTER);
        content.setMaxWidth(FIELD_WIDTH + 40);

        Predicate<String> accept = id -> {
            String text = hidden.getText();
            String problem = null;
            if (text.length() < PasswordTools.MIN_LENGTH) {
                problem = "Use at least " + PasswordTools.MIN_LENGTH + " characters.";
            } else if (!show.isSelected() && !text.equals(confirm.getText())) {
                problem = "The two passwords don't match.";
                confirm.requestFocus();
                confirm.selectAll();
            }
            error.setText(problem == null ? "" : problem);
            error.setVisible(problem != null);
            error.setManaged(problem != null);
            if (problem != null) {
                error.getScene().getWindow().sizeToScene();
            }
            return problem == null;
        };
        String choice = AppDialog.show(owner, AppDialog.Kind.INFO, LockView.lockBadge(26), title, message, content,
                List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("protect", "Protect", AppDialog.ButtonStyle.PRIMARY)),
                "protect", "cancel", accept, hidden);
        return "protect".equals(choice) ? hidden.getText() : null;
    }

    /**
     * Asks for a note's password, checking it before the dialog closes.
     *
     * @param check whether the typed password is right (it may take a moment)
     * @return the password, or null if cancelled
     */
    public static String askPassword(Window owner, String title, String message, String actionLabel,
                                     Predicate<String> check) {
        PasswordField password = field(new PasswordField(), "Password");
        Label error = new Label();
        error.setStyle("-fx-text-fill: #c62828; -fx-font-size: 12px;");
        VBox content = new VBox(8, password, error);
        content.setAlignment(Pos.CENTER);
        Predicate<String> accept = id -> {
            if (check.test(password.getText())) {
                return true;
            }
            error.setText("Wrong password.");
            password.clear();
            password.requestFocus();
            return false;
        };
        String choice = AppDialog.show(owner, AppDialog.Kind.INFO, LockView.lockBadge(26), title, message, content,
                List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("ok", actionLabel, AppDialog.ButtonStyle.PRIMARY)),
                "ok", "cancel", accept, password);
        return "ok".equals(choice) ? password.getText() : null;
    }

    /**
     * Asks for a recovery key (shown as typed, in a fixed-width font), checking it before the dialog closes.
     *
     * @param check whether the key opens what it should (it may take a moment)
     * @return the key as typed, or null if cancelled
     */
    public static String askRecoveryKey(Window owner, String title, String message, String actionLabel,
                                        Predicate<String> check) {
        TextField key = field(new TextField(), "XXXXX-XXXXX-XXXXX-XXXXX-XXXXX");
        key.setStyle("-fx-font-family: 'Consolas', 'Menlo', monospace; -fx-font-size: 14px;");
        Label error = new Label();
        error.setStyle("-fx-text-fill: #c62828; -fx-font-size: 12px;");
        error.setWrapText(true);
        error.setMaxWidth(FIELD_WIDTH);
        VBox content = new VBox(8, key, error);
        content.setAlignment(Pos.CENTER);
        Predicate<String> accept = id -> {
            if (!RecoveryKey.looksValid(key.getText())) {
                error.setText("A recovery key has 25 letters and digits, like 7KQ2M-X9D4F-…");
            } else if (check.test(key.getText())) {
                return true;
            } else {
                error.setText("This recovery key doesn't open it.");
            }
            key.requestFocus();
            key.selectAll();
            return false;
        };
        String choice = AppDialog.show(owner, AppDialog.Kind.INFO, LockView.lockBadge(26), title, message, content,
                List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("ok", actionLabel, AppDialog.ButtonStyle.PRIMARY)),
                "ok", "cancel", accept, key);
        return "ok".equals(choice) ? key.getText() : null;
    }

    /**
     * Shows a new recovery key once, with Copy and Save buttons; Done needs "I've stored it". Returns whether the user
     * confirmed storing it.
     *
     * @param copy puts the key on the clipboard (and clears it later)
     * @param save writes the key to a file the user picks; returns whether it was saved
     */
    public static boolean showNewRecoveryKey(Window owner, String key, Runnable copy, java.util.function.BooleanSupplier save) {
        Label keyLabel = new Label(key);
        keyLabel.setMinWidth(Region.USE_PREF_SIZE); // never "7KQ2M-...": every character has to be readable
        keyLabel.setStyle("-fx-font-family: 'Consolas', 'Menlo', monospace; -fx-font-size: 17px; -fx-font-weight: bold;"
                + " -fx-padding: 10 14 10 14; -fx-background-color: #fff8e6; -fx-border-color: #e3c675; -fx-border-radius: 6;"
                + " -fx-background-radius: 6; -fx-text-fill: #3d2e05;");
        javafx.scene.control.Button copyButton = new javafx.scene.control.Button("Copy");
        javafx.scene.control.Button saveButton = new javafx.scene.control.Button("Save to File...");
        copyButton.getStyleClass().addAll("np-btn", "np-btn-secondary");
        saveButton.getStyleClass().addAll("np-btn", "np-btn-secondary");
        copyButton.setOnAction(e -> copy.run());
        CheckBox stored = new CheckBox("I've stored my recovery key somewhere safe");
        stored.getStyleClass().add("np-dialog-message");
        saveButton.setOnAction(e -> {
            if (save.getAsBoolean()) {
                stored.setSelected(true);
            }
        });
        HBox buttons = new HBox(8, copyButton, saveButton);
        buttons.setAlignment(Pos.CENTER);
        Label note = new Label("It opens every secure note on any computer and resets a forgotten password. NextPad "
                + "doesn't keep it and can't show it again. Print it, or keep it in a password manager; not in a file "
                + "next to your notes.");
        note.setWrapText(true);
        note.setMaxWidth(FIELD_WIDTH + 80);
        note.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");
        Label error = new Label("Store it first, then tick the box.");
        error.setStyle("-fx-text-fill: #c62828; -fx-font-size: 12px;");
        error.setVisible(false);
        error.setManaged(false);
        VBox content = new VBox(10, keyLabel, buttons, note, stored, error);
        content.setAlignment(Pos.CENTER);
        Predicate<String> accept = id -> {
            if (stored.isSelected()) {
                return true;
            }
            error.setVisible(true);
            error.setManaged(true);
            error.getScene().getWindow().sizeToScene();
            return false;
        };
        String choice = AppDialog.show(owner, AppDialog.Kind.INFO, LockView.lockBadge(26), "Your recovery key",
                "Write it down or store it now. You'll need it only if you forget your NextPad password.", content,
                List.of(new AppDialog.Choice("done", "Done", AppDialog.ButtonStyle.PRIMARY)),
                "done", "esc", accept, copyButton);
        return "done".equals(choice);
    }

    private static <T extends TextField> T field(T field, String prompt) {
        field.setPromptText(prompt);
        field.setMaxWidth(FIELD_WIDTH);
        field.setPrefWidth(FIELD_WIDTH);
        field.getStyleClass().add("np-lock-field");
        return field;
    }

    private static Region grow() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }
}
