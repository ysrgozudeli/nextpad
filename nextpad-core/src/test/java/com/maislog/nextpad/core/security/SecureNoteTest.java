package com.maislog.nextpad.core.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SecureNoteTest {

    private static final int FAST = 1_000; // tests don't need the real, slow key derivation

    @Test
    void roundTripsTextWithThePassword() throws Exception {
        String text = "prod-db\n  password: hunter2 çğü 🔒\n";
        String file = SecureNote.create("correct horse".toCharArray(), FAST).seal(text);

        assertTrue(SecureNote.isSecureNote(file));
        assertFalse(file.contains("hunter2"));
        assertEquals(text, SecureNote.open(file, "correct horse".toCharArray()).text());
    }

    @Test
    void wrongPasswordIsRefused() {
        String file = SecureNote.create("right".toCharArray(), FAST).seal("secret");
        assertThrows(SecureNote.WrongPasswordException.class, () -> SecureNote.open(file, "wrong".toCharArray()));
    }

    @Test
    void savingAgainKeepsThePasswordButChangesTheCiphertext() throws Exception {
        SecureNote.Key key = SecureNote.create("pw".toCharArray(), FAST);
        String first = key.seal("same text");
        String second = key.seal("same text");
        assertNotEquals(first, second, "a fresh IV every time");

        SecureNote.Opened opened = SecureNote.open(second, "pw".toCharArray());
        String third = opened.key().seal("edited");
        assertEquals("edited", SecureNote.open(third, "pw".toCharArray()).text());
    }

    @Test
    void tamperedDataIsReportedAsDamaged() {
        String file = SecureNote.create("pw".toCharArray(), FAST).seal("some longer secret text");
        int at = file.indexOf("\"data\": \"") + 12;
        char flipped = file.charAt(at) == 'A' ? 'B' : 'A';
        String tampered = file.substring(0, at) + flipped + file.substring(at + 1);

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> SecureNote.open(tampered, "pw".toCharArray()));
        assertTrue(e.getMessage().contains("damaged"));
    }

    @Test
    void newerVersionsAndOtherFilesAreRefusedClearly() {
        String file = SecureNote.create("pw".toCharArray(), FAST).seal("x").replace("\"version\": 1", "\"version\": 9");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> SecureNote.open(file, "pw".toCharArray()))
                .getMessage().contains("newer"));
        assertThrows(IllegalArgumentException.class, () -> SecureNote.open("{\"a\": 1}", "pw".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> SecureNote.open("not json", "pw".toCharArray()));
    }

    @Test
    void absurdIterationCountsAreRefused() {
        String file = SecureNote.create("pw".toCharArray(), FAST).seal("x")
                .replace("\"iterations\": " + FAST, "\"iterations\": 2000000000");
        assertThrows(IllegalArgumentException.class, () -> SecureNote.open(file, "pw".toCharArray()));
    }

    @Test
    void recognisesNotesByContent() {
        assertFalse(SecureNote.isSecureNote("hello"));
        assertFalse(SecureNote.isSecureNote("{\"format\": \"something-else\"}"));
        assertTrue(SecureNote.isSecureNote("  \n{\n  \"format\": \"nextpad-secure-note\""));
        assertEquals("servers.md", SecureNote.innerFileName("servers.md.npsecret"));
        assertEquals("notes.txt", SecureNote.innerFileName("notes.txt"));
    }

    @Test
    void passwordCheckTellsTheRightPasswordWithoutStoringIt() {
        String check = SecureNote.passwordCheck("my nextpad password".toCharArray(), FAST);
        assertFalse(check.contains("my nextpad password"));
        assertTrue(SecureNote.matchesCheck(check, "my nextpad password".toCharArray()));
        assertFalse(SecureNote.matchesCheck(check, "something else".toCharArray()));
        assertFalse(SecureNote.matchesCheck("broken", "my nextpad password".toCharArray()));
    }

    @Test
    void realKeyDerivationRoundTrips() throws Exception {
        String file = SecureNote.create("a real password".toCharArray()).seal("text");
        assertTrue(file.contains("\"iterations\": 600000"));
        assertEquals("text", SecureNote.open(file, "a real password".toCharArray()).text());
    }
}
