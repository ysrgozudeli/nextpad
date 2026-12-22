package com.maislog.nextpad.core.syntax;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonSyntaxTest {

    private static String styled(String line) {
        StringBuilder sb = new StringBuilder();
        int at = 0;
        for (JsonSyntax.Span s : JsonSyntax.spans(line)) {
            if (s.style() != null) {
                sb.append(s.style()).append('(').append(line, at, at + s.length()).append(") ");
            }
            at += s.length();
        }
        assertEquals(line.length(), at, "spans cover the line");
        return sb.toString().trim();
    }

    @Test
    void coloursKeysValuesAndPunctuation() {
        assertEquals("json-key(\"a\") json-punct(:) json-number(-1.5e3) json-punct(,) json-key(\"b\\\"c\") json-punct(:) "
                        + "json-literal(true) json-punct(,) json-key(\"d\") json-punct(:) json-string(\"x y\")",
                styled("  \"a\": -1.5e3, \"b\\\"c\" : true, \"d\": \"x y\""));
        assertEquals("json-punct([) json-literal(null) json-punct(])", styled("[null]"));
        assertEquals("json-string(\"open)", styled("\"open"), "an unclosed string ends with the line");
        assertEquals("", styled("hello world"), "other words stay plain");
        assertEquals(List.of(new JsonSyntax.Span(null, JsonSyntax.MAX_LINE + 1)),
                JsonSyntax.spans("{".repeat(JsonSyntax.MAX_LINE + 1)));
    }

    @Test
    void detectsJsonByItsFirstCharacter() {
        assertTrue(JsonSyntax.looksLikeJson("  {\"a\":1}"));
        assertTrue(JsonSyntax.looksLikeJson("["));
        assertTrue(JsonSyntax.looksLikeJson("[{\"a\": 1},"));
        assertTrue(JsonSyntax.looksLikeJson("[true, false]"));
        assertTrue(JsonSyntax.looksLikeJson("{}"));
        assertFalse(JsonSyntax.looksLikeJson("- [ ] task"));
        assertFalse(JsonSyntax.looksLikeJson("[todo] buy milk"));
        assertFalse(JsonSyntax.looksLikeJson("[trueish]"));
        assertFalse(JsonSyntax.looksLikeJson("{draft} notes"));
        assertFalse(JsonSyntax.looksLikeJson(""));
    }

    @Test
    void formatsKeepingOrderDuplicatesAndNumbers() throws Exception {
        assertEquals("{\n  \"z\": 1.10,\n  \"a\": [\n    12345678901234567890123,\n    true\n  ],\n  \"z\": {}\n}",
                JsonSyntax.format("{\"z\":1.10,\"a\":[12345678901234567890123,true],\"z\":{}}"));
        assertEquals("{\"a\":[1,\"x y\"]}", JsonSyntax.minify("{ \"a\" : [ 1 ,\n \"x y\" ] }"));
        assertEquals("42", JsonSyntax.minify(" 42 "));
    }

    @Test
    void reportsWhereTheErrorIs() {
        JsonSyntax.Invalid e = assertThrows(JsonSyntax.Invalid.class, () -> JsonSyntax.validate("{\n  \"a\": 1,\n}"));
        assertEquals(3, e.line);
        assertEquals(1, e.column, "points at the '}'");
        assertEquals(17, assertThrows(JsonSyntax.Invalid.class, () -> JsonSyntax.validate("{\"items\": [1, 2,],}")).column);
        assertFalse(e.getMessage().contains("code"), e.getMessage());
        assertThrows(JsonSyntax.Invalid.class, () -> JsonSyntax.validate("{\"a\": 1"));
        assertThrows(JsonSyntax.Invalid.class, () -> JsonSyntax.validate("{} {}"));
        assertThrows(JsonSyntax.Invalid.class, () -> JsonSyntax.validate("   "));
    }
}
