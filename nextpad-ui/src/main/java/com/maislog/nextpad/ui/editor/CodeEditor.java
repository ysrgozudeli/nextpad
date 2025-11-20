package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.document.Document;
import javafx.geometry.Insets;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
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
import org.fxmisc.richtext.model.PlainTextChange;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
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

    // Column selection mode
    private boolean columnSelectionMode = false;
    private int columnStartLine = -1;
    private int columnStartCol = -1;
    private int columnEndLine = -1;
    private int columnEndCol = -1;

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

        // Handle Alt+Shift+Click for column selection
        addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.isAltDown() && event.isShiftDown() && event.getButton() == MouseButton.PRIMARY) {
                startColumnSelection(event);
                event.consume();
            }
        });

        addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (columnSelectionMode) {
                updateColumnSelection(event);
                event.consume();
            }
        });

        setOnMouseReleased(event -> {
            if (columnSelectionMode) {
                finishColumnSelection();
                event.consume();
            }
        });

        // Handle typing in column selection mode
        addEventFilter(KeyEvent.KEY_TYPED, event -> {
            if (columnSelectionMode && !event.getCharacter().isEmpty() && !event.isControlDown()) {
                insertTextInColumnSelection(event.getCharacter());
                event.consume();
            }
        });

        // Handle backspace/delete in column selection mode
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (columnSelectionMode) {
                if (event.getCode() == KeyCode.BACK_SPACE) {
                    deleteInColumnSelection(true);
                    event.consume();
                } else if (event.getCode() == KeyCode.DELETE) {
                    deleteInColumnSelection(false);
                    event.consume();
                } else if (event.getCode() == KeyCode.ESCAPE) {
                    exitColumnSelectionMode();
                    event.consume();
                }
            }
        });

        // Cancel column selection when clicking elsewhere (not while dragging with Alt+Shift)
        addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (columnSelectionMode && !(event.isAltDown() && event.isShiftDown())) {
                // User clicked without Alt+Shift, cancel the selection
                exitColumnSelectionMode();
            }
        });

        // Load custom CSS for column selection highlighting
        try {
            String css = getClass().getResource("/editor-style.css").toExternalForm();
            getStylesheets().add(css);
        } catch (Exception e) {
            System.err.println("Failed to load editor-style.css: " + e.getMessage());
        }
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

    // Column selection methods

    private void startColumnSelection(MouseEvent event) {
        columnSelectionMode = true;

        // Clear any existing default selection
        selectRange(0, 0);

        int pos = getCaretPositionAt(event.getX(), event.getY());
        CursorPosition cursorPos = positionToLineColumn(pos);
        columnStartLine = cursorPos.line();
        columnStartCol = cursorPos.column();
        columnEndLine = columnStartLine;
        columnEndCol = columnStartCol;

        // Position caret at the start position
        moveTo(pos);

        System.out.println("Column selection started at line " + columnStartLine + ", col " + columnStartCol);
    }

    private void updateColumnSelection(MouseEvent event) {
        // Clear any default selection that might have been created
        selectRange(0, 0);

        int pos = getCaretPositionAt(event.getX(), event.getY());
        CursorPosition cursorPos = positionToLineColumn(pos);
        columnEndLine = cursorPos.line();
        columnEndCol = cursorPos.column();
        highlightColumnSelection();
    }

    private void finishColumnSelection() {
        System.out.println("Column selection finished: lines " + columnStartLine + "-" + columnEndLine +
                         ", cols " + columnStartCol + "-" + columnEndCol);
        highlightColumnSelection();
    }

    private void highlightColumnSelection() {
        // Visual feedback - apply styling to the column range
        int minLine = Math.min(columnStartLine, columnEndLine);
        int maxLine = Math.max(columnStartLine, columnEndLine);
        int minCol = Math.min(columnStartCol, columnEndCol);
        int maxCol = Math.max(columnStartCol, columnEndCol);

        System.out.println("Highlighting: lines " + minLine + "-" + maxLine + ", cols " + minCol + "-" + maxCol);

        // Build style spans for the entire text
        StyleSpansBuilder<Collection<String>> spansBuilder = new StyleSpansBuilder<>();
        String text = getText();
        int pos = 0;

        // Track which positions should be highlighted
        List<int[]> highlightRanges = new ArrayList<>();
        for (int line = minLine; line <= maxLine; line++) {
            int lineStart = lineColumnToPosition(line, 1);
            String lineText = getLineText(line);
            int startCol = Math.min(minCol - 1, lineText.length());
            int endCol = Math.min(maxCol, lineText.length());

            System.out.println("  Line " + line + ": lineStart=" + lineStart + ", lineText='" + lineText + "', startCol=" + startCol + ", endCol=" + endCol);

            if (startCol < lineText.length() && startCol < endCol) {
                int rangeStart = lineStart + startCol;
                int rangeEnd = lineStart + endCol;
                System.out.println("    Adding range: [" + rangeStart + ", " + rangeEnd + "]");
                highlightRanges.add(new int[]{rangeStart, rangeEnd});
            }
        }

        // Sort ranges by start position
        highlightRanges.sort((a, b) -> Integer.compare(a[0], b[0]));

        // Use direct setStyle for each range instead of StyleSpans
        // Clear any existing styles first
        clearStyle(0, getLength());

        // Apply highlighting to each range CHARACTER BY CHARACTER to avoid overlap issues
        for (int[] range : highlightRanges) {
            int start = range[0];
            int end = range[1];
            System.out.println("    Applying style from " + start + " to " + end);
            // Apply style to each character individually
            for (int i = start; i < end; i++) {
                setStyle(i, i + 1, Collections.singleton("-fx-fill: #000000; -fx-font-weight: bold; -rtfx-background-color: rgba(173, 216, 230, 0.5);"));
            }
        }
    }

    private void insertTextInColumnSelection(String text) {
        int minLine = Math.min(columnStartLine, columnEndLine);
        int maxLine = Math.max(columnStartLine, columnEndLine);
        int col = Math.min(columnStartCol, columnEndCol);

        ignoreTextChanges = true;

        // Insert text on each line in the selection
        for (int line = minLine; line <= maxLine; line++) {
            int pos = lineColumnToPosition(line, col);
            if (pos >= 0 && pos <= getLength()) {
                insertText(pos, text);
            }
        }

        ignoreTextChanges = false;
        if (document != null) {
            document.setContent(getText());
        }

        // Update column positions
        columnStartCol += text.length();
        columnEndCol += text.length();
    }

    private void deleteInColumnSelection(boolean backspace) {
        int minLine = Math.min(columnStartLine, columnEndLine);
        int maxLine = Math.max(columnStartLine, columnEndLine);
        int minCol = Math.min(columnStartCol, columnEndCol);
        int maxCol = Math.max(columnStartCol, columnEndCol);

        ignoreTextChanges = true;

        // Delete from bottom to top to maintain position integrity
        for (int line = maxLine; line >= minLine; line--) {
            String lineText = getLineText(line);
            if (backspace && minCol > 1) {
                int pos = lineColumnToPosition(line, minCol - 1);
                if (pos >= 0 && pos < getLength()) {
                    deleteText(pos, pos + 1);
                }
            } else if (!backspace && minCol <= lineText.length()) {
                int pos = lineColumnToPosition(line, minCol);
                if (pos >= 0 && pos < getLength()) {
                    deleteText(pos, pos + 1);
                }
            }
        }

        ignoreTextChanges = false;
        if (document != null) {
            document.setContent(getText());
        }

        if (backspace && minCol > 1) {
            columnStartCol--;
            columnEndCol--;
        }
    }

    private void exitColumnSelectionMode() {
        columnSelectionMode = false;
        columnStartLine = -1;
        columnStartCol = -1;
        columnEndLine = -1;
        columnEndCol = -1;

        // Clear all style spans
        clearStyle(0, getLength());

        System.out.println("Exited column selection mode");
    }

    private CursorPosition positionToLineColumn(int pos) {
        String text = getText(0, Math.min(pos, getLength()));
        int line = 1;
        int lastNewlinePos = -1;

        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                lastNewlinePos = i;
            }
        }

        int column = pos - lastNewlinePos;
        return new CursorPosition(line, column);
    }

    private int lineColumnToPosition(int line, int column) {
        String text = getText();
        int currentLine = 1;
        int pos = 0;

        for (int i = 0; i < text.length(); i++) {
            if (currentLine == line) {
                int lineStart = i;
                int col = 1;
                while (i < text.length() && text.charAt(i) != '\n' && col < column) {
                    i++;
                    col++;
                }
                return lineStart + column - 1;
            }
            if (text.charAt(i) == '\n') {
                currentLine++;
            }
        }

        return text.length();
    }

    private String getLineText(int line) {
        String text = getText();
        int currentLine = 1;
        int lineStart = 0;

        for (int i = 0; i < text.length(); i++) {
            if (currentLine == line) {
                lineStart = i;
                int lineEnd = i;
                while (lineEnd < text.length() && text.charAt(lineEnd) != '\n') {
                    lineEnd++;
                }
                return text.substring(lineStart, lineEnd);
            }
            if (text.charAt(i) == '\n') {
                currentLine++;
            }
        }

        return "";
    }

    private int getCaretPositionAt(double x, double y) {
        // Use RichTextFX's hit() method to convert mouse coordinates to text position
        try {
            org.fxmisc.richtext.CharacterHit hit = hit(x, y);
            return hit.getInsertionIndex();
        } catch (Exception e) {
            // Fallback to current caret position if hit detection fails
            return getCaretPosition();
        }
    }
}
