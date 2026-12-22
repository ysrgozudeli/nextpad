package com.maislog.nextpad.ui.editor;

import javafx.application.Platform;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import com.maislog.nextpad.core.syntax.JsonSyntax;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.fxmisc.richtext.model.TwoDimensional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interactive Markdown checklists in a text tab. Files stay plain text ({@code - [ ] task},
 * {@code - [x] done}); NextPad styles them and makes them easy to work with:
 *
 * <ul>
 *   <li>Click the {@code [ ]} or press Ctrl+Enter on the line to toggle it; Ctrl+Enter on a plain
 *       line turns it into a task.</li>
 *   <li>Enter on a task line starts a new task with the same indent; Enter on an empty task ends the list.</li>
 *   <li>Done tasks are greyed out and struck through.</li>
 * </ul>
 */
final class TaskList {

    /** indent, bullet ("-", "*", "+" or "1."), box state (" " / "x"), text. */
    static final Pattern TASK = Pattern.compile("^(\\s*)([-*+]|\\d+[.)])\\s\\[([ xX])\\](\\s?)(.*)$");
    private static final Pattern TASK_IN_TEXT = Pattern.compile("^\\s*(?:[-*+]|\\d+[.)])\\s\\[([ xX])\\]", Pattern.MULTILINE);

    private final CodeEditor area;
    private int dirtyFrom = Integer.MAX_VALUE;
    private int dirtyTo = -1;
    private boolean restyleScheduled;
    private boolean json; // the lines are coloured as JSON
    private int errorLine = -1; // a JSON error marked by JsonCheck
    private int errorColumn = -1;

    TaskList(CodeEditor area) {
        this.area = area;

        // Restyle the paragraphs a change touched (after the change, outside the event).
        area.plainTextChanges().subscribe(change -> {
            int from = area.offsetToPosition(Math.min(change.getPosition(), area.getLength()),
                    TwoDimensional.Bias.Forward).getMajor();
            int to = area.offsetToPosition(Math.min(change.getInsertionEnd(), area.getLength()),
                    TwoDimensional.Bias.Forward).getMajor();
            markDirty(from, to);
        });

        area.addEventFilter(KeyEvent.KEY_PRESSED, this::onKeyPressed);
        area.addEventFilter(MouseEvent.MOUSE_CLICKED, this::onMouseClicked);
    }

    /** Counts tasks in the whole text: {done, total}. */
    static int[] count(String text) {
        Matcher m = TASK_IN_TEXT.matcher(text);
        int done = 0;
        int total = 0;
        while (m.find()) {
            total++;
            if (!m.group(1).equals(" ")) {
                done++;
            }
        }
        return new int[]{done, total};
    }

    // ------------------------------------------------------------------ input

    private void onKeyPressed(KeyEvent e) {
        if (e.getCode() != KeyCode.ENTER || area.isColumnSelectionActive() || e.isAltDown() || e.isShiftDown()) {
            return;
        }
        int line = area.getCurrentParagraph();
        String text = area.getParagraph(line).getText();
        Matcher m = TASK.matcher(text);

        if (e.isShortcutDown()) {
            toggleOrCreate(line);
            e.consume();
            return;
        }

        if (!m.matches() || area.getSelection().getLength() > 0) {
            return; // ordinary Enter
        }
        boolean emptyTask = m.group(5).isBlank();
        int caretColumn = area.getCaretColumn();
        if (emptyTask && caretColumn == text.length()) {
            // Enter on an empty task ends the list: remove the "- [ ] " prefix.
            area.replaceText(line, 0, line, text.length(), "");
        } else {
            // Continue the list with a new open task at the same indent (numbers count up).
            String bullet = m.group(2);
            Matcher number = Pattern.compile("(\\d+)([.)])").matcher(bullet);
            if (number.matches()) {
                bullet = (Integer.parseInt(number.group(1)) + 1) + number.group(2);
            }
            area.insertText(area.getCaretPosition(), "\n" + m.group(1) + bullet + " [ ] ");
        }
        area.requestFollowCaret();
        e.consume();
    }

    /** A click on the "[ ]" / "[x]" of a task toggles it. */
    private void onMouseClicked(MouseEvent e) {
        if (e.getButton() != MouseButton.PRIMARY || e.getClickCount() != 1 || e.isShiftDown()
                || e.isAltDown() || e.isShortcutDown() || area.isColumnSelectionActive()) {
            return;
        }
        var hit = area.hit(e.getX(), e.getY()).getCharacterIndex();
        if (hit.isEmpty()) {
            return;
        }
        var pos = area.offsetToPosition(hit.getAsInt(), TwoDimensional.Bias.Forward);
        int line = pos.getMajor();
        int column = pos.getMinor();
        int[] box = boxRange(area.getParagraph(line).getText());
        if (box != null && column >= box[0] && column < box[1]) {
            toggle(line);
            e.consume();
        }
    }

    /**
     * Ctrl+Enter: ticks or unticks a task line; turns any other line into a task ("- [ ] ").
     * After converting, the caret goes to the end of the line, ready to type the task.
     */
    void toggleOrCreate(int line) {
        String text = area.getParagraph(line).getText();
        if (TASK.matcher(text).matches()) {
            toggle(line);
            return;
        }
        String indent = text.substring(0, text.length() - text.stripLeading().length());
        area.replaceText(line, 0, line, indent.length(), indent + "- [ ] ");
        area.moveTo(line, area.getParagraph(line).length());
        area.requestFollowCaret();
    }

    /** Flips "[ ]" and "[x]" on a task line (a one-character change, one undo step). */
    void toggle(int line) {
        String text = area.getParagraph(line).getText();
        int[] box = boxRange(text);
        if (box == null) {
            return;
        }
        int markColumn = box[0] + 1;
        String replacement = text.charAt(markColumn) == ' ' ? "x" : " ";
        int caret = area.getCaretPosition();
        area.replaceText(line, markColumn, line, markColumn + 1, replacement);
        area.moveTo(Math.min(caret, area.getLength()));
    }

    /** Columns [start, end) of the "[ ]" box on a task line, or null. */
    private static int[] boxRange(String text) {
        Matcher m = TASK.matcher(text);
        if (!m.matches()) {
            return null;
        }
        int start = m.end(2) + 1; // after the bullet and one space
        return new int[]{start, start + 3};
    }

    // ------------------------------------------------------------------ styling
    // Every changed line is restyled here, so the SpecialChars marks (control characters, whitespace) are added here too.

    void restyleAll() {
        markDirty(0, area.getParagraphs().size() - 1);
    }

    private void markDirty(int from, int to) {
        dirtyFrom = Math.min(dirtyFrom, from);
        dirtyTo = Math.max(dirtyTo, to);
        if (!restyleScheduled) {
            restyleScheduled = true;
            Platform.runLater(this::restyleDirty);
        }
    }

    private void restyleDirty() {
        restyleScheduled = false;
        int last = area.getParagraphs().size() - 1;
        int from = Math.max(0, Math.min(dirtyFrom, last));
        int to = Math.min(dirtyTo, last);
        dirtyFrom = Integer.MAX_VALUE;
        dirtyTo = -1;
        boolean nowJson = area.isJsonSyntax();
        if (nowJson != json) { // e.g. "{" typed into an empty tab: every line changes colour
            json = nowJson;
            from = 0;
            to = last;
        }
        if (to < from) {
            return;
        }
        // One style change for the whole range: every change makes the editor rebuild its full text for
        // listeners, so styling line by line costs (lines x document size) and froze large files.
        StyleSpansBuilder<Collection<String>> all = new StyleSpansBuilder<>();
        int length = 0;
        for (int line = from; line <= to; line++) {
            if (line > from) {
                all.add(Collections.emptyList(), 1); // the line break
                length++;
            }
            StyleSpans<Collection<String>> spans = lineStyle(line, area.getParagraph(line).getText());
            if (spans != null) {
                all.addAll(spans);
                length += spans.length();
            }
        }
        if (length > 0) {
            area.setStyleSpans(area.getAbsolutePosition(from, 0), all.create());
        }
    }

    /** The styles of one line (JSON colours or checklist, + SpecialChars marks), or null for an empty line. */
    private StyleSpans<Collection<String>> lineStyle(int line, String text) {
        if (text.isEmpty()) {
            return null;
        }
        StyleSpansBuilder<Collection<String>> spans = new StyleSpansBuilder<>();
        Matcher m = TASK.matcher(text);
        if (json) {
            for (JsonSyntax.Span span : JsonSyntax.spans(text)) {
                spans.add(span.style() == null ? Collections.emptyList() : List.of(span.style()), span.length());
            }
        } else if (!m.matches()) {
            spans.add(Collections.emptyList(), text.length());
        } else {
            boolean done = !m.group(3).equals(" ");
            int boxStart = m.end(2) + 1;
            spans.add(Collections.emptyList(), boxStart);
            spans.add(List.of(done ? "task-box-done" : "task-box"), 3);
            int rest = text.length() - boxStart - 3;
            if (rest > 0) {
                spans.add(done ? List.of("task-done") : Collections.emptyList(), rest);
            }
        }
        StyleSpans<Collection<String>> base = spans.create();
        if (json && line == errorLine) { // the line underlined, the character where parsing failed highlighted
            int at = Math.max(0, Math.min(errorColumn, text.length() - 1));
            StyleSpansBuilder<Collection<String>> mark = new StyleSpansBuilder<>();
            if (at > 0) {
                mark.add(List.of("json-error-line"), at);
            }
            mark.add(List.of("json-error-line", "json-error"), 1);
            if (text.length() > at + 1) {
                mark.add(List.of("json-error-line"), text.length() - at - 1);
            }
            base = base.overlay(mark.create(), (style, extra) -> {
                List<String> merged = new java.util.ArrayList<>(style);
                merged.addAll(extra);
                return merged;
            });
        }
        return SpecialChars.overlay(text, base, area.isShowAllCharacters());
    }

    int errorLine() {
        return errorLine;
    }

    /** Moves the JSON error mark (line -1: none); only the two lines involved are restyled. */
    void setError(int line, int column) {
        if (line == errorLine && column == errorColumn) {
            return;
        }
        int old = errorLine;
        errorLine = line;
        errorColumn = column;
        if (old >= 0) {
            markDirty(old, old);
        }
        if (line >= 0) {
            markDirty(line, line);
        }
    }
}
