package com.maislog.nextpad.core.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * An encrypted note ({@code .npsecret}): plain JSON around AES-256-GCM, using only the JDK's crypto.
 * <p>
 * The text is encrypted with a random data key. That key is stored "wrapped" (encrypted) by a key derived
 * from the password with PBKDF2-HMAC-SHA256, in a list of key slots, so other ways in (e.g. a recovery key)
 * can be added later without re-encrypting the text. Everything needed to decrypt is in the file: the file
 * and the password are enough on any machine.
 * <pre>
 * {
 *   "format": "nextpad-secure-note",
 *   "version": 1,
 *   "cipher": "AES-256-GCM",
 *   "keys": [ { "type": "password", "kdf": "PBKDF2-HMAC-SHA256", "iterations": 600000,
 *               "salt": "...", "iv": "...", "key": "..." } ],
 *   "iv": "...",
 *   "data": "..."
 * }
 * </pre>
 */
public final class SecureNote {

    public static final String FILE_EXTENSION = "npsecret";
    static final String FORMAT = "nextpad-secure-note";
    static final int VERSION = 1;
    /** OWASP's recommendation for PBKDF2-HMAC-SHA256: about half a second per guess. */
    static final int DEFAULT_ITERATIONS = 600_000;
    /** A file asking for more is refused, so a crafted note can't hang the app. */
    private static final int MAX_ITERATIONS = 10_000_000;
    private static final int GCM_TAG_BITS = 128;
    private static final byte[] DATA_AAD = (FORMAT + "/1/data").getBytes(StandardCharsets.US_ASCII);
    private static final byte[] KEY_AAD = (FORMAT + "/1/key").getBytes(StandardCharsets.US_ASCII);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ObjectMapper JSON = new ObjectMapper();

    private SecureNote() {
    }

    /** The password did not open the note. */
    public static final class WrongPasswordException extends Exception {
        public WrongPasswordException() {
            super("Wrong password");
        }
    }

    /** A note that was opened: its key (to save it again) and its text. */
    public record Opened(Key key, String text) {
    }

    /** Whether some text is an encrypted note (judged by its content, whatever the file is called). */
    public static boolean isSecureNote(String text) {
        if (text == null) {
            return false;
        }
        String head = text.stripLeading();
        return head.startsWith("{") && head.substring(0, Math.min(head.length(), 200)).contains("\"" + FORMAT + "\"");
    }

    /** "servers.md.npsecret" -> "servers.md"; other names are returned unchanged. */
    public static String innerFileName(String fileName) {
        String suffix = "." + FILE_EXTENSION;
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(suffix)
                ? fileName.substring(0, fileName.length() - suffix.length()) : fileName;
    }

    /** A new key protected by the password. Slow on purpose (about half a second). */
    public static Key create(char[] password) {
        return create(password, DEFAULT_ITERATIONS);
    }

    static Key create(char[] password, int iterations) {
        byte[] dataKey = random(32);
        try {
            return new Key(new SecretKeySpec(dataKey, "AES"), List.of(passwordSlot(password, dataKey, iterations)));
        } finally {
            Arrays.fill(dataKey, (byte) 0);
        }
    }

    /**
     * Opens a note with its password. Slow on purpose (about half a second per key slot tried).
     *
     * @throws WrongPasswordException   if the password doesn't open it
     * @throws IllegalArgumentException if this isn't a note, it was made by a newer NextPad, or it is damaged
     */
    public static Opened open(String fileText, char[] password) throws WrongPasswordException {
        JsonNode root;
        try {
            root = JSON.readTree(fileText);
        } catch (IOException e) {
            throw new IllegalArgumentException("This file isn't a NextPad secure note.");
        }
        if (root == null || !FORMAT.equals(root.path("format").asText())) {
            throw new IllegalArgumentException("This file isn't a NextPad secure note.");
        }
        if (root.path("version").asInt(0) > VERSION) {
            throw new IllegalArgumentException("This note was made by a newer version of NextPad. Update NextPad to open it.");
        }
        List<Slot> slots = new ArrayList<>();
        for (JsonNode node : root.path("keys")) {
            slots.add(Slot.fromJson(node));
        }
        byte[] iv = decode(root, "iv");
        byte[] data = decode(root, "data");

        for (Slot slot : slots) {
            if (!"password".equals(slot.type)) {
                continue;
            }
            SecretKey wrappingKey = deriveKey(password, slot.salt, slot.iterations);
            byte[] dataKey;
            try {
                dataKey = decrypt(wrappingKey, slot.iv, slot.wrappedKey, KEY_AAD);
            } catch (AEADBadTagException e) {
                continue; // not this slot's password
            }
            Key key = new Key(new SecretKeySpec(dataKey, "AES"), slots);
            Arrays.fill(dataKey, (byte) 0);
            try {
                return new Opened(key, new String(decrypt(key.dataKey, iv, data, DATA_AAD), StandardCharsets.UTF_8));
            } catch (AEADBadTagException e) {
                throw new IllegalArgumentException("This note is damaged: its content was changed or cut short.");
            }
        }
        throw new WrongPasswordException();
    }

    private static final String CHECK_TEXT = "nextpad-password-check";

    /**
     * A small encrypted marker for "the NextPad password of this computer": lets NextPad tell whether a typed
     * password is that password, without storing it. As hard to guess offline as any note.
     */
    public static String passwordCheck(char[] password) {
        return passwordCheck(password, DEFAULT_ITERATIONS);
    }

    static String passwordCheck(char[] password, int iterations) {
        return create(password, iterations).seal(CHECK_TEXT);
    }

    /** Whether the password matches a {@link #passwordCheck}. Slow on purpose (about half a second). */
    public static boolean matchesCheck(String check, char[] password) {
        try {
            return CHECK_TEXT.equals(open(check, password).text());
        } catch (WrongPasswordException | IllegalArgumentException e) {
            return false;
        }
    }

    /** The key a note is encrypted with, kept in memory while the note is open. */
    public static final class Key {
        private final SecretKey dataKey;
        private final List<Slot> slots;

        private Key(SecretKey dataKey, List<Slot> slots) {
            this.dataKey = dataKey;
            this.slots = List.copyOf(slots);
        }

        /** The note's file content for this text. Fast: the password is not needed again. */
        public String seal(String text) {
            byte[] iv = random(12);
            byte[] data;
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, dataKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
                cipher.updateAAD(DATA_AAD);
                data = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("AES-GCM is not available", e);
            }
            StringBuilder json = new StringBuilder();
            json.append("{\n");
            json.append("  \"format\": \"").append(FORMAT).append("\",\n");
            json.append("  \"version\": ").append(VERSION).append(",\n");
            json.append("  \"cipher\": \"AES-256-GCM\",\n");
            json.append("  \"keys\": [\n");
            for (int i = 0; i < slots.size(); i++) {
                json.append("    ").append(slots.get(i).toJson()).append(i < slots.size() - 1 ? ",\n" : "\n");
            }
            json.append("  ],\n");
            json.append("  \"iv\": \"").append(encode(iv)).append("\",\n");
            json.append("  \"data\": \"").append(encode(data)).append("\"\n");
            json.append("}\n");
            return json.toString();
        }
    }

    /** One way to unwrap the data key. */
    private record Slot(String type, int iterations, byte[] salt, byte[] iv, byte[] wrappedKey) {

        String toJson() {
            return "{ \"type\": \"" + type + "\", \"kdf\": \"PBKDF2-HMAC-SHA256\", \"iterations\": " + iterations
                    + ", \"salt\": \"" + encode(salt) + "\", \"iv\": \"" + encode(iv)
                    + "\", \"key\": \"" + encode(wrappedKey) + "\" }";
        }

        static Slot fromJson(JsonNode node) {
            String type = node.path("type").asText();
            if (!"password".equals(type)) {
                return new Slot(type, 0, new byte[0], new byte[0], new byte[0]); // kept as is, for newer versions
            }
            if (!"PBKDF2-HMAC-SHA256".equals(node.path("kdf").asText())) {
                throw new IllegalArgumentException("This note uses a key method this NextPad doesn't know. Update NextPad to open it.");
            }
            int iterations = node.path("iterations").asInt(0);
            if (iterations < 1 || iterations > MAX_ITERATIONS) {
                throw new IllegalArgumentException("This note is damaged: its key settings are invalid.");
            }
            return new Slot(type, iterations, decode(node, "salt"), decode(node, "iv"), decode(node, "key"));
        }
    }

    private static Slot passwordSlot(char[] password, byte[] dataKey, int iterations) {
        byte[] salt = random(16);
        byte[] iv = random(12);
        SecretKey wrappingKey = deriveKey(password, salt, iterations);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(KEY_AAD);
            return new Slot("password", iterations, salt, iv, cipher.doFinal(dataKey));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM is not available", e);
        }
    }

    private static SecretKey deriveKey(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            byte[] bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            SecretKey key = new SecretKeySpec(bytes, "AES");
            Arrays.fill(bytes, (byte) 0);
            return key;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 is not available", e);
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] decrypt(SecretKey key, byte[] iv, byte[] data, byte[] aad) throws AEADBadTagException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(aad);
            return cipher.doFinal(data);
        } catch (AEADBadTagException e) {
            throw e;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException("This note is damaged.", e);
        }
    }

    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] decode(JsonNode node, String field) {
        try {
            byte[] bytes = Base64.getDecoder().decode(node.path(field).asText(""));
            if (bytes.length == 0) {
                throw new IllegalArgumentException("This note is damaged: \"" + field + "\" is missing.");
            }
            return bytes;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("This note is damaged: \"" + field + "\" is not valid.", e);
        }
    }
}
