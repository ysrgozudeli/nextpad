package com.maislog.nextpad.ui.drawing;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;

/**
 * Small vector icons (20x20) for the drawing toolbar, in the spirit of Paint / Office.
 */
final class DrawingIcons {

    private static final Color INK = Color.web("#333333");
    private static final double SIZE = 20;

    private DrawingIcons() {
    }

    static Node forTool(DrawingPane.Tool tool) {
        return switch (tool) {
            case SELECT -> icon(path("M5 2 L5 17 L8.8 13.4 L11.4 19 L13.8 17.9 L11.2 12.4 L16.4 12.4 Z", Color.WHITE, 1.4));
            case PEN -> icon(
                    path("M3.5 16.5 L4.6 12.6 L14.2 3 L17 5.8 L7.4 15.4 Z", Color.web("#f5c242"), 1.3),
                    path("M3.5 16.5 L4.6 12.6 L7.4 15.4 Z", Color.web("#f2d9b3"), 1.0),
                    path("M3.5 16.5 L4 14.7 L5.3 16 Z", INK, 0.8),
                    path("M12.4 4.8 L15.2 7.6", null, 1.3));
            case LINE -> icon(line(3.5, 16.5, 16.5, 3.5, 2));
            case ARROW -> icon(line(3.5, 16.5, 13.5, 6.5, 2),
                    path("M17 3 L9.6 5.2 L14.8 10.4 Z", INK, 1.0));
            case RECTANGLE -> icon(rect(3, 5, 14, 10));
            case ELLIPSE -> icon(path("M10 4.5 C14.4 4.5 17.5 6.9 17.5 10 C17.5 13.1 14.4 15.5 10 15.5 "
                    + "C5.6 15.5 2.5 13.1 2.5 10 C2.5 6.9 5.6 4.5 10 4.5 Z", null, 1.6));
            case TEXT -> {
                Text a = new Text(4.5, 16.5, "A");
                a.setFont(Font.font("Georgia", FontWeight.BOLD, 17));
                a.setFill(INK);
                yield icon(a);
            }
            case ERASER -> icon(
                    path("M2.5 12 L10.5 4 L17.5 11 L9.5 19 Z", Color.WHITE, 1.3),
                    path("M2.5 12 L6.5 8 L13.5 15 L9.5 19 Z", Color.web("#f08aa4"), 1.3),
                    line(9.5, 19, 18, 19, 1.3));
        };
    }

    /** Paint bucket whose paint shows the current fill colour. */
    static Node fill(Color paint) {
        return icon(
                path("M3 10 L9.5 3.5 L16 10 L9.5 16.5 Z", Color.WHITE, 1.4),
                path("M3 10 L16 10 L9.5 16.5 Z", paint, 1.4),
                path("M17.5 12 C17.5 12 19.5 15 19.5 16.2 C19.5 17.3 18.6 18 17.5 18 "
                        + "C16.4 18 15.5 17.3 15.5 16.2 C15.5 15 17.5 12 17.5 12 Z", paint, 0.8));
    }

    /** A large and a small "A": "font size". */
    static Node fontSize() {
        Text big = new Text(1, 16, "A");
        big.setFont(Font.font("Georgia", FontWeight.BOLD, 16));
        big.setFill(INK);
        Text small = new Text(12.5, 16, "A");
        small.setFont(Font.font("Georgia", FontWeight.BOLD, 10));
        small.setFill(INK);
        return icon(big, small);
    }

    static Node undo() {
        return icon(path("M7.5 4 L3.5 8 L7.5 12", null, 1.7),
                path("M3.5 8 L12 8 C14.8 8 17 10.2 17 13 C17 15.8 14.8 18 12 18 L8 18", null, 1.7));
    }

    static Node redo() {
        return icon(path("M12.5 4 L16.5 8 L12.5 12", null, 1.7),
                path("M16.5 8 L8 8 C5.2 8 3 10.2 3 13 C3 15.8 5.2 18 8 18 L12 18", null, 1.7));
    }

    /** Waste bin: "clear drawing". */
    static Node clear() {
        return icon(line(3, 5, 17, 5, 1.5),
                path("M8 5 L8 3 L12 3 L12 5", null, 1.4),
                path("M5 5 L6 18 L14 18 L15 5", null, 1.5),
                line(8.5, 8, 8.5, 15, 1.2),
                line(11.5, 8, 11.5, 15, 1.2));
    }

    /** Picture with a mountain and sun, plus a small "+": "insert image". */
    static Node insertImage() {
        return icon(rect(1.5, 3.5, 14, 11),
                path("M2.3 13.5 L6.5 8.8 L9.2 11.5 L11.2 9.5 L14.8 13.5", null, 1.3),
                path("M12 6.5 m-1.4 0 a1.4 1.4 0 1 0 2.8 0 a1.4 1.4 0 1 0 -2.8 0", Color.web("#f5c242"), 0.9),
                path("M16.5 13 L16.5 19 M13.5 16 L19.5 16", null, 1.7));
    }

    /** Outline square behind, filled square in front: "bring to front". */
    static Node bringToFront() {
        Rectangle back = rect(2, 2, 10, 10);
        Rectangle front = rect(8, 8, 10, 10);
        front.setFill(Color.web("#4a90d9"));
        return icon(back, front);
    }

    /** Filled square behind, outline square in front: "send to back". */
    static Node sendToBack() {
        Rectangle back = rect(2, 2, 10, 10);
        back.setFill(Color.web("#4a90d9"));
        Rectangle front = rect(8, 8, 10, 10);
        front.setFill(Color.WHITE);
        return icon(back, front);
    }

    /** Two shapes inside a dashed frame: "group". */
    static Node group() {
        Rectangle frame = rect(1.5, 1.5, 17, 17);
        frame.getStrokeDashArray().addAll(2.5, 2.0);
        frame.setStrokeWidth(1.1);
        Rectangle a = rect(4.5, 4.5, 6, 6);
        a.setFill(Color.web("#4a90d9"));
        SVGPath b = path("M13 9.5 m-3 0 a3 3 0 1 0 6 0 a3 3 0 1 0 -6 0", Color.web("#f5c242"), 1.3);
        b.setTranslateY(3.5);
        return icon(frame, a, b);
    }

    /** Two shapes with separate dashed corners: "ungroup". */
    static Node ungroup() {
        Rectangle a = rect(2, 2, 7, 7);
        a.setFill(Color.web("#4a90d9"));
        SVGPath b = path("M14.5 14.5 m-3.5 0 a3.5 3.5 0 1 0 7 0 a3.5 3.5 0 1 0 -7 0", Color.web("#f5c242"), 1.3);
        SVGPath corners = path("M1 12 L1 19 L8 19 M12 1 L19 1 L19 8", null, 1.1);
        corners.getStrokeDashArray().addAll(2.0, 1.6);
        return icon(a, b, corners);
    }

    /** Arrow leaving a tray: the common "export" symbol. */
    static Node export() {
        return icon(path("M3 12 L3 17.5 L17 17.5 L17 12", null, 1.6),
                line(10, 13.5, 10, 3, 1.6),
                path("M6 7 L10 3 L14 7", null, 1.6));
    }

    /** A horizontal stroke of the given thickness, for the line-width picker. */
    static Node lineWidth(double width) {
        Line l = line(2, 10, 26, 10, Math.min(width, 14));
        Rectangle bounds = new Rectangle(28, SIZE, Color.TRANSPARENT);
        return new Group(bounds, l);
    }

    // ------------------------------------------------------------------ helpers

    private static Node icon(Node... parts) {
        Rectangle bounds = new Rectangle(SIZE, SIZE, Color.TRANSPARENT); // fixed size for alignment
        Group group = new Group(bounds);
        group.getChildren().addAll(parts);
        return group;
    }

    private static SVGPath path(String content, Color fill, double strokeWidth) {
        SVGPath p = new SVGPath();
        p.setContent(content);
        p.setFill(fill == null ? Color.TRANSPARENT : fill);
        p.setStroke(INK);
        p.setStrokeWidth(strokeWidth);
        p.setStrokeLineJoin(StrokeLineJoin.ROUND);
        p.setStrokeLineCap(StrokeLineCap.ROUND);
        return p;
    }

    private static Line line(double x1, double y1, double x2, double y2, double width) {
        Line l = new Line(x1, y1, x2, y2);
        l.setStroke(INK);
        l.setStrokeWidth(width);
        l.setStrokeLineCap(StrokeLineCap.ROUND);
        return l;
    }

    private static Rectangle rect(double x, double y, double w, double h) {
        Rectangle r = new Rectangle(x, y, w, h);
        r.setFill(Color.TRANSPARENT);
        r.setStroke(INK);
        r.setStrokeWidth(1.6);
        r.setArcWidth(1.5);
        r.setArcHeight(1.5);
        return r;
    }
}
