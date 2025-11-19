package com.maislog.nextpad.core.config;

/**
 * User preferences and settings.
 */
public class Preferences {
    private String fontFamily;
    private int fontSize;
    private Theme theme;
    private int tabSize;
    private boolean softWrap;
    private boolean autoSave;
    private boolean showLineNumbers;
    private boolean autoIndent;

    public Preferences() {
        // Default values
        this.fontFamily = "Consolas";
        this.fontSize = 14;
        this.theme = Theme.LIGHT;
        this.tabSize = 4;
        this.softWrap = false;
        this.autoSave = false;
        this.showLineNumbers = true;
        this.autoIndent = true;
    }

    public String getFontFamily() {
        return fontFamily;
    }

    public void setFontFamily(String fontFamily) {
        this.fontFamily = fontFamily;
    }

    public int getFontSize() {
        return fontSize;
    }

    public void setFontSize(int fontSize) {
        this.fontSize = fontSize;
    }

    public Theme getTheme() {
        return theme;
    }

    public void setTheme(Theme theme) {
        this.theme = theme;
    }

    public int getTabSize() {
        return tabSize;
    }

    public void setTabSize(int tabSize) {
        this.tabSize = tabSize;
    }

    public boolean isSoftWrap() {
        return softWrap;
    }

    public void setSoftWrap(boolean softWrap) {
        this.softWrap = softWrap;
    }

    public boolean isAutoSave() {
        return autoSave;
    }

    public void setAutoSave(boolean autoSave) {
        this.autoSave = autoSave;
    }

    public boolean isShowLineNumbers() {
        return showLineNumbers;
    }

    public void setShowLineNumbers(boolean showLineNumbers) {
        this.showLineNumbers = showLineNumbers;
    }

    public boolean isAutoIndent() {
        return autoIndent;
    }

    public void setAutoIndent(boolean autoIndent) {
        this.autoIndent = autoIndent;
    }

    public enum Theme {
        LIGHT("Light"),
        DARK("Dark"),
        MIDNIGHT("Midnight");

        private final String displayName;

        Theme(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }
}
