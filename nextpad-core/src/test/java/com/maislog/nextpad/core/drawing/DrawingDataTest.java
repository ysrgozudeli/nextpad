package com.maislog.nextpad.core.drawing;

import com.maislog.nextpad.core.drawing.DrawingData.Point;
import com.maislog.nextpad.core.drawing.DrawingData.Shape;
import com.maislog.nextpad.core.drawing.DrawingData.ShapeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrawingDataTest {

    @Test
    void roundTripsAllShapeTypes() {
        List<Shape> shapes = List.of(
                Shape.of(ShapeType.PEN, "#ff0000", 2, false, List.of(new Point(1, 2), new Point(3, 4), new Point(5, 6)), null, 0),
                Shape.of(ShapeType.LINE, "#000000", 1, false, List.of(new Point(0, 0), new Point(10, 10)), null, 0),
                Shape.of(ShapeType.ARROW, "#000000", 3, false, List.of(new Point(0, 0), new Point(50, 0)), null, 0),
                Shape.of(ShapeType.RECTANGLE, "#0000ff", 2, true, List.of(new Point(5, 5), new Point(20, 30)), null, 0),
                Shape.of(ShapeType.ELLIPSE, "#00ff00", 4, false, List.of(new Point(1, 1), new Point(9, 9)), null, 0),
                Shape.of(ShapeType.TEXT, "#333333", 1, false, List.of(new Point(7, 8)), "Hello \"world\"\nline 2", 18));

        String json = DrawingData.toJson(shapes);
        assertTrue(json.contains("\"format\" : \"nextpad-drawing\""), json);
        assertEquals(shapes, DrawingData.fromJson(json));
    }

    @Test
    void roundTripsLabelsAndConnections() {
        Shape api = Shape.of(ShapeType.SERVICE, "#000000", 2, true, List.of(new Point(0, 0), new Point(100, 50)), null, 0)
                .withLabel("API");
        Shape db = Shape.of(ShapeType.DATABASE, "#000000", 2, false, List.of(new Point(200, 0), new Point(300, 80)), null, 0)
                .withLabel("Postgres");
        Shape arrow = Shape.of(ShapeType.ARROW, "#000000", 2, false, List.of(new Point(100, 25), new Point(200, 40)), null, 0)
                .withConnections(api.id(), db.id()).withLabel("SQL");
        List<Shape> shapes = List.of(api, db, arrow);
        assertEquals(shapes, DrawingData.fromJson(DrawingData.toJson(shapes)));
        assertTrue(arrow.isConnectedTo(db.id()));
        assertFalse(arrow.isConnectedTo("other"));
    }

    @Test
    void skipsShapeTypesFromANewerNextPad() {
        String json = "{\"format\":\"nextpad-drawing\",\"version\":1,\"shapes\":["
                + "{\"id\":\"a\",\"type\":\"HOLOGRAM\",\"points\":[]},"
                + "{\"id\":\"b\",\"type\":\"GATEWAY\",\"color\":\"#000000\",\"points\":[{\"x\":0,\"y\":0},{\"x\":9,\"y\":9}]}]}";
        List<Shape> shapes = DrawingData.fromJson(json);
        assertEquals(1, shapes.size());
        assertEquals(ShapeType.GATEWAY, shapes.get(0).type());
        assertTrue(shapes.get(0).isNode());
    }

    @Test
    void roundTripsLineStylesAndStoresSolidAsNothing() {
        Shape arrow = Shape.of(ShapeType.ARROW, "#000000", 2, false, List.of(new Point(0, 0), new Point(50, 0)), null, 0)
                .withLineStyle(DrawingData.LineStyle.DASHED);
        Shape box = Shape.of(ShapeType.RECTANGLE, "#000000", 2, false, List.of(new Point(0, 0), new Point(9, 9)), null, 0)
                .withLineStyle(DrawingData.LineStyle.DOTTED);
        Shape line = Shape.of(ShapeType.LINE, "#000000", 2, false, List.of(new Point(0, 0), new Point(9, 9)), null, 0)
                .withLineStyle(DrawingData.LineStyle.SOLID);

        String json = DrawingData.toJson(List.of(arrow, box, line));
        assertEquals(List.of(arrow, box, line), DrawingData.fromJson(json));
        assertEquals(DrawingData.LineStyle.DASHED, DrawingData.fromJson(json).get(0).effectiveLineStyle());
        assertEquals(2, json.split("lineStyle", -1).length - 1, "solid lines write no lineStyle, as older files");
        assertEquals(DrawingData.LineStyle.SOLID, line.effectiveLineStyle());
        // Moving or restyling keeps the line style.
        assertEquals(DrawingData.LineStyle.DASHED, arrow.translate(5, 5).withStyle("#ff0000", 3, false, null, 12).effectiveLineStyle());
    }

    @Test
    void unknownLineStylesFromANewerNextPadDrawSolid() {
        String json = DrawingData.toJson(List.of(Shape.of(ShapeType.LINE, "#000000", 2, false,
                List.of(new Point(0, 0), new Point(9, 9)), null, 0).withLineStyle(DrawingData.LineStyle.DASHED)))
                .replace("DASHED", "WAVY");
        assertEquals(DrawingData.LineStyle.SOLID, DrawingData.fromJson(json).get(0).effectiveLineStyle());
    }

    @Test
    void fillColorAndStyleChanges() {
        Shape box = Shape.of(ShapeType.RECTANGLE, "#000000", 2, false, List.of(new Point(0, 0), new Point(10, 10)), null, 0);
        assertEquals("#000000", box.effectiveFillColor()); // old files: fill = outline colour
        Shape styled = box.withStyle("#ff0000", 4, true, "#ffee00", 0);
        assertEquals("#ffee00", styled.effectiveFillColor());
        assertEquals(box.id(), styled.id());
        assertEquals(styled, DrawingData.fromJson(DrawingData.toJson(List.of(styled))).get(0));
    }

    @Test
    void roundTripsImages() {
        String png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
        Shape img = Shape.image(png, new Point(10, 20), new Point(110, 70));
        Shape back = DrawingData.fromJson(DrawingData.toJson(List.of(img))).get(0);
        assertEquals(img, back);
        assertEquals(ShapeType.IMAGE, back.type());
        assertEquals(png, back.image());
        assertEquals(List.of(new Point(15, 25), new Point(115, 75)), back.translate(5, 5).points());
        assertEquals(png, back.translate(5, 5).image()); // moving keeps the picture
    }

    @Test
    void oldFilesWithoutIdsGetIds() {
        String json = "{\"format\":\"nextpad-drawing\",\"version\":1,\"shapes\":["
                + "{\"type\":\"RECTANGLE\",\"color\":\"#000000\",\"strokeWidth\":2,\"filled\":false,"
                + "\"points\":[{\"x\":0,\"y\":0},{\"x\":10,\"y\":10}],\"fontSize\":0}]}";
        List<Shape> shapes = DrawingData.fromJson(json);
        assertEquals(1, shapes.size());
        assertTrue(shapes.get(0).id() != null && !shapes.get(0).id().isBlank());
        assertTrue(shapes.get(0).isNode());
    }

    @Test
    void blankIsEmptyDrawing() {
        assertEquals(List.of(), DrawingData.fromJson(""));
        assertEquals(List.of(), DrawingData.fromJson(DrawingData.toJson(List.of())));
    }

    @Test
    void rejectsOtherContent() {
        assertThrows(IllegalArgumentException.class, () -> DrawingData.fromJson("hello"));
        assertThrows(IllegalArgumentException.class, () -> DrawingData.fromJson("{\"format\":\"something-else\",\"version\":1}"));
        assertThrows(IllegalArgumentException.class, () -> DrawingData.fromJson("{\"format\":\"nextpad-drawing\",\"version\":99}"));
    }

    @Test
    void translateMovesEveryPoint() {
        Shape s = Shape.of(ShapeType.LINE, "#000000", 1, false, List.of(new Point(0, 0), new Point(10, 5)), null, 0);
        assertEquals(List.of(new Point(3, 4), new Point(13, 9)), s.translate(3, 4).points());
    }

    @Test
    void detectsDrawingFiles() {
        assertTrue(DrawingData.isDrawingFile("sketch.npdraw"));
        assertTrue(DrawingData.isDrawingFile("SKETCH.NPDRAW"));
        assertFalse(DrawingData.isDrawingFile("notes.txt"));
        assertFalse(DrawingData.isDrawingFile(null));
    }
}
