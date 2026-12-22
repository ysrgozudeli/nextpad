package com.maislog.nextpad.core.importer;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the tabs of a Notepad++ session ({@code %APPDATA%\Notepad++\session.xml}) so they can be imported.
 * Notepad++ keeps unsaved tabs (and unsaved edits of files) only in its {@code backup} folder; this class never
 * writes to any of its files.
 */
public final class NotepadPlusPlusSession {

    /** Larger files are listed but not opened by default (logs, dumps). */
    public static final long LARGE_FILE_BYTES = 20L * 1024 * 1024;

    private NotepadPlusPlusSession() {
    }

    /**
     * One Notepad++ tab.
     *
     * @param name       the tab name ("new 53", or the file name)
     * @param file       the file on disk, or null for an untitled tab
     * @param backup     Notepad++'s copy of unsaved text, or null if the tab has no unsaved changes
     * @param source     what is read on import: the backup if there is one, else the file
     * @param size       size of the source in bytes
     * @param modified   when the source was last changed (epoch millis)
     */
    public record Tab(String name, Path file, Path backup, Path source, long size, long modified) {

        /** The tab has text that exists only in Notepad++'s backup (untitled, or unsaved edits of a file). */
        public boolean unsaved() {
            return backup != null;
        }

        public boolean large() {
            return size > LARGE_FILE_BYTES;
        }
    }

    /** {@code %APPDATA%\Notepad++\session.xml}, or null if this is not Windows or there is none. */
    public static Path defaultSessionFile() {
        String appData = System.getenv("APPDATA");
        if (appData == null) {
            return null;
        }
        Path session = Path.of(appData, "Notepad++", "session.xml");
        return Files.isRegularFile(session) ? session : null;
    }

    /** The tabs of both views, in Notepad++'s order. Tabs whose text can no longer be found are left out. */
    public static List<Tab> read(Path sessionFile) throws IOException {
        org.w3c.dom.Document xml;
        try (InputStream in = Files.newInputStream(sessionFile)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null); // report through the exception, not on stderr
            xml = builder.parse(in);
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException e) {
            throw new IOException("Not a Notepad++ session file: " + e.getMessage(), e);
        }
        List<Tab> tabs = new ArrayList<>();
        NodeList files = xml.getElementsByTagName("File");
        for (int i = 0; i < files.getLength(); i++) {
            Element file = (Element) files.item(i);
            Tab tab = toTab(file.getAttribute("filename"), file.getAttribute("backupFilePath"));
            if (tab != null) {
                tabs.add(tab);
            }
        }
        return tabs;
    }

    private static Tab toTab(String filename, String backupPath) {
        if (filename == null || filename.isBlank()) {
            return null;
        }
        Path file = null;
        String name = filename;
        try {
            Path asPath = Path.of(filename);
            if (asPath.isAbsolute()) {
                file = asPath;
                name = asPath.getFileName() == null ? filename : asPath.getFileName().toString();
            }
        } catch (java.nio.file.InvalidPathException notAPath) {
            // an untitled tab whose name is not a valid path: keep it as a name
        }
        Path backup = null;
        if (backupPath != null && !backupPath.isBlank()) {
            try {
                Path p = Path.of(backupPath);
                backup = Files.isRegularFile(p) ? p : null;
            } catch (java.nio.file.InvalidPathException ignored) {
                // no usable backup
            }
        }
        Path source = backup != null ? backup : (file != null && Files.isRegularFile(file) ? file : null);
        if (source == null) {
            return null; // an untitled tab without backup, or a file that is gone
        }
        long size;
        long modified;
        try {
            size = Files.size(source);
            modified = Files.getLastModifiedTime(source).toMillis();
        } catch (IOException e) {
            return null;
        }
        return new Tab(name, file, backup, source, size, modified);
    }

    /**
     * Decodes text the way Notepad++ may have written it: a BOM (UTF-8, UTF-16 LE/BE) wins; else UTF-8 if the
     * bytes are valid UTF-8; else the system's ANSI code page.
     */
    public static String decode(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            return new String(bytes, ansiCharset());
        }
    }

    /** The first non-blank line of a tab's text, for the import list (at most {@code max} characters). */
    public static String firstLine(String text, int max) {
        for (String line : text.split("\\R", 50)) {
            String t = line.strip();
            if (!t.isEmpty()) {
                return t.length() > max ? t.substring(0, max) + "…" : t;
            }
        }
        return "";
    }

    private static Charset ansiCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding", "windows-1252"));
        } catch (RuntimeException e) {
            return Charset.forName("windows-1252");
        }
    }
}
