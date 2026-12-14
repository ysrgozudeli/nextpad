package com.maislog.nextpad.core.update;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A semantic version such as {@code 0.2.1} or {@code 1.0.0-beta.1}. A leading "v" (as in git tags)
 * is accepted. Releases sort after their pre-releases ({@code 1.0.0-beta < 1.0.0}).
 */
public record Version(int major, int minor, int patch, String qualifier) implements Comparable<Version> {

    private static final Pattern FORMAT = Pattern.compile("v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?");
    private static final String RESOURCE = "/nextpad-version.properties";

    /**
     * @throws IllegalArgumentException if the text is not a version
     */
    public static Version parse(String text) {
        Matcher m = FORMAT.matcher(text == null ? "" : text.strip());
        if (!m.matches()) {
            throw new IllegalArgumentException("Not a version: " + text);
        }
        return new Version(Integer.parseInt(m.group(1)),
                m.group(2) == null ? 0 : Integer.parseInt(m.group(2)),
                m.group(3) == null ? 0 : Integer.parseInt(m.group(3)),
                m.group(4));
    }

    /** The running NextPad's version, from the build (falls back to 0.0.0-dev when run from an IDE). */
    public static Version current() {
        try (InputStream in = Version.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                Properties p = new Properties();
                p.load(in);
                String value = p.getProperty("version", "");
                if (!value.isBlank() && !value.startsWith("${")) {
                    return parse(value);
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            // fall through
        }
        return new Version(0, 0, 0, "dev");
    }

    /** Pre-releases, snapshots and development builds. */
    public boolean isPreRelease() {
        return qualifier != null && !qualifier.isBlank();
    }

    @Override
    public int compareTo(Version other) {
        int c = Integer.compare(major, other.major);
        if (c == 0) {
            c = Integer.compare(minor, other.minor);
        }
        if (c == 0) {
            c = Integer.compare(patch, other.patch);
        }
        if (c == 0 && isPreRelease() != other.isPreRelease()) {
            c = isPreRelease() ? -1 : 1; // 1.0.0-beta < 1.0.0
        }
        if (c == 0 && isPreRelease()) {
            c = qualifier.compareTo(other.qualifier);
        }
        return c;
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch + (isPreRelease() ? "-" + qualifier : "");
    }
}
