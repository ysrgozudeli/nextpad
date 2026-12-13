package com.maislog.nextpad.core.tools;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decodes JSON Web Tokens (JWS, header.payload.signature) into a readable report.
 * The signature is shown but never verified.
 */
public final class JwtDecoder {

    /** header.payload.signature, each part base64url; header and payload JSON objects start with "eyJ". */
    private static final Pattern TOKEN = Pattern.compile("eyJ[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");
    private static final List<String> TIME_CLAIMS = List.of("exp", "nbf", "iat", "auth_time");
    private static final DateTimeFormatter UTC_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter LOCAL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Clock clock;
    private final ZoneId localZone;

    public JwtDecoder() {
        this(Clock.systemUTC(), ZoneId.systemDefault());
    }

    public JwtDecoder(Clock clock, ZoneId localZone) {
        this.clock = clock;
        this.localZone = localZone;
    }

    /**
     * Finds a JWT in {@code text}: the one containing {@code caretOffset} if any (pass -1 to ignore),
     * otherwise the first one.
     */
    public static Optional<String> findToken(String text, int caretOffset) {
        Matcher m = TOKEN.matcher(text);
        String first = null;
        while (m.find()) {
            if (first == null) {
                first = m.group();
            }
            if (caretOffset >= m.start() && caretOffset <= m.end()) {
                return Optional.of(m.group());
            }
        }
        return Optional.ofNullable(first);
    }

    /**
     * Decodes a token into a human-readable report.
     *
     * @throws IllegalArgumentException if the text is not a decodable JWT
     */
    public String decode(String input) {
        String token = input.strip();
        if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
            token = token.substring(7).strip();
        }
        token = token.replaceAll("^[\"']|[\"']$", "");

        String[] parts = token.split("\\.", -1);
        if (parts.length == 5) {
            throw new IllegalArgumentException("This is an encrypted JWT (JWE); its payload cannot be decoded without the key.");
        }
        if (parts.length != 3) {
            throw new IllegalArgumentException("Not a JWT: expected 3 parts separated by '.', found " + parts.length + ".");
        }

        JsonNode header = parseJson(parts[0], "header");
        JsonNode payload = parseJson(parts[1], "payload");

        StringBuilder out = new StringBuilder();
        out.append("JWT decoded (signature NOT verified)").append('\n').append('\n');
        out.append("== Header ==").append('\n').append(pretty(header)).append('\n').append('\n');
        out.append("== Payload ==").append('\n').append(pretty(payload)).append('\n');

        String times = describeTimes(payload);
        if (!times.isEmpty()) {
            out.append('\n').append("== Times ==").append('\n').append(times);
        }

        out.append('\n').append("== Signature ==").append('\n');
        out.append("Algorithm: ").append(header.path("alg").asText("(none)")).append('\n');
        out.append(parts[2].isEmpty() ? "(unsigned token)" : parts[2]).append('\n');
        return out.toString();
    }

    private String describeTimes(JsonNode payload) {
        Instant now = clock.instant();
        StringBuilder sb = new StringBuilder();
        for (String claim : TIME_CLAIMS) {
            JsonNode value = payload.get(claim);
            if (value == null || !value.canConvertToLong()) {
                continue;
            }
            Instant at = Instant.ofEpochSecond(value.asLong());
            sb.append(String.format("%-9s %s  |  %s  (%s)\n", claim,
                    UTC_FORMAT.format(at), LOCAL_FORMAT.format(at.atZone(localZone)), relative(at, now)));
        }
        JsonNode exp = payload.get("exp");
        JsonNode nbf = payload.get("nbf");
        if (exp != null && exp.canConvertToLong()) {
            Instant expiry = Instant.ofEpochSecond(exp.asLong());
            if (!now.isBefore(expiry)) {
                sb.append("Status:   EXPIRED ").append(relative(expiry, now)).append('\n');
            } else if (nbf != null && nbf.canConvertToLong() && now.isBefore(Instant.ofEpochSecond(nbf.asLong()))) {
                sb.append("Status:   NOT YET VALID (nbf is ").append(relative(Instant.ofEpochSecond(nbf.asLong()), now)).append(")\n");
            } else {
                sb.append("Status:   valid, expires ").append(relative(expiry, now)).append('\n');
            }
        }
        return sb.toString();
    }

    /** "in 2h 5m" or "3d 4h ago". */
    static String relative(Instant at, Instant now) {
        Duration d = Duration.between(now, at);
        boolean future = !d.isNegative();
        d = d.abs();
        long days = d.toDays();
        long hours = d.toHoursPart();
        long minutes = d.toMinutesPart();
        long seconds = d.toSecondsPart();
        String text;
        if (days > 0) {
            text = days + "d " + hours + "h";
        } else if (hours > 0) {
            text = hours + "h " + minutes + "m";
        } else if (minutes > 0) {
            text = minutes + "m " + seconds + "s";
        } else {
            text = seconds + "s";
        }
        return future ? "in " + text : text + " ago";
    }

    private JsonNode parseJson(String part, String name) {
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(part.replace('+', '-').replace('/', '_').replace("=", ""));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The " + name + " is not valid base64url.", e);
        }
        try {
            JsonNode node = mapper.readTree(new String(bytes, StandardCharsets.UTF_8));
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("The " + name + " is not a JSON object.");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The " + name + " is not valid JSON.", e);
        }
    }

    private String pretty(JsonNode node) {
        try {
            return mapper.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            return node.toString();
        }
    }
}
