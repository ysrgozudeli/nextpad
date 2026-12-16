package com.maislog.nextpad.core.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * The user's choices, stored as {@code settings.json} in {@link AppPaths#configDir()}. Meant to be
 * readable and safe to edit by hand; unknown keys are ignored and missing keys keep their defaults.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonPropertyOrder({"showAllCharacters", "wordWrap", "autoCloseUnusedTabs", "autoCloseAfterDays"})
public class Settings {

    public static final int DEFAULT_AUTO_CLOSE_DAYS = 90;

    /** View > Show All Characters: spaces, tabs and line endings. */
    public boolean showAllCharacters = false;

    /** View > Word Wrap: long lines continue on the next row instead of scrolling sideways. */
    public boolean wordWrap = false;

    /** Close tabs that haven't been looked at for {@link #autoCloseAfterDays} (saved, unpinned files only). */
    public boolean autoCloseUnusedTabs = false;

    public int autoCloseAfterDays = DEFAULT_AUTO_CLOSE_DAYS;

    /** {@link #autoCloseAfterDays}, kept within 1 day .. 10 years whatever the file says. */
    public int autoCloseDays() {
        return Math.max(1, Math.min(3650, autoCloseAfterDays));
    }
}
