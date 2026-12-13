package com.maislog.nextpad.core.drawing;

import com.maislog.nextpad.core.drawing.DrawingData.Point;
import com.maislog.nextpad.core.drawing.DrawingData.Shape;
import com.maislog.nextpad.core.drawing.DrawingData.ShapeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class DrawingOpsTest {

    private static Shape box(String id) {
        return Shape.of(ShapeType.RECTANGLE, "#000000", 1, false, List.of(new Point(0, 0), new Point(1, 1)), null, 0)
                .withId(id);
    }

    private static List<String> ids(List<Shape> shapes) {
        return shapes.stream().map(Shape::id).toList();
    }

    private final List<Shape> abcd = List.of(box("a"), box("b"), box("c"), box("d"));

    @Test
    void frontAndBack() {
        assertEquals(List.of("a", "c", "d", "b"), ids(DrawingOps.bringToFront(abcd, Set.of("b"))));
        assertEquals(List.of("c", "a", "b", "d"), ids(DrawingOps.sendToBack(abcd, Set.of("c"))));
        assertEquals(List.of("b", "d", "a", "c"), ids(DrawingOps.bringToFront(abcd, Set.of("a", "c"))));
    }

    @Test
    void forwardAndBackward() {
        assertEquals(List.of("b", "a", "c", "d"), ids(DrawingOps.bringForward(abcd, Set.of("a"))));
        assertEquals(List.of("a", "b", "c", "d"), ids(DrawingOps.bringForward(abcd, Set.of("d")))); // already on top
        assertEquals(List.of("a", "c", "b", "d"), ids(DrawingOps.sendBackward(abcd, Set.of("c"))));
        assertEquals(List.of("a", "b", "c", "d"), ids(DrawingOps.sendBackward(abcd, Set.of("a")))); // already at bottom
    }

    @Test
    void groupAndUngroup() {
        List<Shape> grouped = DrawingOps.group(abcd, Set.of("a", "c"));
        String g = grouped.get(0).groupId();
        assertNotNull(g);
        assertEquals(g, grouped.get(2).groupId());
        assertNull(grouped.get(1).groupId());
        // selecting one member selects the whole group
        assertEquals(Set.of("a", "c"), DrawingOps.expandToGroups(grouped, Set.of("c")));
        // grouping a group with another shape merges them
        List<Shape> merged = DrawingOps.group(grouped, Set.of("a", "d"));
        assertEquals(Set.of("a", "c", "d"), DrawingOps.expandToGroups(merged, Set.of("d")));
        // ungroup clears the whole group
        List<Shape> ungrouped = DrawingOps.ungroup(merged, Set.of("a"));
        ungrouped.forEach(s -> assertNull(s.groupId()));
        // a single shape is not grouped
        assertNull(DrawingOps.group(abcd, Set.of("b")).get(1).groupId());
    }

    @Test
    void groupsSurviveSaving() {
        List<Shape> grouped = DrawingOps.group(abcd, Set.of("b", "d"));
        assertEquals(grouped, DrawingData.fromJson(DrawingData.toJson(grouped)));
    }
}
