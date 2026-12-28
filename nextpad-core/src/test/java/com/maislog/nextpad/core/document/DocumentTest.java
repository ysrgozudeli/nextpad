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

    @Test
    void baselineIsTheTextAsOpenedAndMovesOnSave() {
        Document doc = Document.fromFileText("one\ntwo\n", Path.of("a.txt"));
        assertEquals("one\ntwo\n", doc.getBaseline(), "a file opens at what is on disk");

        doc.setContent("one\ntwo\nthree\n");
        assertTrue(doc.isModified());
        assertEquals("one\ntwo\n", doc.getBaseline(), "editing does not move the baseline");

        doc.markSaved();
        assertFalse(doc.isModified());
        assertEquals("one\ntwo\nthree\n", doc.getBaseline(), "saving moves the baseline");
    }

    @Test
    void hugeDocumentsAreNotTracked() {
        String small = "x".repeat(Document.MAX_TRACKED_CHARS);
        Document tracked = new Document(small, Path.of("a.txt"));
        assertEquals(small, tracked.getBaseline());

        Document huge = new Document(small + "y", Path.of("b.txt"));
        assertNull(huge.getBaseline(), "a second copy of a huge text is not kept");

        huge.markSaved();
        assertNull(huge.getBaseline());
        assertFalse(huge.isModified());
    }

    @Test
    void lockingForgetsTheBaselineAndUnlockingSetsItAgain() throws Exception {
        Document doc = new Document("secret text", Path.of("a.npsecret"));
        doc.setSecureKey(SecureNote.create("pw".toCharArray()));
        assertEquals("secret text", doc.getBaseline());

        String file = doc.getFileContent();
        doc.lock(file);
        assertNull(doc.getBaseline(), "a locked note keeps no text to compare against");

        SecureNote.Opened opened = SecureNote.open(file, "pw".toCharArray());
        doc.unlock(opened.key(), opened.text());
        assertEquals("secret text", doc.getBaseline());
    }

    @Test
    void originalBaselineStaysAcrossSaves() {
        Document doc = Document.fromFileText("one\ntwo\n", Path.of("a.txt"));
        assertSame(doc.getBaseline(), doc.getOriginalBaseline(), "no extra copy before the first save");

        doc.setContent("ONE\ntwo\n");
        doc.markSaved();
        assertEquals("ONE\ntwo\n", doc.getBaseline());
        assertEquals("one\ntwo\n", doc.getOriginalBaseline(), "the text as opened is kept");
    }

    @Test
    void restoredTabComparesAgainstTheFileOnDisk() {
        Document doc = new Document("edited\n", Path.of("a.txt")); // the backup's unsaved text
        doc.setBaseline("on disk\r\n");
        assertEquals("on disk\n", doc.getBaseline(), "CRLF is turned into LF, like the editor's text");
        assertEquals("on disk\n", doc.getOriginalBaseline());
        assertEquals("edited\n", doc.getContent());
    }
}
