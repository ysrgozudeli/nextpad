package com.maislog.nextpad.core.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The NextPad password of a computer, and every earlier one ({@code keychain.json}): lets the current password open
 * notes that were saved under an older password.
 * <p>
 * Each password is a <em>generation</em> with a random id ({@code keyId}) and salt. Its wrapping key
 * {@code W = PBKDF2(password, salt)} protects the data keys of that generation's notes (see {@link SecureNote}).
 * When the password changes, the old generation's {@code W} is kept in {@code previous}, encrypted with the new
 * {@code W}; earlier entries are re-encrypted too, so the list stays flat and each old note is one step away.
 * No password is stored, not even encrypted: only wrapping keys.
 * <pre>
 * {
 *   "format": "nextpad-keychain", "version": 1,
 *   "current": { "keyId": "...", "kdf": "PBKDF2-HMAC-SHA256", "iterations": 600000, "salt": "...",
 *                "iv": "...", "check": "..." },
 *   "previous": [ { "keyId": "...", "iterations": 600000, "salt": "...", "iv": "...", "key": "..." } ]
 * }
 * </pre>
 */
public final class KeyChain {

    static final String FORMAT = "nextpad-keychain";
    static final int VERSION = 1;
    /** More than anyone changes a password; a crafted file can't make NextPad do unbounded work. */
    private static final int MAX_PREVIOUS = 1000;
    private static final String CHECK_TEXT = "nextpad-keychain-check";
    private static final byte[] CHECK_AAD = (FORMAT + "/1/check").getBytes(StandardCharsets.US_ASCII);
    private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Generation current;
    private final byte[] checkIv;
    private final byte[] check;
    private final List<Previous> previous;

    /** A generation's public part: its id, and how its wrapping key is derived from the password. */
    private record Generation(String keyId, int iterations, byte[] salt) {
    }

    /** An earlier generation: its wrapping key, encrypted with the current one. */
    private record Previous(Generation generation, byte[] iv, byte[] key) {
    }

    private KeyChain(Generation current, byte[] checkIv, byte[] check, List<Previous> previous) {
        this.current = current;
        this.checkIv = checkIv;
        this.check = check;
        this.previous = List.copyOf(previous);
    }

    /** A first key chain for a new NextPad password. Slow on purpose (about half a second). */
    public static Unlocked create(char[] password) {
        return create(password, SecureNote.DEFAULT_ITERATIONS);
    }

    static Unlocked create(char[] password, int iterations) {
        Generation generation = newGeneration(iterations);
        SecretKey wrappingKey = SecureNote.deriveKey(password, generation.salt(), iterations);
        return build(generation, wrappingKey, List.of());
    }

    /** The current generation's id: notes saved now name it. */
    public String currentKeyId() {
        return current.keyId();
    }

    /** Whether a note of this generation can be opened through this key chain. */
    public boolean knows(String keyId) {
        return current.keyId().equals(keyId) || previous.stream().anyMatch(p -> p.generation().keyId().equals(keyId));
    }

    /** How many earlier passwords the chain holds. */
    public int previousCount() {
        return previous.size();
    }

    /**
     * Unlocks the key chain with the current password. Slow on purpose (about half a second).
     *
     * @throws SecureNote.WrongPasswordException if it isn't the current password
     */
    public Unlocked unlock(char[] password) throws SecureNote.WrongPasswordException {
        SecretKey wrappingKey = SecureNote.deriveKey(password, current.salt(), current.iterations());
        try {
            byte[] text = SecureNote.decrypt(wrappingKey, checkIv, check, CHECK_AAD);
            if (!CHECK_TEXT.equals(new String(text, StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("Your key chain is damaged.");
            }
        } catch (AEADBadTagException e) {
            throw new SecureNote.WrongPasswordException();
        }
        return new Unlocked(this, wrappingKey);
    }

    /** The key chain, unlocked: the current wrapping key is in memory, as the password used to be. */
    public static final class Unlocked {
        private final KeyChain chain;
        private final SecretKey wrappingKey;

        private Unlocked(KeyChain chain, SecretKey wrappingKey) {
            this.chain = chain;
            this.wrappingKey = wrappingKey;
        }

        public KeyChain chain() {
            return chain;
        }

        public String keyId() {
            return chain.current.keyId();
        }

        int iterations() {
            return chain.current.iterations();
        }

        byte[] salt() {
            return chain.current.salt().clone();
        }

        SecretKey currentWrappingKey() {
            return wrappingKey;
        }

        /** The wrapping key of a generation this chain knows, or null. */
        SecretKey wrappingKey(String keyId) {
            if (keyId().equals(keyId)) {
                return wrappingKey;
            }
            for (Previous p : chain.previous) {
                if (p.generation().keyId().equals(keyId)) {
                    return unwrapPrevious(p);
                }
            }
            return null;
        }

        private SecretKey unwrapPrevious(Previous p) {
            try {
                byte[] raw = SecureNote.decrypt(wrappingKey, p.iv(), p.key(), entryAad(p.generation().keyId()));
                try {
                    return new SecretKeySpec(raw, "AES");
                } finally {
                    Arrays.fill(raw, (byte) 0);
                }
            } catch (AEADBadTagException e) {
                throw new IllegalArgumentException("Your key chain is damaged: an earlier password's entry was changed.");
            }
        }

        /** A key for a new note of the current generation. Fast. */
        public SecureNote.Key newNoteKey() {
            return SecureNote.createFor(this);
        }

        /** The same note key, moved to the current generation (e.g. a note saved under an older password). Fast. */
        public SecureNote.Key rewrap(SecureNote.Key key) {
            return key.rewrapped(this);
        }

        /**
         * A new password: a new generation, with the current one and every earlier one kept in {@code previous}.
         * Slow on purpose (about half a second).
         */
        public Unlocked changePassword(char[] newPassword) {
            return changePassword(newPassword, SecureNote.DEFAULT_ITERATIONS);
        }

        Unlocked changePassword(char[] newPassword, int iterations) {
            Generation generation = newGeneration(iterations);
            SecretKey next = SecureNote.deriveKey(newPassword, generation.salt(), iterations);
            List<Previous> kept = new ArrayList<>();
            kept.add(wrap(next, chain.current, wrappingKey));
            for (Previous p : chain.previous) {
                kept.add(wrap(next, p.generation(), unwrapPrevious(p)));
            }
            return build(generation, next, kept);
        }
    }

    private static Unlocked build(Generation generation, SecretKey wrappingKey, List<Previous> previous) {
        byte[] iv = SecureNote.random(12);
        byte[] check = SecureNote.encrypt(wrappingKey, iv, CHECK_TEXT.getBytes(StandardCharsets.UTF_8), CHECK_AAD);
        return new Unlocked(new KeyChain(generation, iv, check, previous), wrappingKey);
    }

    private static Previous wrap(SecretKey with, Generation generation, SecretKey key) {
        byte[] iv = SecureNote.random(12);
        byte[] raw = key.getEncoded();
        try {
            return new Previous(generation, iv, SecureNote.encrypt(with, iv, raw, entryAad(generation.keyId())));
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    /** Binds an entry to its generation, so entries can't be swapped around in the file. */
    private static byte[] entryAad(String keyId) {
        return (FORMAT + "/1/key/" + keyId).getBytes(StandardCharsets.US_ASCII);
    }

    private static Generation newGeneration(int iterations) {
        return new Generation(HexFormat.of().formatHex(SecureNote.random(6)), iterations, SecureNote.random(16));
    }

    static boolean isValidKeyId(String keyId) {
        return keyId != null && KEY_ID.matcher(keyId).matches();
    }

    // ------------------------------------------------------------------ file format

    public String toJson() {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"format\": \"").append(FORMAT).append("\",\n");
        json.append("  \"version\": ").append(VERSION).append(",\n");
        json.append("  \"current\": { ").append(generationJson(current))
                .append(", \"iv\": \"").append(encode(checkIv)).append("\", \"check\": \"").append(encode(check)).append("\" },\n");
        json.append("  \"previous\": [");
        for (int i = 0; i < previous.size(); i++) {
            Previous p = previous.get(i);
            json.append(i == 0 ? "\n" : ",\n").append("    { ").append(generationJson(p.generation()))
                    .append(", \"iv\": \"").append(encode(p.iv())).append("\", \"key\": \"").append(encode(p.key())).append("\" }");
        }
        json.append(previous.isEmpty() ? "]\n" : "\n  ]\n");
        json.append("}\n");
        return json.toString();
    }

    private static String generationJson(Generation g) {
        return "\"keyId\": \"" + g.keyId() + "\", \"kdf\": \"PBKDF2-HMAC-SHA256\", \"iterations\": " + g.iterations()
                + ", \"salt\": \"" + encode(g.salt()) + "\"";
    }

    /**
     * Reads a key chain file.
     *
     * @throws IllegalArgumentException if it isn't one, is damaged, or was made by a newer NextPad
     */
    public static KeyChain parse(String json) {
        JsonNode root;
        try {
            root = JSON.readTree(json);
        } catch (IOException e) {
            throw new IllegalArgumentException("Your key chain file is damaged (it isn't valid JSON).");
        }
        if (root == null || !FORMAT.equals(root.path("format").asText())) {
            throw new IllegalArgumentException("This file isn't a NextPad key chain.");
        }
        if (root.path("version").asInt(0) > VERSION) {
            throw new IllegalArgumentException("Your key chain was made by a newer version of NextPad. Update NextPad.");
        }
        JsonNode cur = root.path("current");
        Generation current = generation(cur);
        List<Previous> previous = new ArrayList<>();
        for (JsonNode node : root.path("previous")) {
            if (previous.size() >= MAX_PREVIOUS) {
                throw new IllegalArgumentException("Your key chain is damaged: it lists too many passwords.");
            }
            previous.add(new Previous(generation(node), bytes(node, "iv"), bytes(node, "key")));
        }
        return new KeyChain(current, bytes(cur, "iv"), bytes(cur, "check"), previous);
    }

    private static Generation generation(JsonNode node) {
        String keyId = node.path("keyId").asText("");
        if (!isValidKeyId(keyId)) {
            throw new IllegalArgumentException("Your key chain is damaged: a password id is missing or invalid.");
        }
        if (!"PBKDF2-HMAC-SHA256".equals(node.path("kdf").asText("PBKDF2-HMAC-SHA256"))) {
            throw new IllegalArgumentException("Your key chain uses a key method this NextPad doesn't know. Update NextPad.");
        }
        int iterations = node.path("iterations").asInt(0);
        if (iterations < 1 || iterations > SecureNote.MAX_ITERATIONS) {
            throw new IllegalArgumentException("Your key chain is damaged: its key settings are invalid.");
        }
        return new Generation(keyId, iterations, bytes(node, "salt"));
    }

    private static byte[] bytes(JsonNode node, String field) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(node.path(field).asText(""));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Your key chain is damaged: \"" + field + "\" is not valid.", e);
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Your key chain is damaged: \"" + field + "\" is missing.");
        }
        return bytes;
    }

    private static String encode(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
