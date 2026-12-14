package com.maislog.nextpad.ui.editor;

import javafx.animation.AnimationTimer;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.HLineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.VLineTo;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.fxmisc.richtext.Caret;
import org.fxmisc.richtext.model.TwoDimensional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Notepad++-style columnar (rectangular) selection for {@link CodeEditor}.
 *
 * <ul>
 *   <li>Alt + drag: rectangle from the mouse-press point to the mouse.</li>
 *   <li>Alt + Shift + click/drag: rectangle from the caret (or the existing rectangle's anchor) to the mouse.</li>
 *   <li>Alt + Shift + arrows / Home / End: create or resize the rectangle from the keyboard.</li>
 *   <li>Virtual space: the rectangle may extend past the end of short lines; typing pads them with spaces.</li>
 *   <li>Typing, Backspace, Delete, Tab edit every line (one undo step each); carets stay on every line.</li>
 *   <li>Ctrl+C / Ctrl+X / Ctrl+V copy, cut and paste the rectangle as a block.</li>
 *   <li>Esc, a plain click, navigation keys or shortcuts leave column mode.</li>
 * </ul>
 *
 * Lines and columns are 0-based. The rectangle is drawn by an overlay owned by this class,
 * so it never touches the document's text styles.
 */
final class ColumnSelection {

    private static final Color SELECTION_FILL = Color.rgb(255, 165, 0, 0.45);
    private static final Color CARET_FILL = Color.BLACK;
    private static final double CARET_WIDTH = 1.5;
    private static final long BLINK_NANOS = 500_000_000L;
    private static final DataFormat RECTANGULAR_FORMAT = rectangularFormat();

    private final CodeEditor area;
    private final Path selectionPath = new Path();
    private final Path caretPath = new Path();
    private final AnimationTimer timer;

    private boolean active;
    private boolean dragging;
    private boolean dragNeedsShift;
    private boolean swallowAltRelease;
    private boolean applyingEdit;
    private int anchorLine;
    private int anchorCol;
    private int caretLine;
    private int caretCol;
    private int dirtyFrames;
    private long blinkStart;
    private Double cachedTextOriginX;
    private String lastRectangularCopy;

    ColumnSelection(CodeEditor area) {
        this.area = area;

        selectionPath.setFill(SELECTION_FILL);
        selectionPath.setStroke(null);
        caretPath.setFill(CARET_FILL);
        caretPath.setStroke(null);

        Group overlay = new Group(selectionPath, caretPath);
        overlay.setManaged(false);
        overlay.setMouseTransparent(true);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(area.widthProperty());
        clip.heightProperty().bind(area.heightProperty());
        overlay.setClip(clip);
        area.addOverlay(overlay);

        timer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (dirtyFrames > 0) {
                    dirtyFrames--;
                    redraw();
                }
                boolean on = area.isFocused() && ((now - blinkStart) / BLINK_NANOS) % 2 == 0;
                caretPath.setVisible(on);
            }
        };

        installHandlers();
    }

    boolean isActive() {
        return active;
    }

    // ------------------------------------------------------------------ input

    private void installHandlers() {
        area.addEventFilter(MouseEvent.MOUSE_PRESSED, this::onMousePressed);
        area.addEventFilter(MouseEvent.MOUSE_DRAGGED, this::onMouseDragged);
        area.addEventFilter(MouseEvent.MOUSE_RELEASED, this::onMouseReleased);
        area.addEventFilter(KeyEvent.KEY_PRESSED, this::onKeyPressed);
        area.addEventFilter(KeyEvent.KEY_RELEASED, this::onKeyReleased);
        area.addEventFilter(KeyEvent.KEY_TYPED, this::onKeyTyped);

        // Scrolling, resizing, zooming: redraw the rectangle.
        area.viewportDirtyEvents().subscribe(e -> markDirty());

        // Any text change not made by us (undo, document reload...) invalidates the rectangle.
        area.plainTextChanges().subscribe(change -> {
            if (active && !applyingEdit) {
                deactivate();
            }
        });
    }

    private void onMousePressed(MouseEvent e) {
        if (e.getButton() == MouseButton.PRIMARY && e.isAltDown() && !e.isControlDown()) {
            area.requestFocus();
            int[] hit = hitColumn(e.getX(), e.getY());
            if (e.isShiftDown()) {
                if (!active) {
                    // Extend from the caret, like Notepad++'s Alt+Shift+click.
                    anchorLine = area.getCurrentParagraph();
                    anchorCol = area.getCaretColumn();
                }
            } else {
                anchorLine = hit[0];
                anchorCol = hit[1];
            }
            caretLine = hit[0];
            caretCol = hit[1];
            dragging = true;
            dragNeedsShift = e.isShiftDown();
            swallowAltRelease = true;
            activate();
            e.consume();
        } else if (active) {
            // A plain click cancels column mode and then acts normally.
            deactivate();
        }
    }

    private void onMouseDragged(MouseEvent e) {
        if (!dragging) {
            return;
        }
        if (!e.isAltDown() || (dragNeedsShift && !e.isShiftDown())) {
            dragging = false; // Alt/Shift released mid-drag: the selection is complete.
        } else {
            int[] hit = hitColumn(e.getX(), e.getY());
            caretLine = hit[0];
            caretCol = hit[1];
            changed();
        }
        e.consume();
    }

    private void onMouseReleased(MouseEvent e) {
        if (!dragging) {
            return;
        }
        dragging = false;
        e.consume();
        // A plain Alt+click without dragging just places the caret.
        if (!dragNeedsShift && anchorLine == caretLine && anchorCol == caretCol) {
            deactivate();
        }
    }

    private void onKeyReleased(KeyEvent e) {
        if (e.getCode() == KeyCode.ALT) {
            dragging = false;
            if (swallowAltRelease) {
                // Don't let the Alt release activate the menu bar after a column gesture.
                swallowAltRelease = false;
                e.consume();
            }
        } else if (e.getCode() == KeyCode.SHIFT && dragNeedsShift) {
            dragging = false;
        }
    }

    private void onKeyPressed(KeyEvent e) {
        KeyCode code = e.getCode();
        if (code.isModifierKey()) {
            return;
        }

        if (e.isAltDown() && e.isShiftDown() && !e.isShortcutDown() && isRectangleKey(code)) {
            if (!active) {
                anchorLine = caretLine = area.getCurrentParagraph();
                anchorCol = caretCol = area.getCaretColumn();
                activate();
            }
            moveCaret(code);
            swallowAltRelease = true;
            e.consume();
            return;
        }

        if (!active) {
            if (isPaste(e) && clipboardIsRectangular()) {
                pasteRectangularAtCaret();
                e.consume();
            }
            return;
        }

        if (isCopy(e)) {
            copy();
            e.consume();
        } else if (isCut(e)) {
            copy();
            if (startCol() != endCol()) {
                deleteRange(startCol(), endCol());
            }
            e.consume();
        } else if (isPaste(e)) {
            paste();
            e.consume();
        } else if (code == KeyCode.ESCAPE) {
            deactivate();
            e.consume();
        } else if (code == KeyCode.BACK_SPACE) {
            backspace();
            e.consume();
        } else if (code == KeyCode.DELETE) {
            delete();
            e.consume();
        } else if (code == KeyCode.TAB) {
            replace("    ");
            e.consume();
        } else if (code == KeyCode.ENTER) {
            deactivate(); // Leave column mode; the Enter is then handled normally.
        } else if (code.isNavigationKey() || (e.isShortcutDown() && !e.isAltDown())) {
            deactivate(); // Caret movement, undo, select-all...: leave column mode and act normally.
        }
    }

    private void onKeyTyped(KeyEvent e) {
        if (!active) {
            return;
        }
        String ch = e.getCharacter();
        // Ctrl+Alt is AltGr on Windows, which produces real characters.
        boolean shortcut = (e.isControlDown() && !e.isAltDown()) || e.isMetaDown();
        if (ch.isEmpty() || shortcut || Character.isISOControl(ch.charAt(0))) {
            return;
        }
        replace(ch);
        e.consume();
    }

    private static boolean isRectangleKey(KeyCode code) {
        return switch (code) {
            case UP, DOWN, LEFT, RIGHT, HOME, END -> true;
            default -> false;
        };
    }

    private static boolean isCopy(KeyEvent e) {
        return (e.isShortcutDown() && !e.isAltDown() && e.getCode() == KeyCode.C)
                || (e.isControlDown() && e.getCode() == KeyCode.INSERT);
    }

    private static boolean isCut(KeyEvent e) {
        return (e.isShortcutDown() && !e.isAltDown() && e.getCode() == KeyCode.X)
                || (e.isShiftDown() && !e.isControlDown() && e.getCode() == KeyCode.DELETE);
    }

    private static boolean isPaste(KeyEvent e) {
        return (e.isShortcutDown() && !e.isAltDown() && !e.isShiftDown() && e.getCode() == KeyCode.V)
                || (e.isShiftDown() && !e.isControlDown() && e.getCode() == KeyCode.INSERT);
    }

    private void moveCaret(KeyCode code) {
        switch (code) {
            case UP -> caretLine = Math.max(0, caretLine - 1);
            case DOWN -> caretLine = Math.min(area.getParagraphs().size() - 1, caretLine + 1);
            case LEFT -> caretCol = Math.max(0, caretCol - 1);
            case RIGHT -> caretCol = caretCol + 1; // virtual space allowed
            case HOME -> caretCol = 0;
            case END -> caretCol = lineLength(caretLine);
            default -> { }
        }
        changed();
    }

    // ------------------------------------------------------------------ editing

    private void replace(String text) {
        int sc = startCol();
        int ec = endCol();
        editLines(lines -> {
            for (int l = firstLine(); l <= lastLine(); l++) {
                lines.set(l, splice(lines.get(l), sc, ec, text, true));
            }
        });
        anchorCol = caretCol = sc + text.length();
        changed();
    }

    private void backspace() {
        int sc = startCol();
        if (sc != endCol()) {
            deleteRange(sc, endCol());
        } else if (sc > 0) {
            // Zero-width: delete one character before each caret (in virtual space just move left).
            deleteRange(sc - 1, sc);
        }
    }

    private void delete() {
        int sc = startCol();
        deleteRange(sc, sc != endCol() ? endCol() : sc + 1);
    }

    private void deleteRange(int from, int to) {
        editLines(lines -> {
            for (int l = firstLine(); l <= lastLine(); l++) {
                lines.set(l, splice(lines.get(l), from, to, "", false));
            }
        });
        anchorCol = caretCol = from;
        changed();
    }

    /** Replaces columns [from, to) of a line, ignoring a trailing '\r'. */
    private static String splice(String line, int from, int to, String text, boolean padShortLine) {
        String eol = line.endsWith("\r") ? "\r" : "";
        String body = line.substring(0, line.length() - eol.length());
        if (padShortLine && body.length() < from) {
            body = body + " ".repeat(from - body.length());
        }
        int a = Math.min(from, body.length());
        int b = Math.min(to, body.length());
        return body.substring(0, a) + text + body.substring(b) + eol;
    }

    // ------------------------------------------------------------------ clipboard

    private void copy() {
        String eol = System.lineSeparator();
        StringBuilder sb = new StringBuilder();
        for (int l = firstLine(); l <= lastLine(); l++) {
            String body = lineBody(l);
            int a = Math.min(startCol(), body.length());
            int b = Math.min(endCol(), body.length());
            sb.append(body, a, b).append(eol); // Notepad++ terminates every line of a block copy
        }
        String text = sb.toString();
        ClipboardContent content = new ClipboardContent();
        content.putString(text);
        content.put(RECTANGULAR_FORMAT, text);
        Clipboard.getSystemClipboard().setContent(content);
        lastRectangularCopy = text;
    }

    private boolean clipboardIsRectangular() {
        Clipboard cb = Clipboard.getSystemClipboard();
        if (!cb.hasString()) {
            return false;
        }
        return cb.hasContent(RECTANGULAR_FORMAT)
                || (lastRectangularCopy != null && lastRectangularCopy.equals(cb.getString()));
    }

    private void paste() {
        Clipboard cb = Clipboard.getSystemClipboard();
        if (!cb.hasString()) {
            return;
        }
        String text = cb.getString().replace("\r\n", "\n").replace('\r', '\n');
        if (!clipboardIsRectangular() && !text.contains("\n")) {
            replace(text); // single-line text goes into every line, like typing
            return;
        }
        List<String> pieces = blockPieces(text);
        int line = firstLine();
        int col = startCol();
        int sc = startCol();
        int ec = endCol();
        editLines(lines -> {
            for (int l = firstLine(); l <= lastLine(); l++) {
                lines.set(l, splice(lines.get(l), sc, ec, "", false));
            }
            insertBlock(lines, line, col, pieces);
        });
        deactivate();
        area.moveTo(line, Math.min(col, lineLength(line)));
    }

    /** Ctrl+V of a rectangular clipboard outside column mode: paste the block at the caret. */
    private void pasteRectangularAtCaret() {
        List<String> pieces = blockPieces(Clipboard.getSystemClipboard().getString()
                .replace("\r\n", "\n").replace('\r', '\n'));
        String old = area.getText();
        int selStart = area.getSelection().getStart();
        int selEnd = area.getSelection().getEnd();
        TwoDimensional.Position pos = area.offsetToPosition(selStart, TwoDimensional.Bias.Forward);
        int line = pos.getMajor();
        int col = pos.getMinor();
        String base = old.substring(0, selStart) + old.substring(selEnd);
        List<String> lines = new ArrayList<>(Arrays.asList(base.split("\n", -1)));
        insertBlock(lines, line, col, pieces);
        applyText(old, String.join("\n", lines));
        area.moveTo(line, Math.min(col, lineLength(line)));
    }

    private static List<String> blockPieces(String text) {
        List<String> pieces = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        if (pieces.size() > 1 && pieces.get(pieces.size() - 1).isEmpty()) {
            pieces.remove(pieces.size() - 1);
        }
        return pieces;
    }

    private static void insertBlock(List<String> lines, int line, int col, List<String> pieces) {
        for (int i = 0; i < pieces.size(); i++) {
            int l = line + i;
            while (l >= lines.size()) {
                lines.add("");
            }
            lines.set(l, splice(lines.get(l), col, col, pieces.get(i), true));
        }
    }

    // ------------------------------------------------------------------ text helpers

    private void editLines(Consumer<List<String>> edit) {
        String old = area.getText();
        List<String> lines = new ArrayList<>(Arrays.asList(old.split("\n", -1)));
        edit.accept(lines);
        applyText(old, String.join("\n", lines));
    }

    /** Applies the change as one minimal replacement, so it is a single undo step. */
    private void applyText(String oldText, String newText) {
        if (oldText.equals(newText)) {
            return;
        }
        int max = Math.min(oldText.length(), newText.length());
        int prefix = 0;
        while (prefix < max && oldText.charAt(prefix) == newText.charAt(prefix)) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < max - prefix
                && oldText.charAt(oldText.length() - 1 - suffix) == newText.charAt(newText.length() - 1 - suffix)) {
            suffix++;
        }
        applyingEdit = true;
        try {
            area.getUndoManager().preventMerge();
            area.replaceText(prefix, oldText.length() - suffix,
                    newText.substring(prefix, newText.length() - suffix));
            area.getUndoManager().preventMerge();
        } finally {
            applyingEdit = false;
        }
    }

    private String lineBody(int line) {
        String text = area.getParagraph(line).getText();
        return text.endsWith("\r") ? text.substring(0, text.length() - 1) : text;
    }

    private int lineLength(int line) {
        return lineBody(line).length();
    }

    private int firstLine() {
        return Math.min(anchorLine, caretLine);
    }

    private int lastLine() {
        return Math.max(anchorLine, caretLine);
    }

    private int startCol() {
        return Math.min(anchorCol, caretCol);
    }

    private int endCol() {
        return Math.max(anchorCol, caretCol);
    }

    // ------------------------------------------------------------------ state

    private void activate() {
        if (!active) {
            active = true;
            area.getCaretSelectionBind().getUnderlyingCaret().setShowCaret(Caret.CaretVisibility.OFF);
            timer.start();
        }
        changed();
    }

    private void deactivate() {
        if (!active) {
            return;
        }
        active = false;
        dragging = false;
        timer.stop();
        selectionPath.getElements().clear();
        caretPath.getElements().clear();
        area.getCaretSelectionBind().getUnderlyingCaret().setShowCaret(Caret.CaretVisibility.AUTO);
        area.moveTo(caretLine, Math.min(caretCol, lineLength(caretLine)));
    }

    /** The rectangle changed: keep the real caret on the caret corner and redraw. */
    private void changed() {
        area.deselect();
        area.moveTo(caretLine, Math.min(caretCol, lineLength(caretLine)));
        area.requestFollowCaret();
        blinkStart = System.nanoTime();
        markDirty();
        redraw();
    }

    private void markDirty() {
        if (active) {
            dirtyFrames = 3; // layout settles over the next pulses
        }
    }

    // ------------------------------------------------------------------ rendering & geometry

    private void redraw() {
        selectionPath.getElements().clear();
        caretPath.getElements().clear();
        if (!active) {
            return;
        }
        int visibleCount = area.getVisibleParagraphs().size();
        if (visibleCount == 0) {
            return;
        }
        try {
            int firstVisible = area.visibleParToAllParIndex(0);
            int lastVisible = area.visibleParToAllParIndex(visibleCount - 1);
            int sc = startCol();
            int ec = endCol();
            for (int l = Math.max(firstLine(), firstVisible); l <= Math.min(lastLine(), lastVisible); l++) {
                Optional<Integer> visibleIndex = area.allParToVisibleParIndex(l);
                if (visibleIndex.isEmpty()) {
                    continue;
                }
                Bounds par = area.screenToLocal(area.getVisibleParagraphBoundsOnScreen(visibleIndex.get()));
                if (par == null) {
                    continue;
                }
                Double xs = columnX(l, sc);
                Double xe = columnX(l, ec);
                Double xc = columnX(l, caretCol);
                if (xs != null && xe != null && xe > xs) {
                    addRect(selectionPath, xs, par.getMinY(), xe - xs, par.getHeight());
                }
                if (xc != null) {
                    addRect(caretPath, xc, par.getMinY(), CARET_WIDTH, par.getHeight());
                }
            }
        } catch (RuntimeException ignored) {
            // Viewport is mid-layout; the next pulse redraws.
            markDirty();
        }
    }

    private static void addRect(Path path, double x, double y, double w, double h) {
        path.getElements().addAll(new MoveTo(x, y), new HLineTo(x + w), new VLineTo(y + h), new HLineTo(x), new ClosePath());
    }

    /** Mouse position to (line, column), allowing columns past the end of the line. */
    private int[] hitColumn(double x, double y) {
        int offset = area.hit(x, y).getInsertionIndex();
        TwoDimensional.Position pos = area.offsetToPosition(offset, TwoDimensional.Bias.Forward);
        int line = pos.getMajor();
        int len = lineLength(line);
        int col = Math.min(pos.getMinor(), len);
        if (col == len) {
            Double endX = columnX(line, len);
            if (endX != null && x > endX) {
                col = len + (int) Math.round((x - endX) / charWidth());
            }
        }
        return new int[]{line, col};
    }

    /** X (area-local) of the left edge of a column on a visible line; columns may be past the line end. */
    private Double columnX(int line, int col) {
        int len = lineLength(line);
        int start = area.getAbsolutePosition(line, 0);
        if (col < len) {
            Bounds b = charBounds(start + col);
            return b == null ? null : b.getMinX();
        }
        if (len > 0) {
            Bounds b = charBounds(start + len - 1);
            return b == null ? null : b.getMaxX() + (col - len) * charWidth();
        }
        Double origin = textOriginX();
        return origin == null ? null : origin + col * charWidth();
    }

    /** X of column 0, taken from any visible non-empty line. */
    private Double textOriginX() {
        int visibleCount = area.getVisibleParagraphs().size();
        for (int v = 0; v < visibleCount; v++) {
            int line = area.visibleParToAllParIndex(v);
            if (lineLength(line) > 0) {
                Bounds b = charBounds(area.getAbsolutePosition(line, 0));
                if (b != null) {
                    cachedTextOriginX = b.getMinX();
                    return cachedTextOriginX;
                }
            }
        }
        return cachedTextOriginX != null ? cachedTextOriginX : measureEmptyOrigin();
    }

    /** Fallback when every visible line is empty: place a probe character, measure, remove it. */
    private Double measureEmptyOrigin() {
        int visibleCount = area.getVisibleParagraphs().size();
        if (visibleCount == 0) {
            return null;
        }
        Bounds par = area.screenToLocal(area.getVisibleParagraphBoundsOnScreen(0));
        if (par == null) {
            return null;
        }
        // Gutter width = paragraph width minus the text area; the line-number graphic is left-aligned.
        javafx.scene.Node graphic = area.getParagraphGraphicFactory() == null ? null
                : area.getParagraphGraphicFactory().apply(0);
        double gutter = 0;
        if (graphic instanceof javafx.scene.Parent p) {
            p.applyCss();
            p.layout();
            gutter = p.prefWidth(-1);
        }
        cachedTextOriginX = par.getMinX() + gutter;
        return cachedTextOriginX;
    }

    private Bounds charBounds(int offset) {
        Optional<Bounds> b = area.getCharacterBoundsOnScreen(offset, offset + 1);
        return b.map(area::screenToLocal).orElse(null);
    }

    private double charWidth() {
        Text probe = new Text("M");
        probe.setFont(Font.font("Consolas", area.getFontSize()));
        return probe.getLayoutBounds().getWidth();
    }

    private static DataFormat rectangularFormat() {
        String mime = "application/x-nextpad-rectangular";
        DataFormat existing = DataFormat.lookupMimeType(mime);
        return existing != null ? existing : new DataFormat(mime);
    }
}
