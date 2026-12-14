package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.document.Document;
import javafx.geometry.Insets;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.fxmisc.richtext.CodeArea;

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
    private static final String TEXT_BACKGROUND = "#f5f5f5";
    private static final String GUTTER_COLOR = "#e4e4e4";
    private static final String GUTTER_BORDER_COLOR = "#cdcdcd";
    private static final String LINE_NUMBER_COLOR = "#7a7a7a";
    private final Region gutterBackground = new Region();
    private int gutterDigits = 2;

    // Notepad++-style columnar selection (Alt+drag, Alt+Shift+drag, Alt+Shift+arrows)
    private ColumnSelection columnSelection;
    // Interactive Markdown checklists ("- [ ] task")
    private TaskList taskList;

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
            if (event.getCode() == KeyCode.TAB && !columnSelection.isActive()) {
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

        columnSelection = new ColumnSelection(this);
        taskList = new TaskList(this);

        // Load custom CSS for column selection highlighting
        try {
            String css = getClass().getResource("/editor-style.css").toExternalForm();
            getStylesheets().add(css);
        } catch (Exception e) {
            System.err.println("Failed to load editor-style.css: " + e.getMessage());
        }
    }

    /**
     * Gives the line-number column its own full-height background, a little darker than
     * the text area, with a thin divider. It sits behind the text and scrolls sideways with it.
     */
    private void addGutterBackground() {
        gutterBackground.setManaged(false);
        gutterBackground.setMouseTransparent(true);
        gutterBackground.setStyle("-fx-background-color: " + GUTTER_COLOR + ";"
                + "-fx-border-color: transparent " + GUTTER_BORDER_COLOR + " transparent transparent;"
                + "-fx-border-width: 0 1 0 0;");
        getChildren().add(0, gutterBackground); // behind the text
        estimatedScrollXProperty().addListener((obs, old, x) -> gutterBackground.setTranslateX(-x));

        // Widen the column when the line count gains a digit (e.g. 99 -> 100 lines).
        getParagraphs().addListener((javafx.collections.ListChangeListener<Object>) change -> {
            int digits = lineNumberDigits();
            if (digits != gutterDigits) {
                updateLineNumbers();
            }
        });
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        gutterBackground.resizeRelocate(0, 0, gutterWidth(), getHeight());
    }

    private int lineNumberDigits() {
        return Math.max(2, String.valueOf(getParagraphs().size()).length());
    }

    /** Width of the line-number column: room for the digits plus padding. */
    private double gutterWidth() {
        Text probe = new Text("0");
        probe.setFont(Font.font("Consolas", fontSize));
        return Math.max(50, Math.ceil(gutterDigits * probe.getLayoutBounds().getWidth()) + 15);
    }

    /**
     * Updates line numbers to match font size.
     */
    private void updateLineNumbers() {
        gutterDigits = lineNumberDigits();
        double width = gutterWidth();
        IntFunction<javafx.scene.Node> lineNumberFactory = lineIndex -> {
            Text text = new Text(String.valueOf(lineIndex + 1));
            text.setFont(Font.font("Consolas", fontSize));
            text.setFill(Color.web(LINE_NUMBER_COLOR));

            // Transparent: the full-height gutter background shows through.
            javafx.scene.layout.HBox hbox = new javafx.scene.layout.HBox(text);
            hbox.setPadding(new Insets(0, 10, 0, 5));
            hbox.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
            hbox.setMinWidth(width);
            hbox.setPrefWidth(width);
            hbox.setMaxWidth(width);

            return hbox;
        };

        setParagraphGraphicFactory(lineNumberFactory);
        requestLayout();
    }

    /**
     * Updates the editor font size.
     */
    private void updateFontSize() {
        setStyle(
            "-fx-font-family: 'Consolas', 'Courier New', 'Monaco', monospace; " +
            "-fx-font-size: " + fontSize + "px; " +
            "-fx-background-color: " + TEXT_BACKGROUND + "; " +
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

    /** Markdown tasks in this file: {done, total}. */
    public int[] taskCounts() {
        return TaskList.count(getText());
    }

    /** Ticks or unticks the task on the caret's line, or turns that line into a task. */
    public void toggleOrCreateTaskAtCaret() {
        taskList.toggleOrCreate(getCurrentParagraph());
    }

    /** Toggles the task on the given line (0-based), if it is one. */
    public void toggleTask(int line) {
        taskList.toggle(line);
    }

    /** Whether a columnar (rectangular) selection is currently active. */
    public boolean isColumnSelectionActive() {
        return columnSelection.isActive();
    }

    /** Adds an unmanaged overlay node drawn on top of the text (used by {@link ColumnSelection}). */
    void addOverlay(javafx.scene.Node overlay) {
        getChildren().add(overlay);
    }
}
