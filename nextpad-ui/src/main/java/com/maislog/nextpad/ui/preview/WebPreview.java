package com.maislog.nextpad.ui.preview;

import javafx.animation.PauseTransition;
import javafx.concurrent.Worker;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.util.Duration;

import java.net.URL;

/**
 * A live preview of the editor text, rendered by a bundled HTML page inside a WebView.
 * Re-renders shortly after the user stops typing; Ctrl+scroll zooms.
 */
public abstract class WebPreview extends StackPane {

    private static final double MIN_ZOOM = 0.25;
    private static final double MAX_ZOOM = 4.0;

    protected final WebView webView = new WebView();
    protected final WebEngine engine = webView.getEngine();
    private final PauseTransition debounce = new PauseTransition(Duration.millis(300));
    private boolean pageLoaded;
    private String pendingText;

    protected WebPreview(String pageResource) {
        webView.setContextMenuEnabled(false);
        getChildren().add(webView);

        engine.getLoadWorker().stateProperty().addListener((obs, oldState, state) -> {
            if (state == Worker.State.SUCCEEDED) {
                pageLoaded = true;
                onPageLoaded();
                flush();
            }
        });
        URL page = WebPreview.class.getResource(pageResource);
        if (page == null) {
            throw new IllegalStateException("Missing resource " + pageResource);
        }
        engine.load(page.toExternalForm());

        debounce.setOnFinished(e -> flush());

        webView.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.isControlDown()) {
                double factor = e.getDeltaY() > 0 ? 1.1 : 1 / 1.1;
                webView.setZoom(Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, webView.getZoom() * factor)));
                e.consume();
            }
        });
    }

    /** Schedules a re-render shortly after the user stops typing. */
    public void setText(String text) {
        pendingText = text;
        debounce.playFromStart();
    }

    /** Renders immediately (or as soon as the page has loaded). */
    public void renderNow(String text) {
        pendingText = text;
        debounce.stop();
        flush();
    }

    protected boolean isPageLoaded() {
        return pageLoaded;
    }

    /** Called once the page has loaded, before the first render. */
    protected void onPageLoaded() {
    }

    /** Renders the editor text; the page has loaded. */
    protected abstract void render(String text);

    private void flush() {
        if (!pageLoaded || pendingText == null) {
            return;
        }
        String text = pendingText;
        pendingText = null;
        render(text);
    }

    /** Encodes text as a JavaScript string literal. */
    static String toJsString(String text) {
        StringBuilder sb = new StringBuilder(text.length() + 16).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case ' ' -> sb.append("\\u2028");
                case ' ' -> sb.append("\\u2029");
                default -> {
                    if (c < 0x20 || c == '<') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
