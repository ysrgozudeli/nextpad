package com.maislog.nextpad.core.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Finds the latest NextPad release on GitHub and the installer that fits this computer.
 *
 * <p>Release assets are named {@code NextPad-<version>-<platform>.<ext>}:
 * {@code windows-x64.msi}, {@code macos-arm64.dmg}, {@code macos-x64.dmg}, {@code linux-amd64.deb},
 * {@code linux-x86_64.rpm} (plus a {@code windows-x64-portable.zip} that is never offered automatically).
 * Only the public GitHub API is contacted; nothing about the user is sent.
 */
public final class UpdateChecker {

    public static final String RELEASES_PAGE = "https://github.com/ysrgozudeli/nextpad/releases";
    private static final String LATEST_RELEASE = "https://api.github.com/repos/ysrgozudeli/nextpad/releases/latest";

    public record Asset(String name, String downloadUrl) {
    }

    public record Release(Version version, String tag, String pageUrl, String notes, List<Asset> assets) {
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** Asks GitHub for the latest published release. */
    public Release fetchLatest() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(LATEST_RELEASE))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NextPad-update-check")
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            throw new IOException("No release has been published yet.");
        }
        if (response.statusCode() != 200) {
            throw new IOException("GitHub answered with HTTP " + response.statusCode() + ".");
        }
        return parse(response.body());
    }

    /** Reads a GitHub "release" JSON object. */
    public static Release parse(String json) throws IOException {
        JsonNode root = new ObjectMapper().readTree(json);
        String tag = root.path("tag_name").asText("");
        List<Asset> assets = new ArrayList<>();
        for (JsonNode a : root.path("assets")) {
            assets.add(new Asset(a.path("name").asText(), a.path("browser_download_url").asText()));
        }
        try {
            return new Release(Version.parse(tag), tag, root.path("html_url").asText(RELEASES_PAGE),
                    root.path("body").asText(""), List.copyOf(assets));
        } catch (IllegalArgumentException e) {
            throw new IOException("The latest release has an unexpected tag: " + tag, e);
        }
    }

    /** Whether the release is newer than the running version. */
    public static boolean isNewer(Release release, Version current) {
        return release.version().compareTo(current) > 0;
    }

    /** The installer for the given OS/architecture (as in {@code os.name} / {@code os.arch}), if published. */
    public static Optional<Asset> installerFor(Release release, String osName, String osArch) {
        return installerFor(release, osName, osArch, false);
    }

    /**
     * The installer for the given OS/architecture; on Linux {@code rpmBased} picks the .rpm
     * (Fedora, RHEL, openSUSE...) instead of the .deb.
     */
    public static Optional<Asset> installerFor(Release release, String osName, String osArch, boolean rpmBased) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = osArch.toLowerCase(Locale.ROOT);
        String suffix;
        if (os.contains("win")) {
            suffix = "-windows-x64.msi";
        } else if (os.contains("mac")) {
            suffix = arch.contains("aarch64") || arch.contains("arm") ? "-macos-arm64.dmg" : "-macos-x64.dmg";
        } else {
            suffix = rpmBased ? "-linux-x86_64.rpm" : "-linux-amd64.deb";
        }
        return release.assets().stream().filter(a -> a.name().endsWith(suffix)).findFirst();
    }

    /** The installer for this computer, if published. */
    public static Optional<Asset> installerForThisComputer(Release release) {
        return installerFor(release, System.getProperty("os.name", ""), System.getProperty("os.arch", ""),
                isRpmBasedLinux());
    }

    /** Fedora, RHEL, CentOS, openSUSE and relatives install .rpm packages. */
    static boolean isRpmBasedLinux() {
        for (String marker : new String[]{"/etc/redhat-release", "/etc/fedora-release", "/etc/SuSE-release"}) {
            if (java.nio.file.Files.exists(java.nio.file.Path.of(marker))) {
                return true;
            }
        }
        try {
            String osRelease = java.nio.file.Files.readString(java.nio.file.Path.of("/etc/os-release")).toLowerCase(Locale.ROOT);
            return osRelease.contains("rhel") || osRelease.contains("fedora") || osRelease.contains("suse");
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
