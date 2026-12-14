package com.maislog.nextpad.core.update;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateCheckerTest {

    private static final String RELEASE_JSON = """
            {
              "tag_name": "v0.2.0",
              "html_url": "https://github.com/ysrgozudeli/nextpad/releases/tag/v0.2.0",
              "body": "Bug fixes",
              "assets": [
                {"name": "NextPad-0.2.0-windows-x64.msi", "browser_download_url": "https://example.test/win.msi"},
                {"name": "NextPad-0.2.0-macos-arm64.dmg", "browser_download_url": "https://example.test/mac-arm.dmg"},
                {"name": "NextPad-0.2.0-macos-x64.dmg", "browser_download_url": "https://example.test/mac-x64.dmg"},
                {"name": "NextPad-0.2.0-linux-amd64.deb", "browser_download_url": "https://example.test/linux.deb"},
                {"name": "NextPad-0.2.0-linux-x86_64.rpm", "browser_download_url": "https://example.test/linux.rpm"},
                {"name": "NextPad-0.2.0-windows-x64-portable.zip", "browser_download_url": "https://example.test/portable.zip"}
              ]
            }
            """;

    @Test
    void parsesVersions() {
        assertEquals(new Version(0, 1, 0, null), Version.parse("0.1.0"));
        assertEquals(new Version(1, 2, 3, null), Version.parse("v1.2.3"));
        assertEquals(new Version(2, 0, 0, null), Version.parse("2"));
        assertEquals(new Version(1, 0, 0, "beta.1"), Version.parse("1.0.0-beta.1"));
        assertEquals("0.1.0-SNAPSHOT", Version.parse("0.1.0-SNAPSHOT").toString());
        assertThrows(IllegalArgumentException.class, () -> Version.parse("latest"));
    }

    @Test
    void comparesVersions() {
        assertTrue(Version.parse("0.2.0").compareTo(Version.parse("0.1.9")) > 0);
        assertTrue(Version.parse("0.10.0").compareTo(Version.parse("0.9.0")) > 0); // numeric, not text
        assertTrue(Version.parse("1.0.0").compareTo(Version.parse("1.0.0-beta")) > 0);
        assertEquals(0, Version.parse("v1.0").compareTo(Version.parse("1.0.0")));
    }

    @Test
    void readsTheRunningVersionFromTheBuild() {
        Version current = Version.current();
        // In the Maven build the filtered resource provides the project version.
        assertFalse(current.toString().contains("${"), current.toString());
    }

    @Test
    void parsesARelease() throws Exception {
        UpdateChecker.Release release = UpdateChecker.parse(RELEASE_JSON);
        assertEquals(Version.parse("0.2.0"), release.version());
        assertEquals("v0.2.0", release.tag());
        assertEquals(6, release.assets().size());
        assertTrue(UpdateChecker.isNewer(release, Version.parse("0.1.0")));
        assertFalse(UpdateChecker.isNewer(release, Version.parse("0.2.0")));
    }

    @Test
    void picksTheInstallerForEachPlatform() throws Exception {
        UpdateChecker.Release release = UpdateChecker.parse(RELEASE_JSON);
        assertEquals("https://example.test/win.msi",
                UpdateChecker.installerFor(release, "Windows 11", "amd64").orElseThrow().downloadUrl());
        assertEquals("https://example.test/mac-arm.dmg",
                UpdateChecker.installerFor(release, "Mac OS X", "aarch64").orElseThrow().downloadUrl());
        assertEquals("https://example.test/mac-x64.dmg",
                UpdateChecker.installerFor(release, "Mac OS X", "x86_64").orElseThrow().downloadUrl());
        assertEquals("https://example.test/linux.deb",
                UpdateChecker.installerFor(release, "Linux", "amd64").orElseThrow().downloadUrl());
        assertEquals("https://example.test/linux.rpm",
                UpdateChecker.installerFor(release, "Linux", "amd64", true).orElseThrow().downloadUrl());
        UpdateChecker.Release noAssets = new UpdateChecker.Release(release.version(), "v0.2.0", "", "", List.of());
        assertTrue(UpdateChecker.installerFor(noAssets, "Linux", "amd64").isEmpty());
    }

    @Test
    void rejectsReleasesWithoutAVersionTag() {
        assertThrows(java.io.IOException.class, () -> UpdateChecker.parse("{\"tag_name\": \"nightly\"}"));
    }
}
