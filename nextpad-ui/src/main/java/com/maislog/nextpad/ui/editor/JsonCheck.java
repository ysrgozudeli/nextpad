package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.syntax.JsonSyntax;
import javafx.animation.PauseTransition;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import org.fxmisc.richtext.event.MouseOverTextEvent;
import org.fxmisc.richtext.model.TwoDimensional;

/**
 * Checks JSON tabs a moment after typing stops and marks the first error in the text (red wavy line, the exact
 * character highlighted; hovering it tells why). No popups: the text stays the user's to fix.
 */
final class JsonCheck {

    /** Bigger texts are not checked while typing (Format JSON still reports their errors). */
    private static final int MAX_LENGTH = 5 * 1024 * 1024;

    private final CodeEditor area;
    private final TaskList styles;
    private final PauseTransition pause = new PauseTransition(Duration.millis(500));
    private final Tooltip tip = new Tooltip();
    private String message;

    JsonCheck(CodeEditor area, TaskList styles) {
        this.area = area;
        this.styles = styles;
        pause.setOnFinished(e -> check());
        area.plainTextChanges().subscribe(c -> pause.playFromStart());

        tip.setStyle("-fx-font-size: 12px; -fx-background-color: #b42318; -fx-text-fill: white;");
        area.setMouseOverTextDelay(java.time.Duration.ofMillis(300));
        area.addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_BEGIN, e -> {
            int line = area.offsetToPosition(e.getCharacterIndex(), TwoDimensional.Bias.Forward).getMajor();
            if (message != null && line == styles.errorLine()) {
                tip.setText(message);
                tip.show(area, e.getScreenPosition().getX() + 8, e.getScreenPosition().getY() + 14);
            }
        });
        area.addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_END, e -> tip.hide());
    }

    private void check() {
        if (!area.isJsonSyntax() || area.getLength() > MAX_LENGTH || area.getText().isBlank()) {
            clear();
            return;
        }
        try {
            JsonSyntax.validate(area.getText());
            clear();
        } catch (JsonSyntax.Invalid e) {
            show(e.line - 1, e.column - 1, e.getMessage());
        }
    }

    /** Marks an error at a 0-based line and column. */
    void show(int line, int column, String why) {
        int last = area.getParagraphs().size() - 1;
        line = Math.max(0, Math.min(line, last));
        message = "Line " + (line + 1) + ", column " + (column + 1) + ": " + why;
        styles.setError(line, column);
    }

    void clear() {
        message = null;
        tip.hide();
        styles.setError(-1, -1);
    }

    /** The current error, or null. */
    String message() {
        return message;
    }
}
