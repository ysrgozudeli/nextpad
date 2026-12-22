package com.maislog.nextpad.ui.editor;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * "Show All Characters": the line ending of every visible line, drawn as Notepad++ does, as small dark
 * badges after the last character ({@code CR} {@code LF} for Windows files, {@code LF} for Unix files).
 * Line ends have no character in the editor's paragraphs, so the badges live on an overlay.
 *
 * <p>The overlay is positioned after JavaFX has finished CSS and layout for the frame (a post-layout
 * pulse listener), so it follows zooming, scrolling, resizing and edits without lagging behind.
 */
final class LineEndMarks {

    private final CodeEditor area;
    private final Supplier<List<String>> lineEnding; // e.g. ["CR", "LF"]
    private final Group overlay = new Group();
    private final Runnable onPulse = this::onPulse;
    private boolean enabled;
    /** Redraw on this many coming frames (two: a font change can need a second layout pass). */
    private int dirtyFrames;
    /** Retries left when a visible line is not laid out yet; reset by every real change. */
    private int retries;

    LineEndMarks(CodeEditor area, Supplier<List<String>> lineEnding) {
        this.area = area;
        this.lineEnding = lineEnding;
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
                markDirty();
            }
        });
        area.viewportDirtyEvents().subscribe(e -> markDirty());
        area.richChanges().subscribe(c -> markDirty()); // text and style changes (restyled lines get new nodes)
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
        markDirty();
    }

    /** Something moved: redraw after the next layout. */
    void markDirty() {
        retries = 3;
        dirtyFrames = 2;
        Scene scene = area.getScene();
        if (scene != null) {
            Platform.requestNextPulse();
        }
    }

    private void onPulse() {
        if (dirtyFrames > 0) {
            dirtyFrames--;
            redraw();
        }
    }

    private void redraw() {
        overlay.getChildren().clear();
        if (!enabled) {
            return;
        }
        Font badgeFont = Font.font(area.editorFont().getFamily(), Math.round(area.getFontSize() * 0.75));
        List<String> names = lineEnding.get();
        try {
            int[] range = area.visibleLineRange();
            int lastLine = area.getParagraphs().size() - 1;
            for (int line = range[0]; line <= Math.min(range[1], lastLine - 1); line++) { // the last line has no line end
                Optional<Bounds> parOnScreen = area.getParagraphBoundsOnScreen(line);
                if (parOnScreen.isEmpty()) {
                    continue; // not in view
                }
                Bounds par = area.screenToLocal(parOnScreen.get());
                int length = area.getParagraph(line).length();
                double x;
                // The row the line ends on: with word wrap a line can span several rows, so not the whole paragraph.
                double rowTop = par.getMinY();
                double rowHeight = par.getHeight();
                if (length > 0) {
                    int end = area.getAbsolutePosition(line, length - 1);
                    Optional<Bounds> b = area.getCharacterBoundsOnScreen(end, end + 1);
                    if (b.isEmpty()) {
                        retryLater();
                        continue;
                    }
                    Bounds last = area.screenToLocal(b.get());
                    x = last.getMaxX();
                    rowTop = last.getMinY();
                    rowHeight = last.getHeight();
                } else {
                    x = par.getMinX() + area.gutterWidth();
                }
                HBox badges = new HBox(1);
                for (String name : names) {
                    Label badge = new Label(name);
                    badge.getStyleClass().add("eol-badge");
                    badge.setFont(badgeFont);
                    badges.getChildren().add(badge);
                }
                overlay.getChildren().add(badges);
                badges.applyCss();
                badges.autosize();
                badges.relocate(x + 2, rowTop + (rowHeight - badges.getHeight()) / 2);
            }
        } catch (RuntimeException ignored) {
            retryLater(); // viewport is mid-layout
        }
    }

    private void retryLater() {
        if (retries > 0) {
            retries--;
            dirtyFrames = Math.max(dirtyFrames, 1);
            Platform.requestNextPulse();
        }
    }
}
