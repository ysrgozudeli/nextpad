package com.maislog.nextpad.ui.search;

import com.maislog.nextpad.ui.editor.CodeEditor;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Find / replace bar for the active text tab, in the style of VS Code and Notepad++.
 *
 * <p>Ctrl+F opens it (prefilled with the selection), typing searches as you type, Enter / Shift+Enter
 * (or F3 / Shift+F3) go to the next / previous match, Esc closes it. Ctrl+H shows the replace row;
 * Replace All is a single undo step. Options: match case, whole word, regular expression.
 */
public class FindBar extends VBox {

    private final Supplier<CodeEditor> editorSupplier;
    private final TextField findField = new TextField();
    private final TextField replaceField = new TextField();
    private final ToggleButton matchCase = option("Aa", "Match case");
    private final ToggleButton wholeWord = option("ab", "Match whole word");
    private final ToggleButton regex = option(".*", "Use regular expression");
    private final Label counter = new Label();
    private final HBox replaceRow;

    public FindBar(Supplier<CodeEditor> editorSupplier) {
        this.editorSupplier = editorSupplier;
        setStyle("-fx-background-color: #f7f7f7; -fx-border-color: #d0d0d0; -fx-border-width: 0 0 1 0;");
        setPadding(new Insets(5, 8, 5, 8));
        setSpacing(4);

        findField.setPromptText("Find");
        findField.setPrefColumnCount(28);
        replaceField.setPromptText("Replace");
        replaceField.setPrefColumnCount(28);
        counter.setMinWidth(90);
        counter.setStyle("-fx-text-fill: #666666;");

        Button previous = smallButton("↑", "Previous match (Shift+Enter, Shift+F3)", () -> find(false));
        Button next = smallButton("↓", "Next match (Enter, F3)", () -> find(true));
        Button close = smallButton("✕", "Close (Esc)", this::close);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox findRow = new HBox(4, findField, matchCase, wholeWord, regex, counter, previous, next, spacer, close);
        findRow.setAlignment(Pos.CENTER_LEFT);

        Button replaceOne = new Button("Replace");
        replaceOne.setTooltip(new Tooltip("Replace this match (Enter in the replace field)"));
        replaceOne.setOnAction(e -> replace());
        Button replaceAll = new Button("Replace All");
        replaceAll.setTooltip(new Tooltip("Replace every match (one undo step)"));
        replaceAll.setOnAction(e -> replaceAll());
        replaceRow = new HBox(4, replaceField, replaceOne, replaceAll);
        replaceRow.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(findRow, replaceRow);

        // Search as you type, starting at the current selection so the match grows with the text.
        findField.textProperty().addListener((obs, old, now) -> searchFromSelectionStart());
        for (ToggleButton option : List.of(matchCase, wholeWord, regex)) {
            option.selectedProperty().addListener((obs, old, now) -> searchFromSelectionStart());
        }

        findField.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                find(!e.isShiftDown());
                e.consume();
            }
        });
        replaceField.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                replace();
                e.consume();
            }
        });
        addEventHandler(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                close();
                e.consume();
            } else if (e.getCode() == KeyCode.F3) {
                find(!e.isShiftDown());
                e.consume();
            }
        });

        setVisible(false);
        setManaged(false);
    }

    /** Shows the bar, prefilled with the selected text, with or without the replace row. */
    public void open(boolean withReplace) {
        CodeEditor editor = editorSupplier.get();
        if (editor == null) {
            return;
        }
        String selected = editor.getSelectedText();
        if (!selected.isEmpty() && !selected.contains("\n")) {
            findField.setText(regex.isSelected() ? Pattern.quote(selected) : selected);
        }
        replaceRow.setVisible(withReplace);
        replaceRow.setManaged(withReplace);
        setVisible(true);
        setManaged(true);
        findField.requestFocus();
        findField.selectAll();
        updateCounter(editor);
    }

    public void close() {
        setVisible(false);
        setManaged(false);
        CodeEditor editor = editorSupplier.get();
        if (editor != null) {
            editor.requestFocus();
        }
    }

    public boolean isOpen() {
        return isVisible();
    }

    /** Goes to the next (or previous) match after the current selection, wrapping around. */
    public void find(boolean forward) {
        CodeEditor editor = editorSupplier.get();
        List<int[]> matches = matches(editor);
        if (editor == null || matches.isEmpty()) {
            updateCounter(editor);
            return;
        }
        int selStart = editor.getSelection().getStart();
        int selEnd = editor.getSelection().getEnd();
        int[] target = null;
        if (forward) {
            for (int[] m : matches) {
                if (m[0] >= selEnd && !(m[0] == selStart && m[1] == selEnd)) {
                    target = m;
                    break;
                }
            }
            if (target == null) {
                target = matches.get(0); // wrap to the top
            }
        } else {
            for (int i = matches.size() - 1; i >= 0; i--) {
                if (matches.get(i)[1] <= selStart && !(matches.get(i)[0] == selStart && matches.get(i)[1] == selEnd)) {
                    target = matches.get(i);
                    break;
                }
            }
            if (target == null) {
                target = matches.get(matches.size() - 1); // wrap to the bottom
            }
        }
        select(editor, target);
    }

    private void searchFromSelectionStart() {
        CodeEditor editor = editorSupplier.get();
        List<int[]> matches = matches(editor);
        if (editor == null || matches.isEmpty()) {
            updateCounter(editor);
            return;
        }
        int from = editor.getSelection().getStart();
        int[] target = matches.get(0);
        for (int[] m : matches) {
            if (m[0] >= from) {
                target = m;
                break;
            }
        }
        select(editor, target);
    }

    private void select(CodeEditor editor, int[] match) {
        editor.selectRange(match[0], match[1]);
        editor.requestFollowCaret();
        updateCounter(editor);
    }

    /** Replaces the selected match, then moves to the next one. */
    public void replace() {
        CodeEditor editor = editorSupplier.get();
        Pattern pattern = pattern();
        if (editor == null || pattern == null) {
            return;
        }
        int start = editor.getSelection().getStart();
        int end = editor.getSelection().getEnd();
        boolean selectionIsMatch = matches(editor).stream().anyMatch(m -> m[0] == start && m[1] == end);
        if (selectionIsMatch) {
            String selected = editor.getSelectedText();
            Matcher m = pattern.matcher(selected);
            String replacement = m.matches() ? m.replaceFirst(replacementText()) : replaceField.getText();
            editor.replaceSelection(replacement);
        }
        find(true);
    }

    /** Replaces every match as one change (one undo step). */
    public void replaceAll() {
        CodeEditor editor = editorSupplier.get();
        Pattern pattern = pattern();
        if (editor == null || pattern == null) {
            return;
        }
        String text = editor.getText();
        Matcher m = pattern.matcher(text);
        int count = 0;
        int first = -1;
        int last = -1;
        StringBuilder replaced = new StringBuilder();
        while (m.find()) {
            if (m.end() == m.start()) {
                continue; // skip empty matches (e.g. "x*")
            }
            if (first < 0) {
                first = m.start();
            }
            count++;
            last = m.end();
        }
        if (count == 0) {
            updateCounter(editor);
            return;
        }
        // Rebuild only the region from the first to the last match.
        Matcher region = pattern.matcher(text).region(first, last);
        StringBuffer sb = new StringBuffer();
        while (region.find()) {
            if (region.end() > region.start()) {
                region.appendReplacement(sb, replacementText());
            }
        }
        region.appendTail(sb);
        replaced.append(sb, first, sb.length() - (text.length() - last));
        editor.replaceText(first, last, replaced.toString());
        counter.setText("Replaced " + count);
        counter.setStyle("-fx-text-fill: #2e7d32;");
    }

    private String replacementText() {
        return regex.isSelected() ? replaceField.getText() : Matcher.quoteReplacement(replaceField.getText());
    }

    /** The search pattern, or null if the field is empty or the regex is invalid. */
    private Pattern pattern() {
        String text = findField.getText();
        if (text == null || text.isEmpty()) {
            return null;
        }
        String source = regex.isSelected() ? text : Pattern.quote(text);
        if (wholeWord.isSelected()) {
            source = "\\b" + source + "\\b";
        }
        int flags = matchCase.isSelected() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try {
            Pattern p = Pattern.compile(source, flags | Pattern.MULTILINE);
            findField.setStyle("");
            return p;
        } catch (PatternSyntaxException e) {
            findField.setStyle("-fx-border-color: #d32f2f;");
            return null;
        }
    }

    private List<int[]> matches(CodeEditor editor) {
        List<int[]> result = new ArrayList<>();
        Pattern pattern = pattern();
        if (editor == null || pattern == null) {
            return result;
        }
        Matcher m = pattern.matcher(editor.getText());
        while (m.find() && result.size() < 100_000) {
            if (m.end() > m.start()) {
                result.add(new int[]{m.start(), m.end()});
            }
        }
        return result;
    }

    private void updateCounter(CodeEditor editor) {
        String text = findField.getText();
        if (text == null || text.isEmpty()) {
            counter.setText("");
            return;
        }
        if (pattern() == null) {
            counter.setText("Invalid regex");
            counter.setStyle("-fx-text-fill: #d32f2f;");
            return;
        }
        List<int[]> matches = matches(editor);
        if (matches.isEmpty()) {
            counter.setText("No results");
            counter.setStyle("-fx-text-fill: #d32f2f;");
            return;
        }
        int start = editor.getSelection().getStart();
        int end = editor.getSelection().getEnd();
        int current = 0;
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i)[0] == start && matches.get(i)[1] == end) {
                current = i + 1;
                break;
            }
        }
        counter.setText(current > 0 ? current + " of " + matches.size() : matches.size() + " results");
        counter.setStyle("-fx-text-fill: #666666;");
    }

    private static ToggleButton option(String text, String tooltip) {
        ToggleButton button = new ToggleButton(text);
        button.setTooltip(new Tooltip(tooltip));
        button.setFocusTraversable(false);
        button.setStyle("-fx-font-family: Consolas; -fx-padding: 2 6 2 6;");
        return button;
    }

    private static Button smallButton(String text, String tooltip, Runnable action) {
        Button button = new Button(text);
        button.setTooltip(new Tooltip(tooltip));
        button.setFocusTraversable(false);
        button.setStyle("-fx-padding: 2 8 2 8;");
        button.setOnAction(e -> action.run());
        return button;
    }
}
