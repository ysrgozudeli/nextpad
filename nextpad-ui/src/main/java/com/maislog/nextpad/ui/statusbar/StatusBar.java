package com.maislog.nextpad.ui.statusbar;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * Status bar component showing file info and cursor position.
 */
public class StatusBar extends HBox {
    private final Label positionLabel;
    private final Label encodingLabel;
    private final Label lineEndingLabel;
    private final Label languageLabel;
    private final Label fileSizeLabel;
    private final Label tasksLabel = new Label();
    /** "Encrypted · locks after 10 min idle" for secure notes; click to lock now. */
    private final Label secureLabel = new Label();
    private Runnable onSecureClick = () -> { };

    public StatusBar() {
        super(10);
        setPadding(new Insets(5, 10, 5, 10));
        setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #d0d0d0; -fx-border-width: 1 0 0 0;");

        positionLabel = new Label("Ln 1, Col 1");
        encodingLabel = new Label("UTF-8");
        lineEndingLabel = new Label("LF");
        languageLabel = new Label("Plain Text");
        fileSizeLabel = new Label("0 bytes");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        secureLabel.setGraphic(com.maislog.nextpad.ui.secure.LockView.lockGlyph(
                com.maislog.nextpad.ui.secure.LockView.GOLD, 1.4));
        secureLabel.setGraphicTextGap(6);
        secureLabel.setStyle("-fx-text-fill: #8a6414; -fx-cursor: hand; -fx-padding: 0 14 0 0;");
        secureLabel.setOnMouseClicked(e -> onSecureClick.run());
        hideSecure();

        getChildren().addAll(
                positionLabel,
                createSeparator(),
                encodingLabel,
                createSeparator(),
                lineEndingLabel,
                createSeparator(),
                languageLabel,
                spacer,
                secureLabel,
                tasksLabel,
                fileSizeLabel
        );
    }

    /** Shows the secure-note badge (gold padlock and text); clicking it runs the action (e.g. lock now). */
    public void showSecure(String text, String tooltip, Runnable onClick) {
        onSecureClick = onClick == null ? () -> { } : onClick;
        if (secureLabel.isVisible() && text.equals(secureLabel.getText())) {
            return; // refreshed every second while counting down; nothing changed
        }
        secureLabel.setText(text);
        secureLabel.setTooltip(new javafx.scene.control.Tooltip(tooltip));
        onSecureClick = onClick == null ? () -> { } : onClick;
        secureLabel.setVisible(true);
        secureLabel.setManaged(true);
    }

    public void hideSecure() {
        secureLabel.setVisible(false);
        secureLabel.setManaged(false);
    }

    private Label createSeparator() {
        Label separator = new Label("|");
        separator.setStyle("-fx-text-fill: #c0c0c0;");
        return separator;
    }

    /**
     * Drawing tabs have no cursor, encoding or line endings: show one summary line instead.
     */
    public void showDrawingStatus(String summary) {
        positionLabel.setText(summary);
        setTextFieldsVisible(false);
    }

    /**
     * Back to the text-file fields (position, encoding, line ending, language, size).
     */
    public void showTextStatus() {
        setTextFieldsVisible(true);
    }

    private void setTextFieldsVisible(boolean visible) {
        for (var node : getChildren()) {
            if (node != positionLabel && node != secureLabel && !(node instanceof Region && !(node instanceof Label))) {
                node.setVisible(visible);
                node.setManaged(visible);
            }
        }
    }

    public void updatePosition(int line, int column) {
        positionLabel.setText("Ln " + line + ", Col " + column);
    }

    public void updateEncoding(String encoding) {
        encodingLabel.setText(encoding);
    }

    public void updateLineEnding(String lineEnding) {
        lineEndingLabel.setText(lineEnding);
    }

    public void updateLanguage(String language) {
        languageLabel.setText(language);
    }

    /** "Tasks: 2/5 done", hidden when the file has no Markdown tasks. */
    public void updateTasks(int done, int total) {
        tasksLabel.setText(total == 0 ? "" : "Tasks: " + done + "/" + total + " done     ");
        tasksLabel.setStyle(total > 0 && done == total ? "-fx-text-fill: #2e7d32;" : "");
    }

    public void updateFileSize(long size) {
        String formatted = formatFileSize(size);
        fileSizeLabel.setText(formatted);
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " bytes";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        }
    }
}
