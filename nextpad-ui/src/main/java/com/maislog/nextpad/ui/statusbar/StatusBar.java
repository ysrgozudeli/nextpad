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

        getChildren().addAll(
                positionLabel,
                createSeparator(),
                encodingLabel,
                createSeparator(),
                lineEndingLabel,
                createSeparator(),
                languageLabel,
                spacer,
                fileSizeLabel
        );
    }

    private Label createSeparator() {
        Label separator = new Label("|");
        separator.setStyle("-fx-text-fill: #c0c0c0;");
        return separator;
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
