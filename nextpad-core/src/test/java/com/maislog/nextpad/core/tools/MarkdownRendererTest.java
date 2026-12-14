package com.maislog.nextpad.core.tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownRendererTest {

    private final MarkdownRenderer renderer = new MarkdownRenderer();

    @Test
    void rendersBasicMarkdown() {
        String html = renderer.toHtml("# Title\n\nSome **bold** and `code`.");
        assertTrue(html.contains("<h1 id=\"title\">Title</h1>"), html);
        assertTrue(html.contains("<strong>bold</strong>"), html);
        assertTrue(html.contains("<code>code</code>"), html);
    }

    @Test
    void rendersGitHubExtras() {
        String html = renderer.toHtml("""
                | A | B |
                |---|---|
                | 1 | 2 |

                ~~gone~~

                - [x] done
                - [ ] todo

                See https://example.com
                """);
        assertTrue(html.contains("<table>"), html);
        assertTrue(html.contains("<del>gone</del>"), html);
        assertTrue(html.contains("type=\"checkbox\""), html);
        assertTrue(html.contains("checked"), html);
        assertTrue(html.contains("<a href=\"https://example.com\">"), html);
    }

    @Test
    void keepsFenceLanguageForMermaid() {
        String html = renderer.toHtml("```mermaid\ngraph TD\n  A --> B\n```\n");
        assertTrue(html.contains("<code class=\"language-mermaid\">"), html);
        assertTrue(html.contains("A --&gt; B"), html);
    }

    @Test
    void handlesEmptyAndNull() {
        assertEquals("", renderer.toHtml(""));
        assertEquals("", renderer.toHtml(null));
    }

    @Test
    void marksBlocksWithTheirSourceLine() {
        String html = renderer.toHtmlWithSourceLines("# Title\n\ntext\n\n- one\n- two\n\n```js\ncode\n```");
        assertTrue(html.contains("<h1 data-line=\"0\" id=\"title\">") || html.contains("<h1 id=\"title\" data-line=\"0\">"), html);
        assertTrue(html.contains("<p data-line=\"2\">text</p>"), html);
        assertTrue(html.contains("<li data-line=\"5\">two</li>"), html);
        assertTrue(html.contains("<pre data-line=\"7\">"), html);
    }
}
