package com.maislog.nextpad.core.document;

import java.util.Arrays;
import java.util.Set;

/**
 * Supported programming languages and file types for syntax highlighting.
 */
public enum Language {
    PLAIN_TEXT("Plain Text", Set.of("txt")),
    JSON("JSON", Set.of("json")),
    XML("XML", Set.of("xml", "xsd", "xsl", "xslt")),
    YAML("YAML", Set.of("yaml", "yml")),
    JAVA("Java", Set.of("java")),
    JAVASCRIPT("JavaScript", Set.of("js", "mjs")),
    HTML("HTML", Set.of("html", "htm")),
    CSS("CSS", Set.of("css")),
    SQL("SQL", Set.of("sql")),
    PYTHON("Python", Set.of("py", "pyw"));

    private final String displayName;
    private final Set<String> extensions;

    Language(String displayName, Set<String> extensions) {
        this.displayName = displayName;
        this.extensions = extensions;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Set<String> getExtensions() {
        return extensions;
    }

    /**
     * Detects language from file extension.
     */
    public static Language detectFromExtension(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return PLAIN_TEXT;
        }

        int lastDot = fileName.lastIndexOf('.');
        if (lastDot == -1) {
            return PLAIN_TEXT;
        }

        String extension = fileName.substring(lastDot + 1).toLowerCase();

        return Arrays.stream(values())
                .filter(lang -> lang.getExtensions().contains(extension))
                .findFirst()
                .orElse(PLAIN_TEXT);
    }
}
