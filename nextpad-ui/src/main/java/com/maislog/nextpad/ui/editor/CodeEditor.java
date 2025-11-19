package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.document.Document;
import javafx.geometry.Insets;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;

import java.util.function.IntFunction;

/**
 * Code editor component using RichTextFX.
 */
public class CodeEditor extends CodeArea {
    private Document document;
    private boolean ignoreTextChanges = false;
    private double fontSize = 14.0; // Default font size
    private static final double MIN_FONT_SIZE = 8.0;
    private static final double MAX_FONT_SIZE = 72.0;

    public CodeEditor() {
        super();
        initialize();
    }

    private void initialize() {
        // Show line numbers with custom styling
        updateLineNumbers();

        // Set default editor styling
        updateFontSize();

        // Add a colored background to the gutter area
        addGutterBackground();

        // Wrap text (can be toggled later via preferences)
        setWrapText(false);

        // Listen to text changes
        textProperty().addListener((obs, oldText, newText) -> {
            if (!ignoreTextChanges && document != null) {
                document.setContent(newText);
            }
        });

        // Handle Tab key for indentation
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.TAB) {
                if (event.isShiftDown()) {
                    // Shift+Tab: Decrease indent (TODO: implement)
                } else {
                    // Tab: Insert spaces
                    insertText(getCaretPosition(), "    ");
                }
                event.consume();
            }
        });

        // Handle Ctrl+Scroll for zooming
        addEventFilter(ScrollEvent.SCROLL, event -> {
            if (event.isControlDown()) {
                double deltaY = event.getDeltaY();
                if (deltaY > 0) {
                    // Scroll up - zoom in
                    zoomIn();
                } else if (deltaY < 0) {
                    // Scroll down - zoom out
                    zoomOut();
                }
                event.consume();
            }
        });
    }

    /**
     * Adds a colored background to the gutter area.
     */
    private void addGutterBackground() {
        // Create a background region for the gutter
        Region gutterBg = new Region();
        gutterBg.setBackground(new Background(new BackgroundFill(
            Color.web("#ebe8e0"), CornerRadii.EMPTY, Insets.EMPTY
        )));
        gutterBg.setPrefWidth(65);
        gutterBg.setMaxWidth(65);
        gutterBg.setMinWidth(65);
        gutterBg.setMouseTransparent(true);

        // Add it programmatically after the scene is shown
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                // Wait for layout to complete
                newScene.getRoot().layoutBoundsProperty().addListener((o, old, nw) -> {
                    if (getParent() instanceof StackPane) {
                        StackPane parent = (StackPane) getParent();
                        if (!parent.getChildren().contains(gutterBg)) {
                            parent.getChildren().add(0, gutterBg);
                            gutterBg.toBack();
                        }
                    }
                });
            }
        });
    }

    /**
     * Updates line numbers to match font size.
     */
    private void updateLineNumbers() {
        IntFunction<javafx.scene.Node> lineNumberFactory = line -> {
            Text text = new Text(String.valueOf(line + 1));
            text.setFont(Font.font("Consolas", fontSize));
            text.setFill(Color.web("#555555"));

            javafx.scene.layout.HBox hbox = new javafx.scene.layout.HBox(text);
            hbox.setPadding(new Insets(0, 10, 0, 5));
            hbox.setStyle("-fx-background-color: #d0d0d0;");
            hbox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
            hbox.setMinWidth(50);

            return hbox;
        };

        setParagraphGraphicFactory(lineNumberFactory);
    }

    /**
     * Updates the editor font size.
     */
    private void updateFontSize() {
        setStyle(
            "-fx-font-family: 'Consolas', 'Courier New', 'Monaco', monospace; " +
            "-fx-font-size: " + fontSize + "px; " +
            "-fx-background-color: #f5f5f5; " +
            "-fx-text-fill: #000000;"
        );

        // Update line numbers to match the new font size
        updateLineNumbers();
    }

    /**
     * Increases the font size.
     */
    public void zoomIn() {
        if (fontSize < MAX_FONT_SIZE) {
            fontSize += 1.0;
            updateFontSize();
        }
    }

    /**
     * Decreases the font size.
     */
    public void zoomOut() {
        if (fontSize > MIN_FONT_SIZE) {
            fontSize -= 1.0;
            updateFontSize();
        }
    }

    /**
     * Resets the font size to default.
     */
    public void resetZoom() {
        fontSize = 14.0;
        updateFontSize();
    }

    /**
     * Gets the current font size.
     */
    public double getFontSize() {
        return fontSize;
    }

    /**
     * Binds this editor to a document.
     */
    public void bindDocument(Document document) {
        this.document = document;
        loadDocumentContent();
    }

    /**
     * Loads content from the bound document.
     */
    private void loadDocumentContent() {
        if (document != null) {
            ignoreTextChanges = true;
            replaceText(document.getContent());
            ignoreTextChanges = false;
            document.setModified(false);
        }
    }

    /**
     * Gets the bound document model.
     */
    public Document getDocumentModel() {
        return document;
    }

    /**
     * Gets the current cursor position (1-indexed).
     */
    public CursorPosition getCursorPosition() {
        int caretPos = getCaretPosition();
        String textUpToCaret = getText().substring(0, Math.min(caretPos, getText().length()));

        // Count lines (1-indexed)
        int line = 1;
        for (char c : textUpToCaret.toCharArray()) {
            if (c == '\n') {
                line++;
            }
        }

        // Calculate column (1-indexed)
        int lastNewLine = textUpToCaret.lastIndexOf('\n');
        int column = lastNewLine == -1 ? caretPos + 1 : caretPos - lastNewLine;

        return new CursorPosition(line, column);
    }

    public record CursorPosition(int line, int column) {
    }
}
