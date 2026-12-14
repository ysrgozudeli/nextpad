package com.maislog.nextpad.ui.preview;

import com.maislog.nextpad.core.tools.MarkdownRenderer;
import netscape.javascript.JSObject;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Live Markdown preview (GitHub-flavoured), rendered in a WebView. Relative images and links
 * resolve against the document's folder, ```mermaid blocks become diagrams, and clicked links
 * are handed to {@code linkOpener} instead of navigating the preview. Ctrl+scroll zooms.
 */
public class MarkdownPreview extends WebPreview {

    private final MarkdownRenderer renderer = new MarkdownRenderer();
    private final Supplier<Path> documentPath;
    private final LinkBridge bridge; // kept in a field: the page only holds a weak reference

    /**
     * @param documentPath the file being previewed (null while unsaved); read on every render, so Save As is picked up
     * @param linkOpener   receives the absolute URL of every clicked link (http, https, mailto, file, ...)
     */
    public MarkdownPreview(Supplier<Path> documentPath, Consumer<String> linkOpener) {
        super("/markdown/preview.html");
        getStyleClass().add("markdown-preview");
        this.documentPath = documentPath;
        this.bridge = new LinkBridge(linkOpener);
    }

    @Override
    protected void onPageLoaded() {
        ((JSObject) engine.executeScript("window")).setMember("nextpad", bridge);
    }

    @Override
    protected void render(String text) {
        Path path = documentPath.get();
        Path folder = path == null ? null : path.toAbsolutePath().getParent();
        String base = folder == null ? "" : folder.toUri().toString();
        engine.executeScript("render(" + toJsString(renderer.toHtml(text)) + ", " + toJsString(base) + ")");
    }

    /** Called from the page's JavaScript. Must be public for the WebView to see it. */
    public static final class LinkBridge {
        private static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;
        private static final Map<String, String> IMAGE_TYPES = Map.of(
                "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg", "gif", "image/gif",
                "svg", "image/svg+xml", "webp", "image/webp", "bmp", "image/bmp", "ico", "image/x-icon");

        private final Consumer<String> linkOpener;
        /** file URL -> (last modified, data URI), so re-renders while typing don't re-read images. */
        private final Map<String, Map.Entry<FileTime, String>> imageCache = new HashMap<>();

        LinkBridge(Consumer<String> linkOpener) {
            this.linkOpener = linkOpener;
        }

        public void openLink(String url) {
            if (linkOpener != null && url != null && !url.isBlank()) {
                linkOpener.accept(url);
            }
        }

        /** A local image as a data: URI, or null if it isn't a readable image file. */
        public String imageData(String fileUrl) {
            try {
                Path path = Path.of(URI.create(fileUrl.replaceFirst("[?#].*$", "")));
                String name = path.getFileName() == null ? "" : path.getFileName().toString();
                String type = IMAGE_TYPES.get(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
                if (type == null || !Files.isRegularFile(path) || Files.size(path) > MAX_IMAGE_BYTES) {
                    return null;
                }
                FileTime modified = Files.getLastModifiedTime(path);
                Map.Entry<FileTime, String> cached = imageCache.get(fileUrl);
                if (cached != null && cached.getKey().equals(modified)) {
                    return cached.getValue();
                }
                String data = "data:" + type + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(path));
                imageCache.put(fileUrl, Map.entry(modified, data));
                return data;
            } catch (IOException | RuntimeException e) {
                return null; // broken image, like a browser would show
            }
        }
    }
}
