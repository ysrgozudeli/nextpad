package com.maislog.nextpad.core.drawing;

import com.maislog.nextpad.core.drawing.DrawingData.Point;
import com.maislog.nextpad.core.drawing.DrawingData.Shape;
import com.maislog.nextpad.core.drawing.DrawingData.ShapeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ConnectorsTest {

    private static Shape node(String id, ShapeType type, double x, double y, double w, double h) {
        return Shape.of(type, "#000000", 2, false, List.of(new Point(x, y), new Point(x + w, y + h)), null, 0).withId(id);
    }

    private static Shape arrow(String id, String from, String to) {
        return Shape.of(ShapeType.ARROW, "#000000", 2, false, List.of(new Point(0, 0), new Point(1, 1)), null, 0)
                .withId(id).withConnections(from, to);
    }

    private static void assertPoint(double x, double y, Point p) {
        assertEquals(x, p.x(), 1e-6, "x of " + p);
        assertEquals(y, p.y(), 1e-6, "y of " + p);
    }

    private final Shape api = node("api", ShapeType.SERVICE, 0, 0, 100, 50);   // centre (50, 25)
    private final Shape db = node("db", ShapeType.DATABASE, 300, 0, 100, 50);  // centre (350, 25)

    @Test
    void attachedEndsSitOnTheOutlines() {
        Shape a = Connectors.resolve(Connectors.byId(List.of(api, db)), arrow("x", "api", "db"));
        assertPoint(100 + Connectors.GAP, 25, a.points().get(0));
        assertPoint(300 - Connectors.GAP, 25, a.points().get(1));
    }

    @Test
    void arrowFollowsAMovedNode() {
        Shape moved = db.translate(0, 200); // centre (350, 225): diagonal, leaves api through its bottom edge
        Shape a = Connectors.resolve(Connectors.byId(List.of(api, moved)), arrow("x", "api", "db"));
        Point start = a.points().get(0);
        assertEquals(50 + 25 * (300.0 / 200), start.x(), Connectors.GAP + 0.5);
        assertEquals(50, start.y(), Connectors.GAP + 0.5);
    }

    @Test
    void ellipsesAreClippedOnTheirCurve() {
        Shape e = node("e", ShapeType.ELLIPSE, 0, 0, 100, 50);
        Point p = Connectors.outlinePoint(e, new Point(50, 500)); // straight down
        assertPoint(50, 50 + Connectors.GAP, p);
    }

    @Test
    void oneFreeEndKeepsItsPoint() {
        Shape free = Shape.of(ShapeType.ARROW, "#000000", 2, false, List.of(new Point(0, 0), new Point(250, 25)), null, 0)
                .withConnections("api", null);
        Shape a = Connectors.resolve(Connectors.byId(List.of(api)), free);
        assertPoint(100 + Connectors.GAP, 25, a.points().get(0));
        assertPoint(250, 25, a.points().get(1));
    }

    @Test
    void deletingANodeLeavesTheArrowWhereItWas() {
        List<Shape> result = Connectors.delete(List.of(api, db, arrow("x", "api", "db")), Set.of("db"));
        Shape a = result.get(1);
        assertEquals("api", a.fromId());
        assertNull(a.toId());
        assertPoint(300 - Connectors.GAP, 25, a.points().get(1));
    }

    @Test
    void copiesKeepConnectionsBetweenCopiedShapesOnly() {
        List<Shape> copies = Connectors.copies(List.of(api, arrow("x", "api", "db")), 20, 20);
        Shape apiCopy = copies.get(0);
        Shape arrowCopy = copies.get(1);
        assertNotEquals("api", apiCopy.id());
        assertEquals(apiCopy.id(), arrowCopy.fromId());
        assertNull(arrowCopy.toId()); // db was not copied
    }

    @Test
    void movingAnArrowAloneDetachesIt() {
        List<Shape> shapes = List.of(api, db, arrow("x", "api", "db"));
        Shape alone = Connectors.detachFromStaying(shapes, Set.of("x")).get(2);
        assertNull(alone.fromId());
        assertNull(alone.toId());
        assertPoint(100 + Connectors.GAP, 25, alone.points().get(0)); // where it was drawn

        Shape withApi = Connectors.detachFromStaying(shapes, Set.of("x", "api")).get(2);
        assertEquals("api", withApi.fromId());
        assertNull(withApi.toId());
    }

    @Test
    void unattachedShapesAreUnchanged() {
        Shape plain = Shape.of(ShapeType.ARROW, "#000000", 2, false, List.of(new Point(0, 0), new Point(5, 5)), null, 0);
        assertSame(plain, Connectors.resolve(Connectors.byId(List.of(api)), plain));
        assertEquals(Set.of("x"), Connectors.attachedArrows(List.of(api, db, arrow("x", "api", "db"), plain), Set.of("db")));
    }
}
