package com.maislog.nextpad.core.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Where NextPad keeps its settings, session and backups of unsaved tabs.
 *
 * <ul>
 *   <li>Windows: {@code %APPDATA%\NextPad}</li>
 *   <li>macOS: {@code ~/Library/Application Support/NextPad}</li>
 *   <li>Linux: {@code $XDG_CONFIG_HOME/nextpad} (default {@code ~/.config/nextpad})</li>
 *   <li>Portable (a {@value #PORTABLE_MARKER} file next to the program, as in the portable zip):
 *       a {@code settings} folder next to the program, so it travels with it. Like Notepad++'s
 *       doLocalConf.xml. If that folder can't be written, the user folder is used instead.</li>
 * </ul>
 * The system property {@code nextpad.configDir} overrides all of this (used by tests).
 */
public final class AppPaths {

    public static final String PORTABLE_MARKER = "portable.txt";

    private AppPaths() {
    }

    public static Path configDir() {
        String override = System.getProperty("nextpad.configDir");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        Path portable = portableDir();
        if (portable != null) {
            return portable;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return appData != null ? Path.of(appData, "NextPad") : Path.of(home, "AppData", "Roaming", "NextPad");
        }
        if (os.contains("mac")) {
            return Path.of(home, "Library", "Application Support", "NextPad");
        }
        String xdg = System.getenv("XDG_CONFIG_HOME");
        return xdg != null && !xdg.isBlank() ? Path.of(xdg, "nextpad") : Path.of(home, ".config", "nextpad");
    }

    /** The settings folder of a portable copy, or null if this is not one (or it is read-only). */
    private static Path portableDir() {
        String appPath = System.getProperty("jpackage.app-path"); // set by the packaged launcher
        if (appPath == null) {
            return null;
        }
        Path programDir = Path.of(appPath).toAbsolutePath().getParent();
        if (programDir == null || !Files.isRegularFile(programDir.resolve(PORTABLE_MARKER))) {
            return null;
        }
        Path dir = programDir.resolve("settings");
        try {
            Files.createDirectories(dir);
            return Files.isWritable(dir) ? dir : null;
        } catch (Exception e) {
            return null;
        }
    }
}
