package com.maislog.nextpad.core.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordToolsTest {

    @Test
    void strengthGrowsWithLengthAndVariety() {
        assertEquals(0, PasswordTools.strength("abc").score());
        assertEquals(1, PasswordTools.strength("password1").score(), "common passwords stay weak");
        assertEquals(1, PasswordTools.strength("aaaaaaaaaaaa").score(), "repeating one character is weak");
        assertTrue(PasswordTools.strength("Tr0ub4dor&3x").score() >= 3);
        assertEquals(4, PasswordTools.strength("correct horse battery staple").score());
    }

    @Test
    void generatedPasswordsMixEveryKindOfCharacter() {
        for (int i = 0; i < 50; i++) {
            String password = PasswordTools.generatePassword(20);
            assertEquals(20, password.length());
            assertTrue(password.chars().anyMatch(Character::isLowerCase));
            assertTrue(password.chars().anyMatch(Character::isUpperCase));
            assertTrue(password.chars().anyMatch(Character::isDigit));
            assertTrue(password.chars().anyMatch(c -> !Character.isLetterOrDigit(c)));
            assertFalse(password.matches(".*[0O1lI].*"), "no look-alike characters");
        }
        assertNotEquals(PasswordTools.generatePassword(20), PasswordTools.generatePassword(20));
    }

    @Test
    void spotsSecrets() {
        assertTrue(PasswordTools.looksLikeSecret("db\n  password: hunter2!"));
        assertTrue(PasswordTools.looksLikeSecret("API_KEY=abcd1234efgh"));
        assertTrue(PasswordTools.looksLikeSecret("-----BEGIN OPENSSH PRIVATE KEY-----"));
        assertTrue(PasswordTools.looksLikeSecret("token ghp_abcdefghijklmnopqrstuvwxyz0123456789"));
        assertTrue(PasswordTools.looksLikeSecret("AKIAIOSFODNN7EXAMPLE"));
        assertTrue(PasswordTools.looksLikeSecret("wifi şifre: kedi1234"));
    }

    @Test
    void leavesOrdinaryTextAlone() {
        assertFalse(PasswordTools.looksLikeSecret("Remember to reset the password tomorrow."));
        assertFalse(PasswordTools.looksLikeSecret("password:"));
        assertFalse(PasswordTools.looksLikeSecret("The token bucket algorithm"));
        assertFalse(PasswordTools.looksLikeSecret(""));
    }
}
