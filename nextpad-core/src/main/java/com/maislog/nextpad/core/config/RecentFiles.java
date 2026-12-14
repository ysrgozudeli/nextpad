package com.maislog.nextpad.core.config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A most-recent-first list of file paths without duplicates, e.g. File > Recent Files or the files
 * of the last session. Stored as one line per path, so it fits a single preferences value.
 */
public final class RecentFiles {

    /** Longest string java.util.prefs accepts for a value. */
    public static final int MAX_STORED_LENGTH = 8192;

    private final int capacity;
    private final List<Path> paths = new ArrayList<>();

    public RecentFiles(int capacity) {
        this.capacity = capacity;
    }

    /** Puts a file at the top (moving it there if it was already listed). */
    public void add(Path path) {
        Path normalized = normalize(path);
        paths.remove(normalized);
        paths.add(0, normalized);
        while (paths.size() > capacity) {
            paths.remove(paths.size() - 1);
        }
    }

    public void remove(Path path) {
        paths.remove(normalize(path));
    }

    public void clear() {
        paths.clear();
    }

    public List<Path> list() {
        return Collections.unmodifiableList(paths);
    }

    /** One path per line, cut off (whole lines) to fit a preferences value. */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (Path path : paths) {
            String line = path.toString();
            if (sb.length() + line.length() + 1 > MAX_STORED_LENGTH) {
                break;
            }
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    /** Reads {@link #encode()} output; blank or unreadable lines are skipped. */
    public static RecentFiles decode(String stored, int capacity) {
        RecentFiles recent = new RecentFiles(capacity);
        if (stored == null) {
            return recent;
        }
        List<String> lines = stored.lines().filter(l -> !l.isBlank()).toList();
        for (int i = lines.size() - 1; i >= 0; i--) { // add oldest first so the order is kept
            try {
                recent.add(Path.of(lines.get(i).strip()));
            } catch (RuntimeException ignored) {
                // not a valid path on this system
            }
        }
        return recent;
    }

    private static Path normalize(Path path) {
        return path.toAbsolutePath().normalize();
    }
}
