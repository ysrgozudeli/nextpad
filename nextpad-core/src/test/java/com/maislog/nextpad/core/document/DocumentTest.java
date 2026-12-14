package com.maislog.nextpad.core.document;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DocumentTest {

    @Test
    void windowsFileKeepsCrLfAfterEditing() {
        Document doc = Document.fromFileText("one\r\ntwo\r\n", Path.of("a.txt"));
        assertEquals(Document.LineEnding.CRLF, doc.getLineEnding());
        assertEquals("one\ntwo\n", doc.getContent()); // as the editor holds it
        doc.setContent("one\ntwo\nthree\n");          // the editor writes back plain \n
        assertEquals("one\r\ntwo\r\nthree\r\n", doc.getContentForSave());
    }

    @Test
    void unixFileStaysLf() {
        Document doc = Document.fromFileText("one\ntwo", Path.of("a.txt"));
        assertEquals(Document.LineEnding.LF, doc.getLineEnding());
        assertEquals("one\ntwo", doc.getContentForSave());
    }

    @Test
    void newDocumentIsLf() {
        Document doc = new Document();
        doc.setContent("a\nb");
        assertEquals("a\nb", doc.getContentForSave());
    }
}
