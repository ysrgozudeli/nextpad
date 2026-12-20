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
 * <p>
 * A password slot may name the password generation it belongs to ({@code keyId}, see {@link KeyChain}): its salt is
 * then that generation's salt, so the key chain can open it with the current password after a password change.
 * Older NextPads ignore {@code keyId} and still open such a note with its password.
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
    static final int MAX_ITERATIONS = 10_000_000;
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

    /**
     * A note that was opened: its key (to save it again), its text, and the password generation ({@code keyId})
     * of the slot that opened it (null for notes from before key chains).
     */
    public record Opened(Key key, String text, String keyId) {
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
        Parsed note = parse(fileText);
        for (Slot slot : note.slots) {
            if (!"password".equals(slot.type)) {
                continue;
            }
            Opened opened = tryOpen(note, slot, deriveKey(password, slot.salt, slot.iterations));
            if (opened != null) {
                return opened;
            }
        }
        throw new WrongPasswordException();
    }

    /**
     * Opens a note through an unlocked key chain: fast, no key derivation. Works for notes of the chain's current
     * generation and of every earlier one it holds.
     *
     * @return the opened note, or null if none of its slots belongs to a generation the chain knows
     * @throws IllegalArgumentException if this isn't a note, it was made by a newer NextPad, or it is damaged
     */
    public static Opened open(String fileText, KeyChain.Unlocked chain) {
        Parsed note = parse(fileText);
        for (Slot slot : note.slots) {
            if (!"password".equals(slot.type) || slot.keyId == null) {
                continue;
            }
            SecretKey wrappingKey = chain.wrappingKey(slot.keyId);
            if (wrappingKey == null) {
                continue;
            }
            Opened opened = tryOpen(note, slot, wrappingKey);
            if (opened != null) {
                return opened;
            }
        }
        return null;
    }

    /**
     * Opens a note with its recovery key (any case, spaces and dashes allowed). About a tenth of a second.
     *
     * @return the opened note, or null if the note has no recovery slot this key opens
     * @throws IllegalArgumentException if this isn't a note, it was made by a newer NextPad, or it is damaged
     */
    public static Opened openWithRecovery(String fileText, String recoveryKey) {
        String normalized = RecoveryKey.normalize(recoveryKey);
        if (normalized == null) {
            return null;
        }
        Parsed note = parse(fileText);
        for (Slot slot : note.slots) {
            if (!"recovery".equals(slot.type) || slot.raw != null) {
                continue;
            }
            Opened opened = tryOpen(note, slot, deriveKey(normalized.toCharArray(), slot.salt, slot.iterations));
            if (opened != null) {
                return new Opened(opened.key(), opened.text(), null);
            }
        }
        return null;
    }

    /** Whether a note can be opened with a recovery key (it has a usable recovery slot). */
    public static boolean hasRecoverySlot(String fileText) {
        return parse(fileText).slots.stream().anyMatch(slot -> "recovery".equals(slot.type) && slot.raw == null);
    }

    /** The password generations ({@code keyId}) a note's slots name, without opening it. Empty for older notes. */
    public static List<String> keyIds(String fileText) {
        List<String> ids = new ArrayList<>();
        for (Slot slot : parse(fileText).slots) {
            if ("password".equals(slot.type) && slot.keyId != null) {
                ids.add(slot.keyId);
            }
        }
        return ids;
    }

    private record Parsed(List<Slot> slots, byte[] iv, byte[] data) {
    }

    private static Parsed parse(String fileText) {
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
        return new Parsed(slots, decode(root, "iv"), decode(root, "data"));
    }

    /** Opens the note with one slot's wrapping key; null if the key doesn't fit that slot. */
    private static Opened tryOpen(Parsed note, Slot slot, SecretKey wrappingKey) {
        byte[] dataKey;
        try {
            dataKey = decrypt(wrappingKey, slot.iv, slot.wrappedKey, KEY_AAD);
        } catch (AEADBadTagException e) {
            return null; // not this slot's password
        }
        Key key = new Key(new SecretKeySpec(dataKey, "AES"), note.slots);
        Arrays.fill(dataKey, (byte) 0);
        try {
            String text = new String(decrypt(key.dataKey, note.iv, note.data, DATA_AAD), StandardCharsets.UTF_8);
            return new Opened(key, text, slot.keyId);
        } catch (AEADBadTagException e) {
            throw new IllegalArgumentException("This note is damaged: its content was changed or cut short.");
        }
    }

    /** A new key for a note of the key chain's current generation. Fast: no key derivation. */
    static Key createFor(KeyChain.Unlocked chain) {
        byte[] dataKey = random(32);
        try {
            return new Key(new SecretKeySpec(dataKey, "AES"), chainSlots(chain, dataKey));
        } finally {
            Arrays.fill(dataKey, (byte) 0);
        }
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

        /**
         * Whether the note is up to date with the key chain: it opens with the current generation, and has the chain's
         * recovery key (if any) and no slot of a retired one. Else it is rewrapped on its next save.
         */
        public boolean isCurrentFor(KeyChain.Unlocked chain) {
            boolean password = slots.stream().anyMatch(slot -> "password".equals(slot.type) && chain.keyId().equals(slot.keyId));
            KeyChain.RecoverySlotKey recovery = chain.recoverySlotKey();
            boolean hasCurrentRecovery = recovery == null
                    || slots.stream().anyMatch(slot -> "recovery".equals(slot.type) && recovery.keyId().equals(slot.keyId));
            boolean staleRecovery = slots.stream().anyMatch(slot -> "recovery".equals(slot.type)
                    && (slot.raw != null || (chain.isOwnRecovery(slot.keyId) && (recovery == null || !recovery.keyId().equals(slot.keyId)))));
            return password && hasCurrentRecovery && !staleRecovery;
        }

        /** Whether the note has a usable recovery slot. */
        public boolean hasRecovery() {
            return slots.stream().anyMatch(slot -> "recovery".equals(slot.type) && slot.raw == null);
        }

        /**
         * The same note key, its password slot now for the key chain's current generation. Slots of other kinds
         * (e.g. a recovery key from a newer NextPad) are kept. Fast: no key derivation.
         */
        Key rewrapped(KeyChain.Unlocked chain) {
            byte[] raw = dataKey.getEncoded();
            try {
                List<Slot> next = new ArrayList<>(chainSlots(chain, raw));
                for (Slot slot : slots) {
                    if ("password".equals(slot.type)) {
                        continue; // replaced by the current generation's
                    }
                    if ("recovery".equals(slot.type) && (slot.raw != null || chain.isOwnRecovery(slot.keyId))) {
                        continue; // this computer's recovery key is added fresh; retired and damaged ones go
                    }
                    next.add(slot); // e.g. another computer's recovery key, or a kind this version doesn't know
                }
                return new Key(dataKey, next);
            } finally {
                Arrays.fill(raw, (byte) 0);
            }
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

    /**
     * One way to unwrap the data key. A slot of a kind this version doesn't know keeps its JSON ({@code raw}) and is
     * written back unchanged.
     */
    private record Slot(String type, String keyId, int iterations, byte[] salt, byte[] iv, byte[] wrappedKey, String raw) {

        String toJson() {
            if (raw != null) {
                return raw;
            }
            return "{ \"type\": \"" + type + "\", " + (keyId != null ? "\"keyId\": \"" + keyId + "\", " : "")
                    + "\"kdf\": \"PBKDF2-HMAC-SHA256\", \"iterations\": " + iterations
                    + ", \"salt\": \"" + encode(salt) + "\", \"iv\": \"" + encode(iv)
                    + "\", \"key\": \"" + encode(wrappedKey) + "\" }";
        }

        static Slot fromJson(JsonNode node) {
            String type = node.path("type").asText();
            if ("recovery".equals(type)) {
                try {
                    return parseKeySlot(node, type);
                } catch (IllegalArgumentException e) {
                    // e.g. rewritten by NextPad 0.9, which didn't know recovery slots: unusable, but not fatal
                    return new Slot(type, null, 0, new byte[0], new byte[0], new byte[0], node.toString());
                }
            }
            if (!"password".equals(type)) {
                return new Slot(type, null, 0, new byte[0], new byte[0], new byte[0], node.toString()); // for newer versions
            }
            return parseKeySlot(node, type);
        }

        private static Slot parseKeySlot(JsonNode node, String type) {
            if (!"PBKDF2-HMAC-SHA256".equals(node.path("kdf").asText())) {
                throw new IllegalArgumentException("This note uses a key method this NextPad doesn't know. Update NextPad to open it.");
            }
            int iterations = node.path("iterations").asInt(0);
            if (iterations < 1 || iterations > MAX_ITERATIONS) {
                throw new IllegalArgumentException("This note is damaged: its key settings are invalid.");
            }
            String keyId = node.path("keyId").asText(null);
            if (keyId != null && !KeyChain.isValidKeyId(keyId)) {
                keyId = null; // not one of ours: the slot still opens with the password
            }
            return new Slot(type, keyId, iterations, decode(node, "salt"), decode(node, "iv"), decode(node, "key"), null);
        }
    }

    private static Slot passwordSlot(char[] password, byte[] dataKey, int iterations) {
        byte[] salt = random(16);
        byte[] iv = random(12);
        return new Slot("password", null, iterations, salt, iv, encrypt(deriveKey(password, salt, iterations), iv, dataKey, KEY_AAD), null);
    }

    /** The slots a note gets from the key chain: its current password generation, and its recovery key if it has one. */
    private static List<Slot> chainSlots(KeyChain.Unlocked chain, byte[] dataKey) {
        List<Slot> slots = new ArrayList<>();
        slots.add(generationSlot(chain, dataKey));
        KeyChain.RecoverySlotKey recovery = chain.recoverySlotKey();
        if (recovery != null) {
            byte[] iv = random(12);
            slots.add(new Slot("recovery", recovery.keyId(), recovery.iterations(), recovery.salt(), iv,
                    encrypt(recovery.wrappingKey(), iv, dataKey, KEY_AAD), null));
        }
        return slots;
    }

    /** A password slot of the key chain's current generation: its salt, so the password alone still opens it anywhere. */
    private static Slot generationSlot(KeyChain.Unlocked chain, byte[] dataKey) {
        byte[] iv = random(12);
        return new Slot("password", chain.keyId(), chain.iterations(), chain.salt(), iv,
                encrypt(chain.currentWrappingKey(), iv, dataKey, KEY_AAD), null);
    }

    static SecretKey deriveKey(char[] password, byte[] salt, int iterations) {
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

    static byte[] encrypt(SecretKey key, byte[] iv, byte[] data, byte[] aad) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            cipher.updateAAD(aad);
            return cipher.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM is not available", e);
        }
    }

    static byte[] decrypt(SecretKey key, byte[] iv, byte[] data, byte[] aad) throws AEADBadTagException {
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

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    static byte[] decode(JsonNode node, String field) {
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
