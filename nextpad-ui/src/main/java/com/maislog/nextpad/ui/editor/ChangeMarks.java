package com.maislog.nextpad.ui.editor;

import com.maislog.nextpad.core.document.Document;
import com.maislog.nextpad.core.document.LineDiff;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.List;
import java.util.Optional;

/**
 * Marks changed lines with a stripe at the left edge of the line numbers, the way Notepad++ does:
 * orange for lines changed since the last save, green for lines changed and saved in this session.
 *
 * <p>"Unsaved" is measured against {@link Document#getBaseline()}, the text as last saved or opened, and
 * "saved" against {@link Document#getOriginalBaseline()}, the text as opened, not against the previous
 * keystroke. So undoing back to the saved text clears the orange marks, and saving turns them green.
 * Lines that were only removed have nowhere to be marked.
 *
 * <p>The stripes live on an overlay positioned after JavaFX has finished layout for the frame (a
 * post-layout pulse listener, as {@link LineEndMarks} does), so they follow scrolling, zooming, word
 * wrap and resizing without lagging behind, and only the lines in view are drawn. Contiguous changed
 * lines are merged into one stripe.
 */
final class ChangeMarks {

    /** Width of the stripe in pixels. It sits in the line numbers' left padding, so nothing moves. */
    private static final double WIDTH = 3;
    /** Changed since the last save. */
    private static final Color UNSAVED = Color.web("#f0883e");
    /** Changed and saved in this session. */
    private static final Color SAVED = Color.web("#3fb950");
    /**
     * Texts up to this size are compared on every change, so the stripes never sit on the wrong lines
     * (right after Enter, say); bigger ones wait for typing to pause, as comparing them costs more.
     */
    private static final int IMMEDIATE_CHARS = 256 * 1024;
    /** How long typing must pause before a big text is compared with the baseline again. */
    private static final Duration DEBOUNCE = Duration.millis(300);

    private final CodeEditor area;
    private final Group overlay = new Group();
    private final Runnable onPulse = this::onPulse;
    private final PauseTransition pause = new PauseTransition(DEBOUNCE);

    private boolean enabled;
    private List<LineDiff.Range> unsaved = List.of();
    private List<LineDiff.Range> saved = List.of();
    /** Redraw on this many coming frames. */
    private int dirtyFrames;
    /** Retries left when a visible line is not laid out yet; reset by every real change. */
    private int retries;

    ChangeMarks(CodeEditor area) {
        this.area = area;
        overlay.setManaged(false);
        overlay.setMouseTransparent(true);
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(area.widthProperty());
        clip.heightProperty().bind(area.heightProperty());
        overlay.setClip(clip);
        area.addOverlay(overlay);

        area.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.removePostLayoutPulseListener(onPulse);
            }
            if (newScene != null) {
                newScene.addPostLayoutPulseListener(onPulse);
                refresh();
            }
        });
        area.viewportDirtyEvents().subscribe(e -> markDirty());
        pause.setOnFinished(e -> refresh());
        area.plainTextChanges().subscribe(c -> {
            if (area.getLength() <= IMMEDIATE_CHARS) {
                pause.stop();
                refresh();
            } else {
                pause.playFromStart();
            }
        });
    }

    void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }
        this.enabled = enabled;
        refresh();
    }

    boolean isEnabled() {
        return enabled;
    }

    /** Compares the text with the baselines again and redraws (after opening, saving or binding a tab). */
    void refresh() {
        recompute();
        markDirty();
    }

    private void recompute() {
        Document document = area.getDocumentModel();
        String baseline = document == null ? null : document.getBaseline();
        if (!enabled || baseline == null) {
            unsaved = List.of();
            saved = List.of();
            return;
        }
        String text = area.getText();
        unsaved = LineDiff.changedRanges(baseline, text);
        String original = document.getOriginalBaseline();
        saved = original == null || original == baseline // not saved since it was opened
                ? List.of()
                : LineDiff.subtract(LineDiff.changedRanges(original, text), unsaved);
    }

    /** Something moved: redraw after the next layout. */
    private void markDirty() {
        retries = 3;
        dirtyFrames = 2;
        if (area.getScene() != null) {
            Platform.requestNextPulse();
        }
    }

    private void onPulse() {
        if (dirtyFrames > 0) {
            dirtyFrames--;
            redraw();
        } else if (hasMarks() && !geometry().equals(drawnAt)) {
            // The layout settled after the last redraw without a viewport event (a tab restored before its
            // window got its final size, say): the stripes would sit on the wrong lines, so draw them again.
            redraw();
        }
    }

    private boolean hasMarks() {
        return enabled && !(unsaved.isEmpty() && saved.isEmpty());
    }

    /** Where the lines are: the first line in view, its top and the editor's size. Cheap; one line measured. */
    private String geometry() {
        try {
            int first = area.visibleLineRange()[0];
            double top = area.getParagraphBoundsOnScreen(first)
                    .map(b -> area.screenToLocal(b).getMinY()).orElse(Double.NaN);
            return first + "@" + Math.round(top) + "/" + Math.round(area.getWidth()) + "x" + Math.round(area.getHeight());
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** {@link #geometry()} at the last complete redraw. */
    private String drawnAt = "";

    private void redraw() {
        overlay.getChildren().clear();
        drawnAt = "";
        if (!hasMarks()) {
            return;
        }
        int retriesBefore = retries;
        try {
            int[] view = area.visibleLineRange();
            int last = area.getParagraphs().size() - 1;
            for (LineDiff.Range range : saved) {
                drawRun(range, view, last, SAVED);
            }
            for (LineDiff.Range range : unsaved) {
                drawRun(range, view, last, UNSAVED);
            }
            if (retries == retriesBefore) {
                drawnAt = geometry(); // every line in view was placed
            }
        } catch (RuntimeException ignored) {
            retryLater(); // viewport is mid-layout
        }
    }

    /** Draws the changed lines of one range that are in view, merging the ones that sit next to each other. */
    private void drawRun(LineDiff.Range range, int[] view, int last, Color color) {
        int from = Math.max(range.start(), view[0]);
        int to = Math.min(range.end() - 1, Math.min(view[1], last));
        double top = 0;
        double height = 0;
        boolean open = false;
        for (int line = from; line <= to; line++) {
            Optional<Bounds> onScreen = area.getParagraphBoundsOnScreen(line);
            if (onScreen.isEmpty()) {
                retryLater();
                continue; // not in view
            }
            Bounds par = area.screenToLocal(onScreen.get());
            if (open && Math.abs(par.getMinY() - (top + height)) < 0.5) {
                height += par.getHeight(); // the same stripe, one line further down
            } else {
                if (open) {
                    addStripe(top, height, color);
                }
                top = par.getMinY();
                height = par.getHeight();
                open = true;
            }
        }
        if (open) {
            addStripe(top, height, color);
        }
    }

    private void addStripe(double top, double height, Color color) {
        Rectangle stripe = new Rectangle(WIDTH, Math.max(1, height));
        stripe.setLayoutX(0);
        stripe.setLayoutY(top);
        stripe.setFill(color);
        overlay.getChildren().add(stripe);
    }

    private void retryLater() {
        if (retries > 0) {
            retries--;
            dirtyFrames = Math.max(dirtyFrames, 1);
            Platform.requestNextPulse();
        }
    }
}
