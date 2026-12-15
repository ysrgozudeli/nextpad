package com.maislog.nextpad.core.drawing;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The vector model of a drawing tab and its file format ({@code .npdraw}, JSON).
 * Shapes stay editable after saving and reopening.
 *
 * <p>"Node" shapes (boxes, databases, queues...) can carry a label and can be connected:
 * an ARROW whose {@code fromId}/{@code toId} name a node is drawn from/to that node and
 * follows it when it moves.
 */
public final class DrawingData {

    public static final String FILE_EXTENSION = "npdraw";
    private static final String FORMAT = "nextpad-drawing";
    private static final int VERSION = 1;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private DrawingData() {
    }

    public enum ShapeType {
        PEN, LINE, ARROW, RECTANGLE, ELLIPSE, TEXT,
        /** A picture; {@code image} holds it as a data URL (data:image/png;base64,...). */
        IMAGE,
        /** System-design components. */
        SERVICE, DATABASE, QUEUE, CLOUD, ACTOR,
        UI, MOBILE, GATEWAY, LOAD_BALANCER, BACKEND, CACHE, STORAGE;

        /** Nodes have a label and can be connected by arrows. */
        public boolean isNode() {
            return this == RECTANGLE || this == ELLIPSE || isComponent();
        }

        /** The system-design components (service, database, ...). */
        public boolean isComponent() {
            return switch (this) {
                case SERVICE, DATABASE, QUEUE, CLOUD, ACTOR, UI, MOBILE, GATEWAY, LOAD_BALANCER, BACKEND, CACHE, STORAGE -> true;
                default -> false;
            };
        }

        /** Round nodes: arrows end on their curve rather than on their box. */
        public boolean isRound() {
            return this == ELLIPSE || this == LOAD_BALANCER;
        }
    }

    public record Point(double x, double y) {
        public Point translate(double dx, double dy) {
            return new Point(x + dx, y + dy);
        }
    }

    /**
     * One shape. Nodes, LINE and ARROW use two points (start/end corners), PEN a polyline,
     * TEXT a single anchor point (top-left) plus {@code text}/{@code fontSize}.
     * {@code color} is the outline/text colour; a filled shape is painted with {@code fillColor}
     * (or {@code color} when no fill colour is set, as in older files) and keeps its outline.
     * IMAGE uses two corner points and stores the picture in {@code image} as a data URL.
     * {@code label} is the text inside a node or on an arrow; {@code fromId}/{@code toId}
     * attach an arrow to nodes (its stored points are then only a fallback).
     * Shapes sharing a {@code groupId} are selected and moved together.
     */
    public record Shape(String id, ShapeType type, String color, double strokeWidth, boolean filled,
                        String fillColor, List<Point> points, String text, double fontSize,
                        String image, String label, String fromId, String toId, String groupId) {

        public Shape {
            points = points == null ? List.of() : List.copyOf(points);
        }

        /** A shape with a fresh id and no label/connections. */
        public static Shape of(ShapeType type, String color, double strokeWidth, boolean filled,
                               List<Point> points, String text, double fontSize) {
            return new Shape(newId(), type, color, strokeWidth, filled, null, points, text, fontSize, null, null, null, null, null);
        }

        /** An image shape spanning the two corner points. */
        public static Shape image(String dataUrl, Point topLeft, Point bottomRight) {
            return new Shape(newId(), ShapeType.IMAGE, "#000000", 0, false, null, List.of(topLeft, bottomRight),
                    null, 0, dataUrl, null, null, null, null);
        }

        /** The colour used to fill the shape. */
        @JsonIgnore
        public String effectiveFillColor() {
            return fillColor != null ? fillColor : color;
        }

        /** Same shape with a new style (outline colour, width, fill, font size). */
        public Shape withStyle(String newColor, double newStrokeWidth, boolean newFilled, String newFillColor,
                               double newFontSize) {
            return new Shape(id, type, newColor, newStrokeWidth, newFilled, newFillColor, points, text, newFontSize,
                    image, label, fromId, toId, groupId);
        }

        public Shape translate(double dx, double dy) {
            List<Point> moved = new ArrayList<>(points.size());
            for (Point p : points) {
                moved.add(p.translate(dx, dy));
            }
            return withPoints(moved);
        }

        public Shape withPoints(List<Point> newPoints) {
            return new Shape(id, type, color, strokeWidth, filled, fillColor, newPoints, text, fontSize, image, label, fromId, toId, groupId);
        }

        public Shape withLabel(String newLabel) {
            String value = newLabel == null || newLabel.isBlank() ? null : newLabel;
            return new Shape(id, type, color, strokeWidth, filled, fillColor, points, text, fontSize, image, value, fromId, toId, groupId);
        }

        public Shape withText(String newText) {
            return new Shape(id, type, color, strokeWidth, filled, fillColor, points, newText, fontSize, image, label, fromId, toId, groupId);
        }

        public Shape withId(String newId) {
            return new Shape(newId, type, color, strokeWidth, filled, fillColor, points, text, fontSize, image, label, fromId, toId, groupId);
        }

        public Shape withConnections(String newFromId, String newToId) {
            return new Shape(id, type, color, strokeWidth, filled, fillColor, points, text, fontSize, image, label, newFromId, newToId, groupId);
        }

        public Shape withGroup(String newGroupId) {
            return new Shape(id, type, color, strokeWidth, filled, fillColor, points, text, fontSize,
                    image, label, fromId, toId, newGroupId);
        }

        @JsonIgnore
        public boolean isNode() {
            return type.isNode();
        }

        @JsonIgnore
        public boolean isConnectedTo(String nodeId) {
            return nodeId != null && (nodeId.equals(fromId) || nodeId.equals(toId));
        }
    }

    private record FileContent(String format, int version, List<Shape> shapes) {
    }

    public static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** Serializes shapes to the .npdraw JSON format. */
    public static String toJson(List<Shape> shapes) {
        try {
            return MAPPER.writeValueAsString(new FileContent(FORMAT, VERSION, shapes));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize drawing", e);
        }
    }

    /**
     * Parses .npdraw JSON. Blank text is an empty drawing. Shapes without an id get one.
     *
     * @throws IllegalArgumentException if the text is not a NextPad drawing
     */
    public static List<Shape> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        FileContent content;
        try {
            content = MAPPER.readValue(json, FileContent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Not a valid NextPad drawing: " + e.getOriginalMessage(), e);
        }
        if (!FORMAT.equals(content.format())) {
            throw new IllegalArgumentException("Not a NextPad drawing (format is '" + content.format() + "').");
        }
        if (content.version() > VERSION) {
            throw new IllegalArgumentException("This drawing was made by a newer NextPad (format version " + content.version() + ").");
        }
        if (content.shapes() == null) {
            return List.of();
        }
        List<Shape> shapes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Shape s : content.shapes()) {
            if (s == null || s.type() == null) {
                continue;
            }
            if (s.id() == null || !seen.add(s.id())) {
                s = s.withId(newId());
                seen.add(s.id());
            }
            shapes.add(s);
        }
        return List.copyOf(shapes);
    }

    /** Whether a file name has the drawing extension. */
    public static boolean isDrawingFile(String fileName) {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith("." + FILE_EXTENSION);
    }
}
