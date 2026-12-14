package com.maislog.nextpad.ui.editor;

import javafx.scene.Node;
import javafx.scene.control.Label;
import org.fxmisc.richtext.StyledTextArea;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyledSegment;
import org.fxmisc.richtext.model.StyleSpansBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Makes invisible characters visible, as Notepad++ does. Only the view changes; the file is untouched.
 *
 * <ul>
 *   <li>Control characters (NUL, SOH, ESC, DEL, ...) are always drawn as a dark badge with their name.
 *       Every control character gets its own style span (so it is its own segment), and the editor's node
 *       factory draws that segment as a {@link Label}. A JavaFX TextFlow counts an embedded node as one
 *       character, so caret, selection, clicks and column numbers stay right.</li>
 *   <li>With "Show All Characters" on, spaces are drawn as a light dot and tabs as a light line across the
 *       tab's width (line ends are drawn by {@link LineEndMarks}). Both keep their width, one for one.</li>
 * </ul>
 */
final class SpecialChars {

    static final String STYLE_CLASS = "control-char";
    static final String SPACE_CLASS = "ws-space";
    static final String TAB_CLASS = "ws-tab";
    /** Alternates between neighbours, so two control characters in a row don't merge into one segment. */
    private static final String[] PARITY = {"control-char-a", "control-char-b"};

    private static final String[] NAMES = {
            "NUL", "SOH", "STX", "ETX", "EOT", "ENQ", "ACK", "BEL", "BS", "TAB", "LF", "VT", "FF", "CR", "SO", "SI",
            "DLE", "DC1", "DC2", "DC3", "DC4", "NAK", "SYN", "ETB", "CAN", "EM", "SUB", "ESC", "FS", "GS", "RS", "US"};

    private SpecialChars() {
    }

    static boolean isControl(char c) {
        return (c < 0x20 && c != '\t' && c != '\n') || c == 0x7F;
    }

    static boolean containsControl(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isControl(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    static String name(char c) {
        return c == 0x7F ? "DEL" : c < NAMES.length ? NAMES[c] : String.format("x%02X", (int) c);
    }

    /** The editor's node factory: control characters become badges, everything else plain styled text. */
    static Node createNode(StyledSegment<String, Collection<String>> seg) {
        String text = seg.getSegment();
        if (text.length() == 1 && seg.getStyle().contains(STYLE_CLASS)) {
            Label badge = new Label(name(text.charAt(0)));
            badge.getStyleClass().add("control-char-badge");
            return badge;
        }
        return StyledTextArea.createStyledTextNode(seg, (node, classes) -> {
            node.getStyleClass().addAll(classes);
            if (classes.contains(SPACE_CLASS)) {
                node.setText("·".repeat(node.getText().length())); // middle dot, same width as a space
            } else if (classes.contains(STYLE_CLASS)) {
                node.setText(display(node.getText())); // fallback, should not happen
            }
        });
    }

    /** Unicode "control picture" stand-ins (U+2400 block); other characters are unchanged. */
    static String display(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 0x7F) {
                sb.append((char) 0x2421); // DEL picture
            } else if (isControl(c)) {
                sb.append((char) (0x2400 + c)); // ␀ .. ␟
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isMarked(char c, boolean whitespace) {
        return isControl(c) || (whitespace && (c == ' ' || c == '	'));
    }

    /**
     * Adds the control-character (and, if {@code whitespace}, space and tab) classes on top of a line's
     * other styles (e.g. checklist styles).
     */
    static StyleSpans<Collection<String>> overlay(String text, StyleSpans<Collection<String>> base, boolean whitespace) {
        if (!containsControl(text) && !(whitespace && (text.indexOf(' ') >= 0 || text.indexOf('	') >= 0))) {
            return base;
        }
        StyleSpansBuilder<Collection<String>> marks = new StyleSpansBuilder<>();
        int i = 0;
        while (i < text.length()) {
            if (isControl(text.charAt(i))) {
                marks.add(List.of(STYLE_CLASS, PARITY[i % 2]), 1);
                i++;
                continue;
            }
            char c = text.charAt(i);
            int j = i;
            if (whitespace && (c == ' ' || c == '	')) {
                while (j < text.length() && text.charAt(j) == c) {
                    j++;
                }
                marks.add(List.of(c == ' ' ? SPACE_CLASS : TAB_CLASS), j - i);
                i = j;
                continue;
            }
            while (j < text.length() && !isMarked(text.charAt(j), whitespace)) {
                j++;
            }
            marks.add(Collections.emptyList(), j - i);
            i = j;
        }
        return base.overlay(marks.create(), (style, mark) -> {
            if (mark.isEmpty()) {
                return style;
            }
            List<String> merged = new ArrayList<>(style);
            merged.addAll(mark);
            return merged;
        });
    }
}
