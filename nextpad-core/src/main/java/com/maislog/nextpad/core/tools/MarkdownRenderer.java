package com.maislog.nextpad.core.tools;

import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.Block;
import org.commonmark.node.Document;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import java.util.List;

/**
 * Renders Markdown to HTML: CommonMark plus the GitHub extras people expect in a README
 * (tables, ~~strikethrough~~, task lists, bare-URL links, heading anchors for #links).
 *
 * <p>Raw HTML in the Markdown is passed through, like GitHub does; whoever displays the result
 * must not let it run scripts. Fenced code blocks keep their language as
 * {@code class="language-xxx"}, so a viewer can render {@code mermaid} blocks as diagrams.
 */
public class MarkdownRenderer {

    private static final List<Extension> EXTENSIONS = List.of(
            TablesExtension.create(),
            StrikethroughExtension.create(),
            TaskListItemsExtension.create(),
            AutolinkExtension.create(),
            HeadingAnchorExtension.create());

    private final Parser parser = Parser.builder().extensions(EXTENSIONS).build();
    private final HtmlRenderer renderer = HtmlRenderer.builder().extensions(EXTENSIONS).build();

    private final Parser lineParser = Parser.builder().extensions(EXTENSIONS)
            .includeSourceSpans(IncludeSourceSpans.BLOCKS).build();
    private final HtmlRenderer lineRenderer = HtmlRenderer.builder().extensions(EXTENSIONS)
            .attributeProviderFactory(context -> (node, tagName, attributes) -> {
                if (node instanceof Block && !(node instanceof Document) && !node.getSourceSpans().isEmpty()) {
                    attributes.put("data-line", String.valueOf(node.getSourceSpans().get(0).getLineIndex()));
                }
            })
            .build();

    /** Renders Markdown text to an HTML fragment (no {@code <html>}/{@code <body>}). */
    public String toHtml(String markdown) {
        return renderer.render(parser.parse(markdown == null ? "" : markdown));
    }

    /**
     * Like {@link #toHtml}, but every block element carries {@code data-line="n"}: the 0-based source line
     * it starts on. A preview uses it to scroll along with the editor.
     */
    public String toHtmlWithSourceLines(String markdown) {
        return lineRenderer.render(lineParser.parse(markdown == null ? "" : markdown));
    }
}
