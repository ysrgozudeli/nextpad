package com.maislog.nextpad.core.document;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import com.maislog.nextpad.core.security.SecureNote;

import static org.junit.jupiter.api.Assertions.*;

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

    @Test
    void secureNoteSavesEncryptedAndLocksWithoutLosingChanges() throws Exception {
        Document doc = new Document("password: hunter2", Path.of("a.npsecret"));
        doc.setSecureKey(SecureNote.create("pw".toCharArray()));
        assertTrue(doc.isSecure());
        String file = doc.getFileContent();
        assertFalse(file.contains("hunter2"));

        doc.setModified(true);
        doc.lock(file);
        assertTrue(doc.isLocked());
        assertTrue(doc.isModified(), "unsaved changes are still unsaved");
        assertEquals("", doc.getContent(), "the text is not kept while locked");
        assertEquals(file, doc.getFileContent(), "saving a locked note writes what it holds");

        SecureNote.Opened opened = SecureNote.open(doc.getLockedContent(), "pw".toCharArray());
        doc.unlock(opened.key(), opened.text());
        assertFalse(doc.isLocked());
        assertEquals("password: hunter2", doc.getContent());
    }
}
