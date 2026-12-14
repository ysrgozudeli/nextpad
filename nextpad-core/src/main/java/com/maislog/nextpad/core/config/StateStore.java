package com.maislog.nextpad.core.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Reads and writes the files in the settings folder:
 * <pre>
 *   settings.json    the user's choices ({@link Settings})
 *   session.json     open tabs, window, recent files ({@link SessionState})
 *   backup/          unsaved content of open tabs, one file per tab
 * </pre>
 * Every write goes to a temporary file first and then replaces the old one, so a crash or power cut
 * never leaves a half-written file behind.
 */
public class StateStore {

    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final Path dir;

    public StateStore(Path dir) {
        this.dir = dir;
    }

    public Path dir() {
        return dir;
    }

    public Path settingsFile() {
        return dir.resolve("settings.json");
    }

    public Path sessionFile() {
        return dir.resolve("session.json");
    }

    public Path backupDir() {
        return dir.resolve("backup");
    }

    /** Whether NextPad has stored anything here yet (false on the first run of this version). */
    public boolean exists() {
        return Files.exists(settingsFile()) || Files.exists(sessionFile());
    }

    /** The settings, or defaults if there is no file or it can't be read. */
    public Settings loadSettings() {
        return read(settingsFile(), Settings.class, new Settings());
    }

    /** The last session, or an empty one if there is no file or it can't be read. */
    public SessionState loadSession() {
        return read(sessionFile(), SessionState.class, new SessionState());
    }

    public void saveSettings(Settings settings) throws IOException {
        writeAtomically(settingsFile(), toJson(settings));
    }

    public void saveSession(SessionState session) throws IOException {
        writeAtomically(sessionFile(), toJson(session));
    }

    /** JSON text of a settings or session object (so callers can skip writing when nothing changed). */
    public static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value) + System.lineSeparator();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Writes unsaved tab content to the backup folder. Pass the tab's existing backup name, or null for a new one. */
    public String writeBackup(String name, String content) throws IOException {
        String file = name != null ? name : UUID.randomUUID() + ".txt";
        writeAtomically(backupDir().resolve(file), content);
        return file;
    }

    /** The content of a backup, or null if it is missing or unreadable. */
    public String readBackup(String name) {
        if (name == null || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return null;
        }
        try {
            return Files.readString(backupDir().resolve(name), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** Deletes backups no open tab refers to any more. */
    public void deleteBackupsExcept(Collection<String> keep) {
        Set<String> wanted = new HashSet<>(keep);
        if (!Files.isDirectory(backupDir())) {
            return;
        }
        try (Stream<Path> files = Files.list(backupDir())) {
            files.filter(f -> !wanted.contains(f.getFileName().toString())).forEach(f -> {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // try again next time
                }
            });
        } catch (IOException ignored) {
            // nothing to clean
        }
    }

    private static <T> T read(Path file, Class<T> type, T fallback) {
        if (!Files.isRegularFile(file)) {
            return fallback;
        }
        try {
            T value = JSON.readValue(file.toFile(), type);
            return value != null ? value : fallback;
        } catch (IOException e) {
            return fallback; // broken file: start fresh rather than fail to start
        }
    }

    private static void writeAtomically(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, content, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
