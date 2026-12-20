package com.maislog.nextpad.core.security;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * The text of a recovery key: 25 characters from Crockford's base32 alphabet (no I, L, O, U), about 125 bits,
 * shown in groups of five ({@code 7KQ2M-X9D4F-...}). Typing it is forgiving: case, spaces and dashes don't matter, and
 * O is read as 0, I and L as 1.
 */
public final class RecoveryKey {

    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final int LENGTH = 25;
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryKey() {
    }

    /** A new random recovery key, grouped for reading ("XXXXX-XXXXX-XXXXX-XXXXX-XXXXX"). */
    public static String generate() {
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            if (i > 0 && i % 5 == 0) {
                key.append('-');
            }
            key.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return key.toString();
    }

    /** The key as typed, in its canonical form (25 characters, no dashes), or null if it can't be a recovery key. */
    public static String normalize(String typed) {
        if (typed == null) {
            return null;
        }
        StringBuilder key = new StringBuilder();
        for (char c : typed.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == ' ' || c == '-' || c == '\t' || c == '\n' || c == '\r') {
                continue;
            }
            char mapped = switch (c) {
                case 'O' -> '0';
                case 'I', 'L' -> '1';
                default -> c;
            };
            if (ALPHABET.indexOf(mapped) < 0) {
                return null;
            }
            key.append(mapped);
        }
        return key.length() == LENGTH ? key.toString() : null;
    }

    /** Whether some text could be a recovery key (right length and characters); it may still be the wrong one. */
    public static boolean looksValid(String typed) {
        return normalize(typed) != null;
    }
}
