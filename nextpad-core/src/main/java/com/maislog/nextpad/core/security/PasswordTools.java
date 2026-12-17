package com.maislog.nextpad.core.security;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/** Small helpers for secure notes: how strong a password is, a password generator, and spotting secrets in text. */
public final class PasswordTools {

    private PasswordTools() {
    }

    // ------------------------------------------------------------------ strength

    /** 0 = too short, 1 = weak, 2 = fair, 3 = good, 4 = strong. */
    public record Strength(int score, String label) {
    }

    public static final int MIN_LENGTH = 8;

    private static final String[] COMMON = {
            "password", "passwort", "parola", "123456", "qwerty", "azerty", "letmein", "welcome", "admin", "iloveyou",
            "abc123", "111111", "monkey", "dragon", "sifre", "nextpad"
    };

    /** A rough estimate: length times the variety of characters, with common passwords pulled down. */
    public static Strength strength(CharSequence password) {
        int length = password.length();
        if (length < MIN_LENGTH) {
            return new Strength(0, length == 0 ? "" : "Too short");
        }
        boolean lower = false, upper = false, digit = false, other = false;
        int distinct = (int) password.chars().distinct().count();
        for (int i = 0; i < length; i++) {
            char c = password.charAt(i);
            if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                other = true;
            }
        }
        int pool = (lower ? 26 : 0) + (upper ? 26 : 0) + (digit ? 10 : 0) + (other ? 33 : 0);
        double bits = Math.min(length, distinct * 2) * (Math.log(Math.max(pool, 2)) / Math.log(2));

        String lowered = password.toString().toLowerCase(Locale.ROOT);
        for (String common : COMMON) {
            if (lowered.contains(common)) {
                bits = Math.min(bits, 30);
            }
        }
        if (bits < 40) {
            return new Strength(1, "Weak");
        } else if (bits < 60) {
            return new Strength(2, "Fair");
        } else if (bits < 80) {
            return new Strength(3, "Good");
        }
        return new Strength(4, "Strong");
    }

    // ------------------------------------------------------------------ generator

    private static final SecureRandom RANDOM = new SecureRandom();
    // No look-alikes (0/O, 1/l/I) and only symbols that survive shells, URLs and config files well.
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "-_.!@#%^*+=?";

    /** A random password with lower and upper case letters, digits and symbols (at least one of each). */
    public static String generatePassword(int length) {
        if (length < 4) {
            throw new IllegalArgumentException("A password needs at least 4 characters");
        }
        String all = LOWER + UPPER + DIGITS + SYMBOLS;
        while (true) {
            StringBuilder sb = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                sb.append(all.charAt(RANDOM.nextInt(all.length())));
            }
            String candidate = sb.toString();
            if (containsAny(candidate, LOWER) && containsAny(candidate, UPPER)
                    && containsAny(candidate, DIGITS) && containsAny(candidate, SYMBOLS)) {
                return candidate;
            }
        }
    }

    private static boolean containsAny(String text, String chars) {
        for (int i = 0; i < text.length(); i++) {
            if (chars.indexOf(text.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ spotting secrets

    private static final Pattern[] SECRETS = {
            // "password: hunter2", "api_key = abc123...", "client-secret: ..."
            Pattern.compile("(?i)\\b(pass(word|wd|phrase)?|pwd|secret|token|api[_-]?key|access[_-]?key|"
                    + "private[_-]?key|client[_-]?secret|şifre|sifre|parola)\\b\\s*[:=]\\s*\\S{4,}", Pattern.UNICODE_CHARACTER_CLASS),
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
            Pattern.compile("\\bsk-[A-Za-z0-9_-]{20,}"),                    // OpenAI / Anthropic style keys
            Pattern.compile("\\bgh[pousr]_[A-Za-z0-9]{30,}"),               // GitHub tokens
            Pattern.compile("\\bgithub_pat_[A-Za-z0-9_]{30,}"),
            Pattern.compile("\\bglpat-[A-Za-z0-9_-]{20,}"),                 // GitLab
            Pattern.compile("\\b(AKIA|ASIA)[0-9A-Z]{16}\\b"),               // AWS access key id
            Pattern.compile("\\bxox[abprs]-[A-Za-z0-9-]{10,}"),             // Slack
            Pattern.compile("\\bAIza[0-9A-Za-z_-]{35}\\b"),                 // Google API key
            Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}"), // JWT
    };

    /** Whether the text seems to hold a password, token or private key. */
    public static boolean looksLikeSecret(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (Pattern pattern : SECRETS) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }
}
