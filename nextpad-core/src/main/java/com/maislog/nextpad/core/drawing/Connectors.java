package com.maislog.nextpad.core.drawing;

import com.maislog.nextpad.core.drawing.DrawingData.Point;
import com.maislog.nextpad.core.drawing.DrawingData.Shape;
import com.maislog.nextpad.core.drawing.DrawingData.ShapeType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arrows attached to nodes ({@code fromId}/{@code toId}). An attached end is drawn on the node's
 * outline, on the straight line between the two ends, so the arrow follows the node when it moves.
 * The arrow's stored points are kept in sync ({@link #sync}) and are used when a node goes away.
 */
public final class Connectors {

    /** Space between a node's outline and the arrow's end. */
    static final double GAP = 3;

    private Connectors() {
    }

    public static Map<String, Shape> byId(List<Shape> shapes) {
        Map<String, Shape> map = new HashMap<>();
        for (Shape s : shapes) {
            map.put(s.id(), s);
        }
        return map;
    }

    /** The arrow as it is drawn: attached ends moved onto their nodes. Other shapes are returned as they are. */
    public static Shape resolve(Map<String, Shape> byId, Shape arrow) {
        if (arrow.type() != ShapeType.ARROW || (arrow.fromId() == null && arrow.toId() == null)
                || arrow.points().size() < 2) {
            return arrow;
        }
        Shape from = node(byId, arrow.fromId());
        Shape to = node(byId, arrow.toId());
        if (from == null && to == null) {
            return arrow;
        }
        if (from != null && from == to) {
            return arrow; // both ends on one node: nothing sensible to draw, keep the stored line
        }
        Point a = from != null ? center(from) : arrow.points().get(0);
        Point b = to != null ? center(to) : arrow.points().get(1);
        Point start = from != null ? outlinePoint(from, b) : a;
        Point end = to != null ? outlinePoint(to, a) : b;
        return arrow.withPoints(List.of(start, end));
    }

    /**
     * Updates the stored points of attached arrows to where they are drawn, and drops connections
     * to nodes that no longer exist (the arrow then stays where it was).
     */
    public static List<Shape> sync(List<Shape> shapes) {
        Map<String, Shape> byId = byId(shapes);
        List<Shape> result = new ArrayList<>(shapes.size());
        for (Shape s : shapes) {
            if (s.type() == ShapeType.ARROW && (s.fromId() != null || s.toId() != null)) {
                String fromId = node(byId, s.fromId()) != null ? s.fromId() : null;
                String toId = node(byId, s.toId()) != null ? s.toId() : null;
                s = resolve(byId, s).withConnections(fromId, toId);
            }
            result.add(s);
        }
        return result;
    }

    /** Removes the given shapes; arrows attached to removed nodes stay, detached, where they were. */
    public static List<Shape> delete(List<Shape> shapes, Collection<String> ids) {
        List<Shape> synced = sync(shapes);
        List<Shape> kept = new ArrayList<>();
        for (Shape s : synced) {
            if (!ids.contains(s.id())) {
                kept.add(s);
            }
        }
        return sync(kept);
    }

    /**
     * Copies of the given shapes with new ids, offset by (dx, dy). Groups are copied as new groups;
     * connections between copied shapes point to the copies, connections to other shapes are dropped.
     */
    public static List<Shape> copies(List<Shape> originals, double dx, double dy) {
        Map<String, String> newIds = new HashMap<>();
        Map<String, String> newGroups = new HashMap<>();
        for (Shape s : originals) {
            newIds.put(s.id(), DrawingData.newId());
        }
        List<Shape> result = new ArrayList<>(originals.size());
        for (Shape s : originals) {
            String group = s.groupId() == null ? null : newGroups.computeIfAbsent(s.groupId(), g -> "g" + DrawingData.newId());
            result.add(s.withId(newIds.get(s.id())).withGroup(group)
                    .withConnections(newIds.get(s.fromId()), newIds.get(s.toId()))
                    .translate(dx, dy));
        }
        return result;
    }

    /**
     * Detaches the ends of the given arrows whose node is not among {@code moving}: used before
     * moving a selection, so an arrow moved on its own comes loose from the nodes it leaves behind.
     */
    public static List<Shape> detachFromStaying(List<Shape> shapes, Set<String> moving) {
        List<Shape> synced = sync(shapes);
        List<Shape> result = new ArrayList<>(synced.size());
        for (Shape s : synced) {
            if (moving.contains(s.id()) && s.type() == ShapeType.ARROW) {
                String fromId = contains(moving, s.fromId()) ? s.fromId() : null;
                String toId = contains(moving, s.toId()) ? s.toId() : null;
                s = s.withConnections(fromId, toId);
            }
            result.add(s);
        }
        return result;
    }

    /** Ids of the arrows attached to any of the given nodes. */
    public static Set<String> attachedArrows(List<Shape> shapes, Collection<String> nodeIds) {
        Set<String> result = new HashSet<>();
        for (Shape s : shapes) {
            if (s.type() == ShapeType.ARROW && (contains(nodeIds, s.fromId()) || contains(nodeIds, s.toId()))) {
                result.add(s.id());
            }
        }
        return result;
    }

    // Set.of(...).contains(null) throws, so ids that may be null are checked first.
    private static boolean contains(Collection<String> ids, String id) {
        return id != null && ids.contains(id);
    }

    private static Shape node(Map<String, Shape> byId, String id) {
        Shape s = id == null ? null : byId.get(id);
        return s != null && s.isNode() && s.points().size() >= 2 ? s : null;
    }

    public static Point center(Shape node) {
        Point a = node.points().get(0);
        Point b = node.points().get(1);
        return new Point((a.x() + b.x()) / 2, (a.y() + b.y()) / 2);
    }

    /** Where the line from the node's centre towards {@code toward} leaves the node, plus a small gap. */
    public static Point outlinePoint(Shape node, Point toward) {
        Point a = node.points().get(0);
        Point b = node.points().get(1);
        double hw = Math.abs(b.x() - a.x()) / 2;
        double hh = Math.abs(b.y() - a.y()) / 2;
        Point c = center(node);
        double dx = toward.x() - c.x();
        double dy = toward.y() - c.y();
        double length = Math.hypot(dx, dy);
        if (length < 1e-9 || hw < 1e-9 || hh < 1e-9) {
            return c;
        }
        double t; // distance from the centre to the outline along the direction (dx, dy), in units of (dx, dy)
        if (node.type().isRound()) {
            t = 1 / Math.sqrt((dx * dx) / (hw * hw) + (dy * dy) / (hh * hh));
        } else {
            t = Math.min(dx == 0 ? Double.MAX_VALUE : hw / Math.abs(dx), dy == 0 ? Double.MAX_VALUE : hh / Math.abs(dy));
        }
        t += GAP / length;
        if (t >= 1) {
            return toward; // the other end is inside (or touching) this node
        }
        return new Point(c.x() + dx * t, c.y() + dy * t);
    }
}
