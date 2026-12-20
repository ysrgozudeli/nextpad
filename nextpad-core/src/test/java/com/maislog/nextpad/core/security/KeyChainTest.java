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
        String recovery = "{\"type\":\"hardware-key\",\"something\":\"kept\"}";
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

    // ------------------------------------------------------------------ recovery key

    @Test
    void recoveryKeysAreReadableAndForgivingToType() {
        String key = RecoveryKey.generate();
        assertTrue(key.matches("[0-9A-HJKMNP-TV-Z]{5}(-[0-9A-HJKMNP-TV-Z]{5}){4}"), key);
        String typed = key.toLowerCase().replace("-", " ").replace('0', 'o').replace('1', 'l');
        assertEquals(RecoveryKey.normalize(key), RecoveryKey.normalize(typed));
        assertNull(RecoveryKey.normalize("too short"));
        assertNull(RecoveryKey.normalize(key + "X"));
        assertNotEquals(RecoveryKey.generate(), RecoveryKey.generate());
    }

    @Test
    void aRecoveryKeyOpensNotesAnywhereAndUnlocksTheChain() throws Exception {
        KeyChain.Unlocked chain = KeyChain.create("pw".toCharArray(), FAST);
        KeyChain.NewRecoveryKey created = chain.createRecoveryKey(FAST);
        KeyChain.Unlocked withRecovery = created.chain();
        String recovery = created.text();
        String json = withRecovery.chain().toJson();
        assertFalse(json.contains(recovery) || json.contains(RecoveryKey.normalize(recovery)), "the key's text is never stored");
        assertTrue(KeyChain.parse(json).hasRecovery());
        assertNotNull(KeyChain.parse(json).recoveryCreated());

        String note = withRecovery.newNoteKey().seal("prod root: s3cret");
        assertTrue(SecureNote.hasRecoverySlot(note));
        // Another computer, another password: the file and the recovery key are enough.
        assertEquals("prod root: s3cret", SecureNote.openWithRecovery(note, recovery.toLowerCase().replace("-", " ")).text());
        assertNull(SecureNote.openWithRecovery(note, RecoveryKey.generate()));
        assertEquals("prod root: s3cret", SecureNote.open(note, "pw".toCharArray()).text());

        // Password forgotten: the recovery key unlocks the key chain, a new password keeps every generation.
        String oldNote = withRecovery.newNoteKey().seal("generation 1");
        KeyChain.Unlocked recovered = KeyChain.parse(json).unlockWithRecovery(recovery);
        KeyChain.Unlocked reset = recovered.changePassword("new pw".toCharArray(), FAST);
        KeyChain reread = KeyChain.parse(reset.chain().toJson());
        assertEquals("generation 1", SecureNote.open(oldNote, reread.unlock("new pw".toCharArray())).text());
        // ...and the recovery key still works after the password change.
        assertEquals(reset.keyId(), reread.unlockWithRecovery(recovery).keyId());
        assertEquals(KeyChain.parse(json).recoveryCreated(), reread.recoveryCreated(), "the date stays");
        assertThrows(SecureNote.WrongPasswordException.class, () -> reread.unlockWithRecovery(RecoveryKey.generate()));
        assertThrows(SecureNote.WrongPasswordException.class,
                () -> KeyChain.create("x".toCharArray(), FAST).chain().unlockWithRecovery(recovery));
    }

    @Test
    void notesWithoutTheRecoverySlotGetItOnTheirNextSave() throws Exception {
        KeyChain.Unlocked chain = KeyChain.create("pw".toCharArray(), FAST);
        String before = chain.newNoteKey().seal("older note");
        KeyChain.NewRecoveryKey created = chain.createRecoveryKey(FAST);

        SecureNote.Opened opened = SecureNote.open(before, created.chain());
        assertFalse(opened.key().isCurrentFor(created.chain()), "missing the recovery slot");
        String saved = created.chain().rewrap(opened.key()).seal(opened.text());
        assertTrue(SecureNote.open(saved, created.chain()).key().isCurrentFor(created.chain()));
        assertEquals("older note", SecureNote.openWithRecovery(saved, created.text()).text());
    }

    @Test
    void aNewRecoveryKeyRetiresTheOldOneButKeepsAnotherComputers() throws Exception {
        KeyChain.NewRecoveryKey first = KeyChain.create("pw".toCharArray(), FAST).createRecoveryKey(FAST);
        KeyChain.NewRecoveryKey otherPc = KeyChain.create("other".toCharArray(), FAST).createRecoveryKey(FAST);
        // A note from the other computer, switched to this computer's password: it keeps the other recovery slot.
        SecureNote.Opened foreign = SecureNote.openWithRecovery(otherPc.chain().newNoteKey().seal("shared"), otherPc.text());
        String adopted = first.chain().rewrap(foreign.key()).seal(foreign.text());
        assertEquals("shared", SecureNote.openWithRecovery(adopted, otherPc.text()).text());
        assertEquals("shared", SecureNote.openWithRecovery(adopted, first.text()).text());

        KeyChain.NewRecoveryKey second = first.chain().createRecoveryKey(FAST);
        SecureNote.Opened opened = SecureNote.open(adopted, second.chain());
        assertFalse(opened.key().isCurrentFor(second.chain()), "still has the retired recovery key");
        String resaved = second.chain().rewrap(opened.key()).seal(opened.text());
        assertNull(SecureNote.openWithRecovery(resaved, first.text()), "the retired key no longer opens it");
        assertEquals("shared", SecureNote.openWithRecovery(resaved, second.text()).text());
        assertEquals("shared", SecureNote.openWithRecovery(resaved, otherPc.text()).text(), "another computer's key stays");

        KeyChain.Unlocked none = second.chain().removeRecoveryKey();
        assertFalse(none.chain().hasRecovery());
        String withoutRecovery = none.rewrap(SecureNote.open(resaved, none).key()).seal("shared");
        assertNull(SecureNote.openWithRecovery(withoutRecovery, second.text()));
        assertEquals("shared", SecureNote.openWithRecovery(withoutRecovery, otherPc.text()).text());
    }

    @Test
    void aRecoverySlotDamagedByAnOlderNextPadIsIgnored() throws Exception {
        KeyChain.NewRecoveryKey created = KeyChain.create("pw".toCharArray(), FAST).createRecoveryKey(FAST);
        String note = created.chain().newNoteKey().seal("text");
        // NextPad 0.9 wrote unknown slots back as empty password-style entries.
        JsonNode root = new ObjectMapper().readTree(note);
        String recoverySlot = root.path("keys").get(1).toString();
        String mangled = new ObjectMapper().writeValueAsString(new ObjectMapper().readTree(note)).replace(recoverySlot,
                "{\"type\":\"recovery\",\"kdf\":\"PBKDF2-HMAC-SHA256\",\"iterations\":0,\"salt\":\"\",\"iv\":\"\",\"key\":\"\"}");
        assertEquals("text", SecureNote.open(mangled, "pw".toCharArray()).text());
        assertFalse(SecureNote.hasRecoverySlot(mangled));
        SecureNote.Opened opened = SecureNote.open(mangled, created.chain());
        assertFalse(opened.key().isCurrentFor(created.chain()));
        String repaired = created.chain().rewrap(opened.key()).seal(opened.text());
        assertEquals("text", SecureNote.openWithRecovery(repaired, created.text()).text());
    }
}
