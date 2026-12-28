package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.document.Language;
import com.maislog.nextpad.core.syntax.JsonSyntax;
import javafx.geometry.Insets;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.GenericStyledArea;
import org.fxmisc.richtext.NavigationActions;
import org.fxmisc.richtext.model.SegmentOps;
import org.fxmisc.richtext.model.SimpleEditableStyledDocument;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Code editor component using RichTextFX.
 *
 * <p>It is RichTextFX's {@code CodeArea} rebuilt on {@link GenericStyledArea}, because CodeArea does not
 * let us choose how text is drawn, and we need that to show control characters as badges
 * (see {@link SpecialChars}). The word navigation below is CodeArea's.
 */
public class CodeEditor extends GenericStyledArea<Collection<String>, String, Collection<String>> {
    private static final String INDENT = "    ";
    private static final Pattern WORD_PATTERN = Pattern.compile("\\w+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern WORD_OR_SYMBOL = Pattern.compile("([\\W&&[^\\h]]{2}|\\w*)\\h*", Pattern.UNICODE_CHARACTER_CLASS);

    private Document document;
    private boolean ignoreTextChanges = false;
    private double fontSize = 14.0; // Default font size
    /** The bundled editor font (OFL, see /fonts/LICENSE-JetBrainsMono.txt); the default for new editors. */
    public static final String BUNDLED_FONT = "JetBrains Mono";
    private static String defaultFontFamily = BUNDLED_FONT;
    private String fontFamily = defaultFontFamily;
    private static final double MIN_FONT_SIZE = 8.0;
    private static final double MAX_FONT_SIZE = 72.0;
    private static final String TEXT_BACKGROUND = "#f5f5f5";
    private static final String GUTTER_COLOR = "#e4e4e4";
    private static final String GUTTER_BORDER_COLOR = "#dcdcdc";
    /** Breathing room between the divider and the text, in the text's background colour (part of the gutter width). */
    private static final double GUTTER_GAP = 4;
    private static final String LINE_NUMBER_COLOR = "#7a7a7a";
    private static final String CURRENT_LINE_NUMBER_COLOR = "#1f2328";
    private final Region gutterBackground = new Region();
    private int gutterDigits = 2;

    // Notepad++-style columnar selection (Alt+drag, Alt+Shift+drag, Alt+Shift+arrows)
    private ColumnSelection columnSelection;
    // Interactive Markdown checklists ("- [ ] task")
    private TaskList taskList;
    private JsonCheck jsonCheck;
    // "Show All Characters": spaces, tabs (SpecialChars) and line ends (LineEndMarks)
    private boolean showAllCharacters;
    private LineEndMarks lineEndMarks;
    // Stripes for changed lines: orange unsaved, green saved this session (ChangeMarks)
    private ChangeMarks changeMarks;

    static {
        for (String file : new String[] {"JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf"}) {
            try (var in = CodeEditor.class.getResourceAsStream("/fonts/" + file)) {
                if (in != null) {
                    Font.loadFont(in, 14);
                }
            } catch (java.io.IOException e) {
                System.err.println("Failed to load font " + file + ": " + e.getMessage());
            }
        }
    }

    /** The font family new editors start with (Settings > Editor font). */
    public static void setDefaultFontFamily(String family) {
        defaultFontFamily = family == null || family.isBlank() ? BUNDLED_FONT : family;
    }

    /** Changes this editor's font family; the size (zoom) stays. */
    public void setFontFamily(String family) {
        String f = family == null || family.isBlank() ? BUNDLED_FONT : family;
        if (!f.equals(fontFamily)) {
            fontFamily = f;
            updateFontSize();
        }
    }

    /**
     * The fixed-width font families installed on this computer (any OS), the bundled one first. A family counts
     * when narrow and wide letters and digits all have the same width.
     */
    /** Chinese, Japanese and Korean system fonts and symbol fonts: fixed-width Latin, but not meant for code. */
    private static final Pattern NOT_FOR_CODE = Pattern.compile(
            "^AR PL|UKai|UMing|Ming|SimSun|SimHei|KaiTi|FangSong|Mincho|MS Gothic|Gulim|Dotum|Batang|Gungsuh"
                    + "|CJK|Droid Sans Fallback|WenQuanYi|Symbol|Dings|Webdings|Wingdings|Marlett",
            Pattern.CASE_INSENSITIVE);

    public static java.util.List<String> monospaceFamilies() {
        java.util.List<String> result = new java.util.ArrayList<>(java.util.List.of(BUNDLED_FONT));
        for (String family : Font.getFamilies()) {
            if (family.equals(BUNDLED_FONT) || family.equalsIgnoreCase("Monospaced")
                    || NOT_FOR_CODE.matcher(family).find()) {
                continue; // an alias, or a CJK/symbol font whose Latin letters merely happen to be fixed-width
            }
            Font font = Font.font(family, 20);
            if (!font.getFamily().equals(family)) {
                continue; // fell back to another font
            }
            double narrow = width("iiiiiiiiii", font);
            if (narrow > 0 && Math.abs(narrow - width("WWWWWWWWWW", font)) < 0.5
                    && Math.abs(narrow - width("0000000000", font)) < 0.5
                    && Math.abs(narrow - width("mmmmmmmmmm", font)) < 0.5) {
                result.add(family);
            }
        }
        return result;
    }

    private static double width(String text, Font font) {
        Text probe = new Text(text);
        probe.setFont(font);
        return probe.getLayoutBounds().getWidth();
    }

    /** The editor font at the current size, for measuring text (column selection, gutter, badges). */
    public Font editorFont() {
        return Font.font(fontFamily, fontSize);
    }

    public CodeEditor() {
        super(Collections.<String>emptyList(), (paragraph, classes) -> paragraph.getStyleClass().addAll(classes),
                Collections.<String>emptyList(),
                new SimpleEditableStyledDocument<>(Collections.<String>emptyList(), Collections.<String>emptyList()),
                SegmentOps.styledTextOps(), false, SpecialChars::createNode);
        getStyleClass().add("code-area");
        getStylesheets().add(CodeArea.class.getResource("code-area.css").toExternalForm());
        setUseInitialStyleForInsertion(true);
        initialize();
    }

    private void initialize() {
        // Show line numbers with custom styling
        updateLineNumbers();

        // Set default editor styling
        updateFontSize();

        // Add a colored background to the gutter area
        addGutterBackground();

        // No wrapping by default; View > Word Wrap turns it on (setWordWrap)
        setWrapText(false);

        // Listen to text changes
        textProperty().addListener((obs, oldText, newText) -> {
            if (!ignoreTextChanges && document != null) {
                document.setContent(newText);
            }
        });

        // Tab indents, Shift+Tab unindents (all selected lines, like Notepad++)
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.TAB && !columnSelection.isActive()
                    && !event.isControlDown() && !event.isAltDown() && !event.isMetaDown()) {
                if (event.isShiftDown()) {
                    unindentSelectedLines();
                } else if (selectionSpansLines()) {
                    indentSelectedLines();
                } else {
                    replaceSelection(INDENT);
                }
                requestFollowCaret();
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
        jsonCheck = new JsonCheck(this, taskList);
        lineEndMarks = new LineEndMarks(this, () -> document != null
                && document.getLineEnding() == Document.LineEnding.CRLF ? List.of("CR", "LF") : List.of("LF"));
        changeMarks = new ChangeMarks(this);

        // Load custom CSS for column selection highlighting
        try {
            String css = getClass().getResource("/editor-style.css").toExternalForm();
            getStylesheets().add(css);
        } catch (Exception e) {
            System.err.println("Failed to load editor-style.css: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ indentation

    private boolean selectionSpansLines() {
        var sel = getCaretSelectionBind();
        return getSelection().getLength() > 0 && sel.getStartParagraphIndex() != sel.getEndParagraphIndex();
    }

    /** Selected lines [first, last]. A selection ending at the very start of a line leaves that line out. */
    private int[] selectedLines() {
        var sel = getCaretSelectionBind();
        int first = sel.getStartParagraphIndex();
        int last = sel.getEndParagraphIndex();
        if (last > first && sel.getEndColumnPosition() == 0) {
            last--;
        }
        return new int[]{first, last};
    }

    /** Tab with a multi-line selection: four spaces in front of every selected, non-empty line. */
    public void indentSelectedLines() {
        int[] lines = selectedLines();
        int[] added = new int[lines[1] - lines[0] + 1];
        StringBuilder sb = new StringBuilder();
        for (int line = lines[0]; line <= lines[1]; line++) {
            String text = getParagraph(line).getText();
            if (!text.isEmpty() || lines[0] == lines[1]) {
                sb.append(INDENT);
                added[line - lines[0]] = INDENT.length();
            }
            sb.append(text);
            if (line < lines[1]) {
                sb.append('\n');
            }
        }
        replaceLines(lines, sb.toString(), added);
    }

    /** Shift+Tab: removes one indent level (a tab, or up to four spaces) from every selected line. */
    public void unindentSelectedLines() {
        int[] lines = selectedLines();
        int[] removed = new int[lines[1] - lines[0] + 1];
        StringBuilder sb = new StringBuilder();
        for (int line = lines[0]; line <= lines[1]; line++) {
            String text = getParagraph(line).getText();
            int cut = 0;
            if (text.startsWith("\t")) {
                cut = 1;
            } else {
                while (cut < INDENT.length() && cut < text.length() && text.charAt(cut) == ' ') {
                    cut++;
                }
            }
            removed[line - lines[0]] = -cut;
            sb.append(text, cut, text.length());
            if (line < lines[1]) {
                sb.append('\n');
            }
        }
        replaceLines(lines, sb.toString(), removed);
    }

    /**
     * Replaces whole lines in one edit (one undo step) and moves the selection along with the text:
     * {@code shift[i]} characters were added (or removed, if negative) at the start of line {@code first + i}.
     */
    private void replaceLines(int[] lines, String replacement, int[] shift) {
        boolean changed = false;
        for (int s : shift) {
            changed |= s != 0;
        }
        if (!changed) {
            return;
        }
        var anchor = offsetToPosition(getAnchor(), org.fxmisc.richtext.model.TwoDimensional.Bias.Forward);
        int anchorLine = anchor.getMajor();
        int anchorColumn = shifted(lines, shift, anchorLine, anchor.getMinor());
        int caretLine = getCurrentParagraph();
        int caretColumn = shifted(lines, shift, caretLine, getCaretColumn());
        getUndoManager().preventMerge(); // each indent / unindent is its own undo step
        replaceText(lines[0], 0, lines[1], getParagraph(lines[1]).length(), replacement);
        getUndoManager().preventMerge();
        selectRange(anchorLine, anchorColumn, caretLine, caretColumn);
    }

    private static int shifted(int[] lines, int[] shift, int line, int column) {
        if (line < lines[0] || line > lines[1] || column == 0) {
            return column; // column 0 stays at the line start (e.g. a selection ending on the next line)
        }
        int s = shift[line - lines[0]];
        return s >= 0 ? column + s : Math.max(0, column + s);
    }

    // ------------------------------------------------------------------ word navigation (from CodeArea)

    @Override
    public void wordBreaksBackwards(int n, NavigationActions.SelectionPolicy selectionPolicy) {
        if (getLength() == 0) {
            return;
        }
        var csb = getCaretSelectionBind();
        int paragraph = csb.getParagraphIndex();
        int column = csb.getColumnPosition();
        int prevWord = 0;
        if (column == 0) {
            prevWord = getParagraph(--paragraph).length();
            moveTo(paragraph, prevWord, selectionPolicy);
            return;
        }
        Matcher m = WORD_OR_SYMBOL.matcher(getText(paragraph));
        while (m.find()) {
            if (m.start() == column) {
                moveTo(paragraph, prevWord, selectionPolicy);
                break;
            }
            if ((prevWord = m.end()) >= column) {
                moveTo(paragraph, m.start(), selectionPolicy);
                break;
            }
        }
    }

    @Override
    public void wordBreaksForwards(int n, NavigationActions.SelectionPolicy selectionPolicy) {
        if (getLength() == 0) {
            return;
        }
        var csb = getCaretSelectionBind();
        int paragraph = csb.getParagraphIndex();
        int column = csb.getColumnPosition();
        Matcher m = WORD_OR_SYMBOL.matcher(getText(paragraph));
        while (m.find()) {
            if (m.start() > column) {
                moveTo(paragraph, m.start(), selectionPolicy);
                break;
            }
            if (m.hitEnd()) {
                moveTo(paragraph + 1, 0, selectionPolicy);
            }
        }
    }

    @Override
    public void selectWord() {
        if (getLength() == 0) {
            return;
        }
        var csb = getCaretSelectionBind();
        int paragraph = csb.getParagraphIndex();
        int column = csb.getColumnPosition();
        Matcher m = WORD_PATTERN.matcher(getText(paragraph));
        while (m.find()) {
            if (m.end() > column) {
                csb.selectRange(paragraph, m.start(), paragraph, m.end());
                return;
            }
        }
    }

    /**
     * Gives the line-number column its own full-height background (also below the last line), a little darker
     * than the text area, with a thin divider. Like the line numbers it stays put when the text scrolls sideways.
     */
    private void addGutterBackground() {
        gutterBackground.setManaged(false);
        gutterBackground.setMouseTransparent(true);
        gutterBackground.setStyle("-fx-background-color: " + GUTTER_COLOR + ";"
                + "-fx-border-color: transparent " + GUTTER_BORDER_COLOR + " transparent transparent;"
                + "-fx-border-width: 0 1 0 0;");
        getChildren().add(0, gutterBackground); // behind the text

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
        gutterBackground.resizeRelocate(0, 0, gutterWidth() - GUTTER_GAP, getHeight());
    }

    private int lineNumberDigits() {
        return Math.max(2, String.valueOf(getParagraphs().size()).length());
    }

    /** Width of the line-number column: room for the digits plus padding. */
    /**
     * First and last line (0-based) that may be in view, found from what is under the top and bottom
     * edges, with one line of margin. Use {@link #getParagraphBoundsOnScreen(int)} to skip lines out of view.
     * ({@code getVisibleParagraphs()} can be stale after the editor is re-parented, e.g. into a preview split.)
     */
    int[] visibleLineRange() {
        int last = getParagraphs().size() - 1;
        return new int[]{Math.max(0, lineAt(0) - 1), Math.min(last, lineAt(getHeight()) + 1)};
    }

    /**
     * The line at the top of the view (0-based); the fraction says how far it is scrolled past.
     * Only meaningful after layout (e.g. from a post-layout pulse listener), not right after a scroll call.
     */
    public double topLine() {
        int line = lineAt(0);
        var bounds = getParagraphBoundsOnScreen(line).map(this::screenToLocal);
        if (bounds.isEmpty() || bounds.get().getHeight() <= 0) {
            return line;
        }
        double past = (0 - bounds.get().getMinY()) / bounds.get().getHeight();
        return line + Math.max(0, Math.min(1, past));
    }

    /** Scrolls so that this line (0-based; a fraction is rounded) is at the top of the view. */
    public void scrollToLine(double line) {
        int last = getParagraphs().size() - 1;
        showParagraphAtTop((int) Math.max(0, Math.min(last, Math.round(line))));
    }

    private int lineAt(double y) {
        try {
            int offset = hit(gutterWidth() + 1, y).getInsertionIndex();
            return offsetToPosition(offset, org.fxmisc.richtext.model.TwoDimensional.Bias.Forward).getMajor();
        } catch (RuntimeException notLaidOutYet) {
            return 0; // e.g. a tab that was just opened and has no viewport yet
        }
    }

    double gutterWidth() {
        Text probe = new Text("0");
        probe.setFont(editorFont());
        return Math.max(50, Math.ceil(gutterDigits * probe.getLayoutBounds().getWidth()) + 15) + GUTTER_GAP;
    }

    /**
     * Updates line numbers to match font size.
     */
    private void updateLineNumbers() {
        gutterDigits = lineNumberDigits();
        double width = gutterWidth();
        IntFunction<javafx.scene.Node> lineNumberFactory = lineIndex -> {
            Text text = new Text(String.valueOf(lineIndex + 1));
            text.setFont(editorFont());
            text.setFontSmoothingType(javafx.scene.text.FontSmoothingType.LCD); // as sharp as the text
            // The caret's line number stands out. Inline style, because editor-style.css sets the .text fill;
            // the binding listens weakly, so numbers of lines scrolled away can be collected.
            text.styleProperty().bind(javafx.beans.binding.Bindings.createStringBinding(
                    () -> "-fx-fill: " + (getCurrentParagraph() == lineIndex ? CURRENT_LINE_NUMBER_COLOR : LINE_NUMBER_COLOR) + ";",
                    currentParagraphProperty()));

            // RichTextFX keeps line numbers at the left edge when the text scrolls sideways and draws them on top
            // of the text, so the box is opaque (gutter colour and divider): text scrolled under it stays hidden.
            javafx.scene.layout.HBox hbox = new javafx.scene.layout.HBox(text);
            // The gutter colour stops GUTTER_GAP before the text; the gap has the text's background.
            hbox.setStyle("-fx-background-color: " + TEXT_BACKGROUND + ", " + GUTTER_COLOR + ";"
                    + "-fx-background-insets: 0, 0 " + GUTTER_GAP + " 0 0;"
                    + "-fx-border-color: transparent " + GUTTER_BORDER_COLOR + " transparent transparent;"
                    + "-fx-border-width: 0 1 0 0; -fx-border-insets: 0 " + GUTTER_GAP + " 0 0;");
            hbox.setPadding(new Insets(0, 10 + GUTTER_GAP, 0, 5));
            // Top, not centre: with word wrap a line can span several rows; its number goes on the first.
            hbox.setAlignment(javafx.geometry.Pos.TOP_RIGHT);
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
            "-fx-font-family: '" + fontFamily.replace("'", "") + "', 'Consolas', 'Menlo', monospace; " +
            "-fx-font-size: " + fontSize + "px; " +
            "-fx-background-color: " + TEXT_BACKGROUND + "; " +
            "-fx-text-fill: #1f2328;"
        );

        // Update line numbers to match the new font size
        updateLineNumbers();
        if (lineEndMarks != null) {
            lineEndMarks.markDirty();
        }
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
     * Whether the text is coloured as JSON: a .json file, or a plain-text tab (often untitled, pasted) whose first
     * non-blank line starts with { or [. Checked on every restyle, so it follows typing and pasting.
     */
    public boolean isJsonSyntax() {
        Language language = document == null ? Language.PLAIN_TEXT : document.getLanguage();
        if (language == Language.JSON) {
            return true;
        }
        if (language != Language.PLAIN_TEXT) {
            return false;
        }
        int lines = getParagraphs().size();
        for (int i = 0; i < lines && i < 50; i++) { // leading blank lines only; stops at the first text
            String text = getParagraph(i).getText();
            if (!text.isBlank()) {
                return JsonSyntax.looksLikeJson(text);
            }
        }
        return false;
    }

    /** Marks a JSON error (1-based line and column, as parsers report them) in the text, without a popup. */
    public void showJsonError(int line, int column, String why) {
        jsonCheck.show(line - 1, column - 1, why);
    }

    public boolean isShowAllCharacters() {
        return showAllCharacters;
    }

    /**
     * Shows spaces as dots, tabs as lines and line ends as CR/LF badges, like Notepad++'s
     * "Show All Characters". Control characters are always shown.
     */
    public void setShowAllCharacters(boolean show) {
        if (show == showAllCharacters) {
            return;
        }
        showAllCharacters = show;
        taskList.restyleAll();
        lineEndMarks.setEnabled(show);
    }

    /**
     * Word wrap, like Notepad++'s View > Word wrap: a line longer than the view continues on the next
     * row (still one line, with one line number) instead of scrolling sideways. The text is not changed.
     */
    public void setWordWrap(boolean wrap) {
        if (wrap == isWrapText()) {
            return;
        }
        int top = lineAt(0);
        setWrapText(wrap);
        if (wrap) {
            scrollXToPixel(0); // nothing is off to the side any more
        }
        // The paragraphs re-wrap, but the virtual flow (Flowless) that places them takes in new row sizes only
        // after a 15 ms quiet period, and nothing lays it out again after that: the screen would keep the old rows
        // until something else (e.g. a click) moves it. So lay it out again once that period is over, keeping the
        // same line at the top.
        relayoutFlow();
        javafx.animation.PauseTransition settle = new javafx.animation.PauseTransition(javafx.util.Duration.millis(60));
        settle.setOnFinished(e -> {
            showParagraphAtTop(Math.min(top, getParagraphs().size() - 1));
            relayoutFlow();
        });
        settle.play();
    }

    /** Makes the paragraph flow place its rows again (e.g. after their heights changed). */
    private void relayoutFlow() {
        for (javafx.scene.Node child : getChildrenUnmodifiable()) {
            if (child instanceof org.fxmisc.flowless.VirtualFlow<?, ?> flow) {
                flow.requestLayout();
            }
        }
        lineEndMarks.markDirty();
    }

    public boolean isWordWrap() {
        return isWrapText();
    }

    /**
     * View > Show Changed Lines: orange stripes beside unsaved lines, green beside saved ones. The
     * comparison is against {@link Document#getBaseline()}, so undoing back to the saved text clears it.
     */
    public void setShowChangedLines(boolean show) {
        changeMarks.setEnabled(show);
    }

    public boolean isShowChangedLines() {
        return changeMarks.isEnabled();
    }

    /** The document was saved: its baseline moved, so the stripes are compared again (and usually go away). */
    public void markDocumentSaved() {
        changeMarks.refresh();
    }

    /** Sets the font size (zoom), e.g. when restoring a session. */
    public void setFontSize(double size) {
        if (size >= MIN_FONT_SIZE && size <= MAX_FONT_SIZE && size != fontSize) {
            fontSize = size;
            updateFontSize();
        }
    }

    /** Gets the current font size. */
    public double getFontSize() {
        return fontSize;
    }

    /**
     * Binds this editor to a document.
     */
    public void bindDocument(Document document) {
        this.document = document;
        loadDocumentContent();
        lineEndMarks.markDirty(); // the line ending may differ
        changeMarks.refresh(); // the baseline is this document's
    }

    /**
     * Loads content from the bound document.
     */
    private void loadDocumentContent() {
        if (document != null) {
            ignoreTextChanges = true;
            replaceText(document.getContent());
            ignoreTextChanges = false;
            // Loading is not an edit: without this, the first Undo would take the whole text away.
            getUndoManager().forgetHistory();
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
        // From the paragraph model, not by scanning the text: this runs on every caret move.
        return new CursorPosition(getCurrentParagraph() + 1, getCaretColumn() + 1);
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
