package com.maislog.nextpad.core.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * The user's choices, stored as {@code settings.json} in {@link AppPaths#configDir()}. Meant to be
 * readable and safe to edit by hand; unknown keys are ignored and missing keys keep their defaults.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"showAllCharacters", "wordWrap", "showChangedLines", "editorFont", "autoCloseUnusedTabs", "autoCloseAfterDays", "secureNotesLockAfterSeconds"})
public class Settings {

    public static final int DEFAULT_AUTO_CLOSE_DAYS = 90;

    /** View > Show All Characters: spaces, tabs and line endings. */
    public boolean showAllCharacters = false;

    /** View > Word Wrap: long lines continue on the next row instead of scrolling sideways. */
    public boolean wordWrap = false;

    /**
     * View > Show Changed Lines: a stripe beside changed lines, orange until saved, then green. On by
     * default; the stripes are subtle and only appear once a tab has unsaved edits.
     */
    public boolean showChangedLines = true;

    /** The editor's font family; null (the default) uses the bundled JetBrains Mono. */
    public String editorFont = null;

    /** Close tabs that haven't been looked at for {@link #autoCloseAfterDays} (saved, unpinned files only). */
    public boolean autoCloseUnusedTabs = false;

    public int autoCloseAfterDays = DEFAULT_AUTO_CLOSE_DAYS;

    /** A secret is on screen only while it is being used: 30 seconds without typing or clicking locks it. */
    public static final int DEFAULT_SECURE_LOCK_SECONDS = 30;

    /** Secure notes lock themselves after this many seconds without typing, clicking or scrolling (0 = never). */
    public int secureNotesLockAfterSeconds = DEFAULT_SECURE_LOCK_SECONDS;

    /**
     * The folder of the secure notes' key chain ({@code keychain.json}), e.g. a synced folder shared by several
     * computers; null (the default) keeps it in the settings folder.
     */
    public String keyChainFolder = null;

    /** {@link #secureNotesLockAfterSeconds}, kept within 0 (never) or 10 seconds .. 24 hours. */
    public int secureLockSeconds() {
        return secureNotesLockAfterSeconds <= 0 ? 0 : Math.max(10, Math.min(24 * 3600, secureNotesLockAfterSeconds));
    }

    /** {@link #autoCloseAfterDays}, kept within 1 day .. 10 years whatever the file says. */
    public int autoCloseDays() {
        return Math.max(1, Math.min(3650, autoCloseAfterDays));
    }
}
