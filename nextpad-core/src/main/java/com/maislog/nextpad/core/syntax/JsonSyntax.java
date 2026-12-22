package com.maislog.nextpad.core.syntax;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * JSON for the editor: per-line highlighting (JSON strings never span lines, so a line can be coloured on its own),
 * and formatting/minifying that keeps the text's own key order, duplicate keys and number spelling.
 */
public final class JsonSyntax {

    /** Lines longer than this are left plain: colouring a huge minified line costs more than it helps. */
    public static final int MAX_LINE = 20_000;

    public static final String KEY = "json-key";
    public static final String STRING = "json-string";
    public static final String NUMBER = "json-number";
    public static final String LITERAL = "json-literal";
    public static final String PUNCT = "json-punct";

    /** A run of {@code length} characters with a style class, or {@code null} for plain text. */
    public record Span(String style, int length) {
    }

    /** Thrown when the text is not valid JSON; line and column are 1-based. */
    public static final class Invalid extends Exception {
        public final int line;
        public final int column;

        Invalid(String message, int line, int column) {
            super(message == null ? "Invalid JSON" : message.replaceAll(" \\(code \\d+\\)", "")); // "('}' (code 125))" -> "('}')"
            this.line = line;
            this.column = column;
        }
    }

    private JsonSyntax() {
    }

    /** The coloured runs of one line, covering it completely. */
    public static List<Span> spans(String line) {
        List<Span> out = new ArrayList<>();
        int n = line.length();
        if (n > MAX_LINE) {
            out.add(new Span(null, n));
            return out;
        }
        int plainFrom = 0;
        int i = 0;
        while (i < n) {
            char c = line.charAt(i);
            int end;
            String style;
            if (c == '"') {
                end = i + 1;
                while (end < n && line.charAt(end) != '"') {
                    end += line.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(n, end + 1); // an unclosed string runs to the end of the line
                int next = end;
                while (next < n && Character.isWhitespace(line.charAt(next))) {
                    next++;
                }
                style = next < n && line.charAt(next) == ':' ? KEY : STRING;
            } else if (c == '-' || (c >= '0' && c <= '9')) {
                end = i + 1;
                while (end < n && "0123456789.eE+-".indexOf(line.charAt(end)) >= 0) {
                    end++;
                }
                style = NUMBER;
            } else if (Character.isLetter(c)) {
                end = i + 1;
                while (end < n && Character.isLetterOrDigit(line.charAt(end))) {
                    end++;
                }
                String word = line.substring(i, end);
                style = word.equals("true") || word.equals("false") || word.equals("null") ? LITERAL : null;
            } else if ("{}[]:,".indexOf(c) >= 0) {
                end = i + 1;
                style = PUNCT;
            } else {
                i++;
                continue;
            }
            if (style != null) {
                if (i > plainFrom) {
                    out.add(new Span(null, i - plainFrom));
                }
                out.add(new Span(style, end - i));
                plainFrom = end;
            }
            i = end;
        }
        if (n > plainFrom) {
            out.add(new Span(null, n - plainFrom));
        }
        return out;
    }

    /**
     * Whether text that is not named .json looks like JSON, judged by its first non-blank line: it opens an object
     * or array, and what follows fits JSON ({"key", [1, [{, [true ...), so notes like "[todo] milk" or "{draft}" don't.
     */
    public static boolean looksLikeJson(String firstNonBlankLine) {
        String s = firstNonBlankLine.strip();
        if (s.isEmpty() || (s.charAt(0) != '{' && s.charAt(0) != '[')) {
            return false;
        }
        String rest = s.substring(1).stripLeading();
        if (rest.isEmpty()) {
            return true; // "{" or "[" alone on the line, as formatted JSON starts
        }
        char next = rest.charAt(0);
        if (s.charAt(0) == '{') {
            return next == '"' || next == '}';
        }
        return "{[\"-0123456789]".indexOf(next) >= 0 || rest.matches("(true|false|null)\\b.*");
    }

    /** Pretty-printed with two-space indents and LF line ends. */
    public static String format(String text) throws Invalid {
        DefaultIndenter indent = new DefaultIndenter("  ", "\n");
        DefaultPrettyPrinter printer = new Printer();
        printer.indentObjectsWith(indent);
        printer.indentArraysWith(indent);
        return copy(text, printer.withSeparators(
                Separators.createDefaultInstance().withObjectFieldValueSpacing(Separators.Spacing.AFTER)));
    }

    /** Jackson's printer, writing empty objects and arrays as {} and [] instead of { } and [ ]. */
    private static final class Printer extends DefaultPrettyPrinter {
        Printer() {
        }

        Printer(DefaultPrettyPrinter base) {
            super(base);
        }

        @Override
        public DefaultPrettyPrinter createInstance() {
            return new Printer(this);
        }

        @Override
        public DefaultPrettyPrinter withSeparators(Separators separators) {
            Printer copy = new Printer(this);
            copy._separators = separators;
            copy._objectFieldValueSeparatorWithSpaces = separators.getObjectFieldValueSpacing()
                    .apply(separators.getObjectFieldValueSeparator());
            return copy;
        }

        @Override
        public void writeEndObject(JsonGenerator g, int entries) throws IOException {
            if (entries > 0) {
                super.writeEndObject(g, entries);
                return;
            }
            if (!_objectIndenter.isInline()) {
                _nesting--;
            }
            g.writeRaw('}');
        }

        @Override
        public void writeEndArray(JsonGenerator g, int values) throws IOException {
            if (values > 0) {
                super.writeEndArray(g, values);
                return;
            }
            if (!_arrayIndenter.isInline()) {
                _nesting--;
            }
            g.writeRaw(']');
        }
    }

    /** On one line, without spaces. */
    public static String minify(String text) throws Invalid {
        return copy(text, null);
    }

    /** Checks the text; throws with the first error's position. */
    public static void validate(String text) throws Invalid {
        copy(text, null);
    }

    private static final JsonFactory FACTORY = new JsonFactory();

    private static String copy(String text, DefaultPrettyPrinter printer) throws Invalid {
        StringWriter out = new StringWriter(text.length());
        try (JsonParser in = FACTORY.createParser(text); JsonGenerator gen = FACTORY.createGenerator(out)) {
            if (printer != null) {
                gen.setPrettyPrinter(printer);
            }
            JsonToken token = in.nextToken();
            if (token == null) {
                throw new Invalid("The text is empty", 1, 1);
            }
            for (; token != null; token = in.nextToken()) {
                switch (token) {
                    // Numbers are copied as written: 1.10 stays 1.10, big numbers keep every digit.
                    case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> gen.writeNumber(in.getText());
                    default -> gen.copyCurrentEvent(in);
                }
                if (in.getParsingContext().inRoot() && token.isStructEnd() || in.getParsingContext().inRoot() && token.isScalarValue()) {
                    JsonToken extra = in.nextToken(); // one value only: anything after it is an error
                    if (extra != null) {
                        var at = in.currentTokenLocation();
                        throw new Invalid("Unexpected text after the end of the JSON", at.getLineNr(), at.getColumnNr());
                    }
                    break;
                }
            }
        } catch (JsonProcessingException e) {
            var at = e.getLocation();
            // Jackson reports the position after the character it choked on.
            throw new Invalid(e.getOriginalMessage(), at == null ? 1 : at.getLineNr(),
                    at == null ? 1 : Math.max(1, at.getColumnNr() - 1));
        } catch (IOException e) {
            throw new Invalid(e.getMessage(), 1, 1);
        }
        return out.toString();
    }
}
