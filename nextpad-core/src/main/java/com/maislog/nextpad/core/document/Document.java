package com.maislog.nextpad.core.document;

import com.maislog.nextpad.core.security.SecureNote;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Represents a text document in the editor.
 */
public class Document {
    /**
     * Documents longer than this do not get change marks: keeping a second copy of the text to compare
     * against would cost too much memory. {@link #getBaseline()} is then null and nothing is marked.
     */
    public static final int MAX_TRACKED_CHARS = 4 * 1024 * 1024;

    private String content;
    private Path filePath;
    private Charset encoding;
    private LineEnding lineEnding;
    private boolean modified;
    private Language language;
    private String displayName;
    /** The text as of the last save or open: what "changed" is measured against. Null when not tracked. */
    private String baseline;
    /**
     * The text as it was when the document was opened, kept across saves: lines that differ from it but
     * not from {@link #baseline} were changed and saved in this session. The same String as the baseline
     * until the first save, so it costs nothing extra until then. Null when not tracked.
     */
    private String originalBaseline;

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
        this.baseline = tracked(this.content);
        this.originalBaseline = this.baseline;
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

    /**
     * The text to compare against for change marks: what was on disk the last time this document was
     * saved or opened. Null when the document is too large to track, or locked, so nothing is marked.
     */
    public String getBaseline() {
        return baseline;
    }

    /**
     * The text as it was when the document was opened, before any save in this session: what the
     * "changed and saved" marks are measured against. Null when not tracked.
     */
    public String getOriginalBaseline() {
        return originalBaseline;
    }

    /**
     * Sets what is on disk when it is not the editor's text, e.g. a tab restored with unsaved changes
     * from a backup: the file is the baseline, so the restored edits are marked. Also the original.
     */
    public void setBaseline(String diskText) {
        this.baseline = diskText == null ? null : tracked(diskText.replace("\r\n", "\n"));
        this.originalBaseline = this.baseline;
    }

    /** The document was just saved: its current text is the new baseline, and it is no longer modified. */
    public void markSaved() {
        this.baseline = tracked(content);
        this.modified = false;
    }

    /** The baseline to keep for a text: it or null when the text is too big to keep a second copy of. */
    private static String tracked(String text) {
        return text != null && text.length() <= MAX_TRACKED_CHARS ? text : null;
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

    /**
     * A document for text read from a file: remembers its line ending (CRLF if it has any) and keeps the
     * content with plain LF line ends, the way the editor holds it. {@link #getContentForSave()} puts
     * the original line ending back.
     */
    public static Document fromFileText(String text, Path filePath) {
        String raw = Objects.requireNonNullElse(text, "");
        Document document = new Document(raw.replace("\r\n", "\n"), filePath);
        document.setLineEnding(LineEnding.detectFromContent(raw));
        return document;
    }

    /** The content as it should be written to disk, with this document's line ending. */
    public String getContentForSave() {
        String text = content.replace("\r\n", "\n");
        return lineEnding == LineEnding.CRLF ? text.replace("\n", "\r\n") : text;
    }

    // ------------------------------------------------------------------ secure notes

    /** The key of an open (unlocked) secure note, or null. */
    private SecureNote.Key secureKey;
    /** The encrypted file content of a locked secure note, or null if it is not locked. */
    private String lockedContent;

    /** Whether this is an encrypted note (open or locked). */
    public boolean isSecure() {
        return secureKey != null || lockedContent != null;
    }

    /** Whether this is a locked secure note: its text is not in memory, only the encrypted file content. */
    public boolean isLocked() {
        return lockedContent != null;
    }

    /** The key of an open secure note, or null (locked or not secure). */
    public SecureNote.Key getSecureKey() {
        return secureKey;
    }

    /** Makes this an open secure note with the given key (null: an ordinary document again). */
    public void setSecureKey(SecureNote.Key key) {
        this.secureKey = key;
    }

    /**
     * Locks the note: keeps only its encrypted file content and forgets the text and key. The modified
     * flag stays, so unsaved changes are still saved (encrypted) or asked about.
     */
    public void lock(String encryptedContent) {
        this.lockedContent = Objects.requireNonNull(encryptedContent);
        this.secureKey = null;
        this.content = "";
        this.baseline = null; // the text is gone, so there is nothing to compare against
        this.originalBaseline = null;
    }

    /** Unlocks the note with its key and text (as read from the file; CRLF is turned into LF). */
    public void unlock(SecureNote.Key key, String text) {
        this.secureKey = Objects.requireNonNull(key);
        this.lockedContent = null;
        this.content = Objects.requireNonNullElse(text, "").replace("\r\n", "\n");
        this.baseline = tracked(this.content);
        this.originalBaseline = this.baseline;
    }

    /** The encrypted content of a locked note, or null. */
    public String getLockedContent() {
        return lockedContent;
    }

    /**
     * What to write to the file: the encrypted note for a secure note (locked or open), else
     * {@link #getContentForSave()}.
     */
    public String getFileContent() {
        if (lockedContent != null) {
            return lockedContent;
        }
        return secureKey != null ? secureKey.seal(getContentForSave()) : getContentForSave();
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
