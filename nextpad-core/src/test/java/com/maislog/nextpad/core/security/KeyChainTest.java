package com.maislog.nextpad.core.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KeyChainTest {

    private static final int FAST = 1_000; // tests don't need the real, slow key derivation

    @Test
    void notesOfTheCurrentGenerationOpenThroughTheChainAndWithThePassword() throws Exception {
        KeyChain.Unlocked chain = KeyChain.create("first".toCharArray(), FAST);
        String file = chain.newNoteKey().seal("db password: hunter2");

        assertFalse(file.contains("hunter2"));
        assertEquals(List.of(chain.keyId()), SecureNote.keyIds(file));
        SecureNote.Opened opened = SecureNote.open(file, chain);
        assertEquals("db password: hunter2", opened.text());
        assertEquals(chain.keyId(), opened.keyId());
        assertTrue(opened.key().isCurrentFor(chain));
        // The file and the password alone still open it, on any computer and in older NextPads.
        assertEquals("db password: hunter2", SecureNote.open(file, "first".toCharArray()).text());
    }

    @Test
    void afterTwoPasswordChangesTheCurrentPasswordOpensNotesOfEveryGeneration() throws Exception {
        KeyChain.Unlocked one = KeyChain.create("one".toCharArray(), FAST);
        String noteOne = one.newNoteKey().seal("from generation 1");
        KeyChain.Unlocked two = one.changePassword("two".toCharArray(), FAST);
        String noteTwo = two.newNoteKey().seal("from generation 2");
        KeyChain.Unlocked three = two.changePassword("three".toCharArray(), FAST);
        String noteThree = three.newNoteKey().seal("from generation 3");

        // Saved and read back, then unlocked with the current password only.
        KeyChain.Unlocked reopened = KeyChain.parse(three.chain().toJson()).unlock("three".toCharArray());
        assertEquals(2, reopened.chain().previousCount());
        assertEquals("from generation 1", SecureNote.open(noteOne, reopened).text());
        assertEquals("from generation 2", SecureNote.open(noteTwo, reopened).text());
        assertEquals("from generation 3", SecureNote.open(noteThree, reopened).text());
        assertEquals(one.keyId(), SecureNote.open(noteOne, reopened).keyId());

        // An old note moves to the current generation when it is saved again, keeping its text.
        SecureNote.Opened old = SecureNote.open(noteOne, reopened);
        assertFalse(old.key().isCurrentFor(reopened));
        String migrated = reopened.rewrap(old.key()).seal(old.text());
        assertEquals(List.of(reopened.keyId()), SecureNote.keyIds(migrated));
        assertEquals("from generation 1", SecureNote.open(migrated, "three".toCharArray()).text());
        assertThrows(SecureNote.WrongPasswordException.class, () -> SecureNote.open(migrated, "one".toCharArray()));
        // The old file itself still opens with its own password.
        assertEquals("from generation 1", SecureNote.open(noteOne, "one".toCharArray()).text());
    }

    @Test
    void onlyTheCurrentPasswordUnlocksTheChain() throws Exception {
        KeyChain.Unlocked two = KeyChain.create("one".toCharArray(), FAST).changePassword("two".toCharArray(), FAST);
        KeyChain chain = KeyChain.parse(two.chain().toJson());
        assertThrows(SecureNote.WrongPasswordException.class, () -> chain.unlock("one".toCharArray()));
        assertThrows(SecureNote.WrongPasswordException.class, () -> chain.unlock("wrong".toCharArray()));
        assertEquals(two.keyId(), chain.unlock("two".toCharArray()).keyId());
    }

    @Test
    void noPasswordIsWrittenAndIdsAreRandom() {
        KeyChain.Unlocked a = KeyChain.create("very-secret-pw".toCharArray(), FAST);
        KeyChain.Unlocked b = a.changePassword("other-secret-pw".toCharArray(), FAST);
        String json = b.chain().toJson();
        assertFalse(json.contains("very-secret-pw"));
        assertFalse(json.contains("other-secret-pw"));
        assertNotEquals(a.keyId(), b.keyId());
        assertNotEquals(a.keyId(), KeyChain.create("very-secret-pw".toCharArray(), FAST).keyId());
    }

    @Test
    void notesTheChainDoesNotKnowAreLeftToTheirPassword() throws Exception {
        KeyChain.Unlocked mine = KeyChain.create("pw".toCharArray(), FAST);
        String legacy = SecureNote.create("pw".toCharArray(), FAST).seal("from NextPad 0.9");
        String otherComputer = KeyChain.create("pw".toCharArray(), FAST).newNoteKey().seal("from another PC");

        assertNull(SecureNote.open(legacy, mine));
        assertNull(SecureNote.open(otherComputer, mine));
        assertEquals("from NextPad 0.9", SecureNote.open(legacy, "pw".toCharArray()).text());
        assertEquals("from another PC", SecureNote.open(otherComputer, "pw".toCharArray()).text());
        assertTrue(SecureNote.keyIds(legacy).isEmpty());
    }

    @Test
    void tamperedChainsAreRefused() throws Exception {
        KeyChain.Unlocked two = KeyChain.create("one".toCharArray(), FAST).changePassword("two".toCharArray(), FAST);
        String json = two.chain().toJson();
        JsonNode root = new ObjectMapper().readTree(json);

        // A flipped byte in an earlier password's entry: unlocking works, but that entry reports damage.
        String entryKey = root.path("previous").get(0).path("key").asText();
        String flipped = (entryKey.charAt(0) == 'A' ? "B" : "A") + entryKey.substring(1);
        KeyChain.Unlocked tampered = KeyChain.parse(json.replace(entryKey, flipped)).unlock("two".toCharArray());
        String oldId = root.path("previous").get(0).path("keyId").asText();
        assertThrows(IllegalArgumentException.class, () -> tampered.wrappingKey(oldId));

        assertThrows(IllegalArgumentException.class, () -> KeyChain.parse("not json"));
        assertThrows(IllegalArgumentException.class, () -> KeyChain.parse("{\"format\": \"other\"}"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> KeyChain.parse(json.replace("\"version\": 1", "\"version\": 7"))).getMessage().contains("newer"));
        assertThrows(IllegalArgumentException.class,
                () -> KeyChain.parse(json.replace("\"iterations\": " + FAST, "\"iterations\": 2000000000")));
    }

    @Test
    void generationNotesKeepEveryFieldOlderVersionsRead() throws Exception {
        String file = KeyChain.create("pw".toCharArray(), FAST).newNoteKey().seal("x");
        JsonNode root = new ObjectMapper().readTree(file);
        assertEquals("nextpad-secure-note", root.path("format").asText());
        assertEquals(1, root.path("version").asInt());
        JsonNode slot = root.path("keys").get(0);
        for (String field : List.of("type", "kdf", "iterations", "salt", "iv", "key")) {
            assertTrue(slot.has(field), field);
        }
        assertEquals("password", slot.path("type").asText());
    }

    @Test
    void slotsOfUnknownKindsSurviveARewrap() throws Exception {
        KeyChain.Unlocked chain = KeyChain.create("pw".toCharArray(), FAST);
        String recovery = "{\"type\":\"recovery\",\"something\":\"kept\"}";
        String file = chain.newNoteKey().seal("x").replace("\"keys\": [\n", "\"keys\": [\n    " + recovery + ",\n");
        KeyChain.Unlocked next = chain.changePassword("pw2".toCharArray(), FAST);
        SecureNote.Opened opened = SecureNote.open(file, next);
        String saved = next.rewrap(opened.key()).seal(opened.text());
        assertTrue(saved.contains(recovery), saved);
        assertEquals("x", SecureNote.open(saved, "pw2".toCharArray()).text());
    }

    @Test
    void fileWritesAtomicallyKeepsABackupAndMovesSafely(@TempDir Path dir) throws Exception {
        Path home = Files.createDirectory(dir.resolve("appdata"));
        Path synced = Files.createDirectory(dir.resolve("dropbox"));
        KeyChainFile file = new KeyChainFile(home);
        assertNull(file.read());

        KeyChain.Unlocked one = KeyChain.create("one".toCharArray(), FAST);
        file.write(one.chain());
        KeyChain.Unlocked two = one.changePassword("two".toCharArray(), FAST);
        file.write(two.chain());
        assertEquals(two.keyId(), file.read().currentKeyId());
        assertEquals(one.keyId(), KeyChain.parse(Files.readString(home.resolve(KeyChainFile.BACKUP_NAME))).currentKeyId());

        // A missing folder is never created: it means "not connected".
        KeyChainFile unplugged = new KeyChainFile(dir.resolve("usb-stick"));
        assertFalse(unplugged.folderAvailable());
        assertThrows(java.io.IOException.class, () -> unplugged.write(two.chain()));
        assertFalse(Files.exists(dir.resolve("usb-stick")));

        // Moving: refuses to overwrite unless asked, then verifies and removes the old copy.
        Files.writeString(synced.resolve(KeyChainFile.FILE_NAME), "something else");
        assertThrows(java.io.IOException.class, () -> file.moveTo(synced, false));
        assertTrue(file.exists(), "nothing moved");
        KeyChainFile moved = file.moveTo(synced, true);
        assertEquals(two.keyId(), moved.read().currentKeyId());
        assertFalse(file.exists());
        assertFalse(Files.exists(home.resolve(KeyChainFile.BACKUP_NAME)));

        Files.writeString(synced.resolve("keychain (conflicted copy 2026-12-20).json"), "{}");
        assertEquals(1, moved.conflictCopies().size());
    }
}
