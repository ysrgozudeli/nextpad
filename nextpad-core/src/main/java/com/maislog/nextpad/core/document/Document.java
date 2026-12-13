package com.maislog.nextpad.core.document;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Represents a text document in the editor.
 */
public class Document {
    private String content;
    private Path filePath;
    private Charset encoding;
    private LineEnding lineEnding;
    private boolean modified;
    private Language language;
    private String displayName;

    public Document() {
        this("", null);
    }

    public Document(String content, Path filePath) {
        this.content = Objects.requireNonNullElse(content, "");
        this.filePath = filePath;
        this.encoding = StandardCharsets.UTF_8;
        this.lineEnding = LineEnding.LF;
        this.modified = false;
        this.language = Language.PLAIN_TEXT;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        if (!Objects.equals(this.content, content)) {
            this.content = content;
            this.modified = true;
        }
    }

    public Path getFilePath() {
        return filePath;
    }

    public void setFilePath(Path filePath) {
        this.filePath = filePath;
    }

    public String getFileName() {
        if (filePath != null) {
            return filePath.getFileName().toString();
        }
        return displayName != null ? displayName : "Untitled";
    }

    /**
     * Sets the name shown for a document that has no file yet (e.g. "JWT decoded").
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public Charset getEncoding() {
        return encoding;
    }

    public void setEncoding(Charset encoding) {
        this.encoding = encoding;
    }

    public LineEnding getLineEnding() {
        return lineEnding;
    }

    public void setLineEnding(LineEnding lineEnding) {
        this.lineEnding = lineEnding;
    }

    public boolean isModified() {
        return modified;
    }

    public void setModified(boolean modified) {
        this.modified = modified;
    }

    public Language getLanguage() {
        return language;
    }

    public void setLanguage(Language language) {
        this.language = language;
    }

    public long getSize() {
        return content.getBytes(encoding).length;
    }

    public int getLineCount() {
        if (content.isEmpty()) {
            return 1;
        }
        return (int) content.lines().count();
    }

    public enum LineEnding {
        LF("\n", "LF"),
        CRLF("\r\n", "CRLF");

        private final String value;
        private final String displayName;

        LineEnding(String value, String displayName) {
            this.value = value;
            this.displayName = displayName;
        }

        public String getValue() {
            return value;
        }

        public String getDisplayName() {
            return displayName;
        }

        public static LineEnding detectFromContent(String content) {
            if (content.contains("\r\n")) {
                return CRLF;
            }
            return LF;
        }
    }
}
