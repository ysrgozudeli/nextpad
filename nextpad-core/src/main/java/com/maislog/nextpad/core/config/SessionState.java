package com.maislog.nextpad.core.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

/**
 * What NextPad remembers between runs, stored as {@code session.json}: the window, the open tabs with
 * where you were in each, recent files and folders. Written by the app; not meant for hand editing.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionState {

    public WindowState window;
    public List<TabState> tabs = new ArrayList<>();
    public int selectedTab = -1;

    /** File > Recent Files, newest first. */
    public List<String> recentFiles = new ArrayList<>();
    /** Closed tabs (files), newest first, for Ctrl+Shift+T. */
    public List<String> recentlyClosed = new ArrayList<>();
    public String lastFolder;

    public long updateLastCheck;
    public String updateSkipVersion;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WindowState {
        public double x;
        public double y;
        public double width;
        public double height;
        public boolean maximized;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    public static class TabState {
        /** The file, or null for an untitled tab. */
        public String path;
        /** Tab name of an untitled tab ("Untitled 3"). */
        public String name;
        /** "text" or "drawing". */
        public String kind = "text";
        /** File name in the backup folder holding unsaved content, or null if the tab had no unsaved changes. */
        public String backup;
        /** "CRLF" if the file uses Windows line endings (needed when its content comes from a backup). */
        public String lineEnding;
        public int caret;
        /** Line at the top of the editor (0-based, fractional). */
        public double scrollLine;
        /** "MARKDOWN" or "MERMAID" if a preview was open next to it. */
        public String preview;
        /** Editor font size, if zoomed (0 = default). */
        public double fontSize;
        /** When the tab was last looked at (epoch millis). */
        public long lastViewed;
        public boolean pinned;
    }
}
