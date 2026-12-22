package com.maislog.nextpad.core.importer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NotepadPlusPlusSessionTest {

    @TempDir
    Path dir;

    @Test
    void readsUntitledSavedAndEditedTabsAndSkipsMissingOnes() throws Exception {
        Path backups = Files.createDirectories(dir.resolve("backup"));
        Path untitled = Files.writeString(backups.resolve("new 53@2023-08-15_145601"), "hello");
        Path saved = Files.writeString(dir.resolve("notes.txt"), "on disk");
        Path edited = Files.writeString(dir.resolve("edited.sql"), "old");
        Path editedBackup = Files.writeString(backups.resolve("edited.sql@2024-01-01_000000"), "new");
        String xml = """
                <?xml version="1.0" encoding="UTF-8" ?>
                <NotepadPlus><Session activeView="0"><mainView activeIndex="0">
                  <File filename="new 53" backupFilePath="%s" encoding="-1" />
                  <File filename="%s" backupFilePath="" encoding="-1" />
                  <File filename="new 99" backupFilePath="%s" encoding="-1" />
                  <File filename="%s" backupFilePath="" encoding="-1" />
                </mainView><subView activeIndex="0">
                  <File filename="%s" backupFilePath="%s" encoding="-1" />
                </subView></Session></NotepadPlus>
                """.formatted(untitled, saved, backups.resolve("gone"), dir.resolve("deleted.txt"), edited, editedBackup);
        Path session = Files.writeString(dir.resolve("session.xml"), xml);

        List<NotepadPlusPlusSession.Tab> tabs = NotepadPlusPlusSession.read(session);

        assertEquals(3, tabs.size());
        assertEquals("new 53", tabs.get(0).name());
        assertNull(tabs.get(0).file());
        assertTrue(tabs.get(0).unsaved());
        assertEquals(untitled, tabs.get(0).source());

        assertEquals("notes.txt", tabs.get(1).name());
        assertEquals(saved, tabs.get(1).file());
        assertFalse(tabs.get(1).unsaved());

        assertEquals("edited.sql", tabs.get(2).name());
        assertEquals(edited, tabs.get(2).file());
        assertEquals(editedBackup, tabs.get(2).source());
        assertTrue(tabs.get(2).unsaved());
    }

    @Test
    void rejectsDoctypes() throws Exception {
        Path session = Files.writeString(dir.resolve("session.xml"),
                "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>");
        assertThrows(java.io.IOException.class, () -> NotepadPlusPlusSession.read(session));
    }

    @Test
    void decodesBomsUtf8AndAnsi() {
        assertEquals("çğ", NotepadPlusPlusSession.decode(bytes(0xEF, 0xBB, 0xBF, 0xC3, 0xA7, 0xC4, 0x9F)));
        assertEquals("ab", NotepadPlusPlusSession.decode(bytes(0xFF, 0xFE, 'a', 0, 'b', 0)));
        assertEquals("ab", NotepadPlusPlusSession.decode(bytes(0xFE, 0xFF, 0, 'a', 0, 'b')));
        assertEquals("ç", NotepadPlusPlusSession.decode("ç".getBytes(StandardCharsets.UTF_8)));
        assertFalse(NotepadPlusPlusSession.decode(bytes('a', 0xE7, 'b')).isEmpty()); // not UTF-8: ANSI, no exception
    }

    @Test
    void firstLineSkipsBlankLinesAndShortens() {
        assertEquals("SELECT 1", NotepadPlusPlusSession.firstLine("\n  \r\n  SELECT 1\nx", 40));
        assertEquals("abc…", NotepadPlusPlusSession.firstLine("abcdef", 3));
    }

    private static byte[] bytes(int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            b[i] = (byte) values[i];
        }
        return b;
    }
}
