package com.maislog.nextpad.ui.preview;

/**
 * Live Mermaid diagram preview, rendered by the bundled mermaid.js inside a WebView.
 * Works offline. Ctrl+scroll zooms the diagram.
 */
public class MermaidPreview extends WebPreview {

    public MermaidPreview() {
        super("/mermaid/preview.html");
        getStyleClass().add("mermaid-preview");
    }

    @Override
    protected void render(String text) {
        engine.executeScript("render(" + toJsString(text) + ")");
    }
}
