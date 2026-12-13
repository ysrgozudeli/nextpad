package com.maislog.nextpad.core.tools;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtDecoderTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final JwtDecoder decoder = new JwtDecoder(Clock.fixed(NOW, ZoneOffset.UTC), ZoneId.of("UTC"));

    private static String b64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String token(String payloadJson) {
        return b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}") + "." + b64(payloadJson) + ".c2lnbmF0dXJl";
    }

    @Test
    void decodesHeaderPayloadAndSignature() {
        String report = decoder.decode(token("{\"sub\":\"1234567890\",\"name\":\"John Doe\"}"));
        assertTrue(report.contains("\"alg\" : \"HS256\""), report);
        assertTrue(report.contains("\"name\" : \"John Doe\""), report);
        assertTrue(report.contains("Algorithm: HS256"), report);
        assertTrue(report.contains("c2lnbmF0dXJl"), report);
        assertTrue(report.contains("NOT verified"), report);
    }

    @Test
    void explainsTimesAndValidStatus() {
        long exp = NOW.plusSeconds(2 * 3600 + 5 * 60).getEpochSecond();
        long iat = NOW.minusSeconds(3 * 86400).getEpochSecond();
        String report = decoder.decode(token("{\"exp\":" + exp + ",\"iat\":" + iat + "}"));
        assertTrue(report.contains("exp       2026-01-01 14:05:00 UTC"), report);
        assertTrue(report.contains("(in 2h 5m)"), report);
        assertTrue(report.contains("(3d 0h ago)"), report);
        assertTrue(report.contains("Status:   valid, expires in 2h 5m"), report);
    }

    @Test
    void reportsExpiredToken() {
        long exp = NOW.minusSeconds(90).getEpochSecond();
        String report = decoder.decode(token("{\"exp\":" + exp + "}"));
        assertTrue(report.contains("Status:   EXPIRED 1m 30s ago"), report);
    }

    @Test
    void reportsNotYetValidToken() {
        long exp = NOW.plusSeconds(7200).getEpochSecond();
        long nbf = NOW.plusSeconds(600).getEpochSecond();
        String report = decoder.decode(token("{\"exp\":" + exp + ",\"nbf\":" + nbf + "}"));
        assertTrue(report.contains("NOT YET VALID"), report);
    }

    @Test
    void acceptsBearerPrefixAndQuotes() {
        String t = token("{\"sub\":\"x\"}");
        assertTrue(decoder.decode("Bearer " + t).contains("\"sub\" : \"x\""));
        assertTrue(decoder.decode("  \"" + t + "\"  ").contains("\"sub\" : \"x\""));
    }

    @Test
    void unsignedToken() {
        String t = b64("{\"alg\":\"none\"}") + "." + b64("{\"a\":1}") + ".";
        String report = decoder.decode(t);
        assertTrue(report.contains("Algorithm: none"), report);
        assertTrue(report.contains("(unsigned token)"), report);
    }

    @Test
    void rejectsInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> decoder.decode("hello world"));
        assertThrows(IllegalArgumentException.class, () -> decoder.decode("a.b.c.d.e"));
        assertThrows(IllegalArgumentException.class, () -> decoder.decode(b64("not json") + "." + b64("{}") + ".x"));
    }

    @Test
    void findsTokenUnderCaretOrFirst() {
        String a = token("{\"n\":1}");
        String b = token("{\"n\":2}");
        String text = "first: " + a + "\nsecond: " + b + "\n";
        int caretInB = text.indexOf(b) + 10;
        assertEquals(b, JwtDecoder.findToken(text, caretInB).orElseThrow());
        assertEquals(a, JwtDecoder.findToken(text, 0).orElseThrow());
        assertTrue(JwtDecoder.findToken("no token here", 3).isEmpty());
    }
}
