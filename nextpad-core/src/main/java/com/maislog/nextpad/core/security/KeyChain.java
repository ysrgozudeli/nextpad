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
 * <p>
 * An optional <em>recovery key</em> ({@link RecoveryKey}) has its own wrapping key {@code R}: notes get a second slot
 * wrapped with {@code R}, and the chain stores {@code R} (wrapped with {@code W}, so new notes get that slot) and
 * {@code W} (wrapped with {@code R}, so the recovery key can unlock the chain when the password is forgotten).
 * The recovery key's text is never stored. Replaced or removed recovery keys are listed in {@code retiredRecovery},
 * so notes drop their slots on the next save.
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

    /** Recovery keys have about 125 random bits, so their key derivation can be lighter than a password's. */
    static final int RECOVERY_ITERATIONS = 100_000;
    private static final int MAX_RETIRED = 1000;

    private final Generation current;
    private final byte[] checkIv;
    private final byte[] check;
    private final List<Previous> previous;
    private final Recovery recovery;
    private final List<String> retiredRecovery;

    /** A generation's public part: its id, and how its wrapping key is derived from the password. */
    private record Generation(String keyId, int iterations, byte[] salt) {
    }

    /** An earlier generation: its wrapping key, encrypted with the current one. */
    private record Previous(Generation generation, byte[] iv, byte[] key) {
    }

    /** The recovery key: how its wrapping key is derived, that key wrapped with W, and W wrapped with it. */
    private record Recovery(Generation generation, String created, byte[] iv, byte[] key, byte[] chainIv, byte[] chainKey) {
    }

    private KeyChain(Generation current, byte[] checkIv, byte[] check, List<Previous> previous, Recovery recovery,
                     List<String> retiredRecovery) {
        this.current = current;
        this.checkIv = checkIv;
        this.check = check;
        this.previous = List.copyOf(previous);
        this.recovery = recovery;
        this.retiredRecovery = List.copyOf(retiredRecovery);
    }

    /** A first key chain for a new NextPad password. Slow on purpose (about half a second). */
    public static Unlocked create(char[] password) {
        return create(password, SecureNote.DEFAULT_ITERATIONS);
    }

    static Unlocked create(char[] password, int iterations) {
        Generation generation = newGeneration(iterations);
        SecretKey wrappingKey = SecureNote.deriveKey(password, generation.salt(), iterations);
        return build(generation, wrappingKey, List.of(), null, null, null, List.of());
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

    /** Whether a recovery key is set up. */
    public boolean hasRecovery() {
        return recovery != null;
    }

    /** When the recovery key was created (yyyy-MM-dd), or null. */
    public String recoveryCreated() {
        return recovery == null ? null : recovery.created();
    }

    /**
     * Unlocks the key chain with the recovery key, e.g. when the password is forgotten. Then a new password can be set
     * with {@link Unlocked#changePassword}, keeping every earlier generation.
     *
     * @throws SecureNote.WrongPasswordException if there is no recovery key or it isn't this one
     */
    public Unlocked unlockWithRecovery(String recoveryKey) throws SecureNote.WrongPasswordException {
        String normalized = RecoveryKey.normalize(recoveryKey);
        if (recovery == null || normalized == null) {
            throw new SecureNote.WrongPasswordException();
        }
        Generation g = recovery.generation();
        SecretKey recoveryWrapping = SecureNote.deriveKey(normalized.toCharArray(), g.salt(), g.iterations());
        byte[] raw;
        try {
            raw = SecureNote.decrypt(recoveryWrapping, recovery.chainIv(), recovery.chainKey(), chainAad(g.keyId()));
        } catch (AEADBadTagException e) {
            throw new SecureNote.WrongPasswordException();
        }
        SecretKey wrappingKey = new SecretKeySpec(raw, "AES");
        Arrays.fill(raw, (byte) 0);
        try {
            SecureNote.decrypt(wrappingKey, checkIv, check, CHECK_AAD);
        } catch (AEADBadTagException e) {
            throw new IllegalArgumentException("Your key chain is damaged: its recovery entry doesn't match.");
        }
        return new Unlocked(this, wrappingKey);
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

        /** The recovery key's id, how its wrapping key is derived, and that key (for a note's recovery slot); null if none. */
        RecoverySlotKey recoverySlotKey() {
            if (chain.recovery == null) {
                return null;
            }
            Generation g = chain.recovery.generation();
            return new RecoverySlotKey(g.keyId(), g.iterations(), g.salt().clone(), unwrapRecovery());
        }

        /** Whether a note's recovery slot belongs to this chain (its current or a retired recovery key). */
        boolean isOwnRecovery(String keyId) {
            return keyId != null && ((chain.recovery != null && chain.recovery.generation().keyId().equals(keyId))
                    || chain.retiredRecovery.contains(keyId));
        }

        private SecretKey unwrapRecovery() {
            Recovery r = chain.recovery;
            try {
                byte[] raw = SecureNote.decrypt(wrappingKey, r.iv(), r.key(), recoveryAad(r.generation().keyId()));
                try {
                    return new SecretKeySpec(raw, "AES");
                } finally {
                    Arrays.fill(raw, (byte) 0);
                }
            } catch (AEADBadTagException e) {
                throw new IllegalArgumentException("Your key chain is damaged: its recovery entry was changed.");
            }
        }

        /**
         * A new recovery key: returns the key chain with it and the key's text, to show once. A previous recovery key
         * is retired (notes drop its slot when they are next saved). Fast enough (about a tenth of a second).
         */
        public NewRecoveryKey createRecoveryKey() {
            return createRecoveryKey(RECOVERY_ITERATIONS);
        }

        NewRecoveryKey createRecoveryKey(int iterations) {
            String text = RecoveryKey.generate();
            Generation g = newGeneration(iterations);
            SecretKey recoveryWrapping = SecureNote.deriveKey(RecoveryKey.normalize(text).toCharArray(), g.salt(), iterations);
            Unlocked next = build(chain.current, wrappingKey, chain.previous, g, recoveryWrapping, today(), retiredPlusCurrent());
            return new NewRecoveryKey(next, text);
        }

        /** The key chain without a recovery key; notes drop its slot when they are next saved. */
        public Unlocked removeRecoveryKey() {
            return build(chain.current, wrappingKey, chain.previous, null, null, null, retiredPlusCurrent());
        }

        private List<String> retiredPlusCurrent() {
            List<String> retired = new ArrayList<>(chain.retiredRecovery);
            if (chain.recovery != null) {
                retired.add(chain.recovery.generation().keyId());
            }
            return retired.size() > MAX_RETIRED ? retired.subList(retired.size() - MAX_RETIRED, retired.size()) : retired;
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
            // The recovery key stays: wrapped again for the new password, and able to unlock the new chain.
            Generation recoveryGeneration = chain.recovery == null ? null : chain.recovery.generation();
            SecretKey recoveryWrapping = chain.recovery == null ? null : unwrapRecovery();
            String created = chain.recovery == null ? null : chain.recovery.created();
            return build(generation, next, kept, recoveryGeneration, recoveryWrapping, created, chain.retiredRecovery);
        }
    }

    /** A new recovery key: the key chain that has it, and its text (shown once, never stored). */
    public record NewRecoveryKey(Unlocked chain, String text) {
    }

    /** What a note's recovery slot needs. */
    record RecoverySlotKey(String keyId, int iterations, byte[] salt, SecretKey wrappingKey) {
    }

    private static Unlocked build(Generation generation, SecretKey wrappingKey, List<Previous> previous,
                                  Generation recoveryGeneration, SecretKey recoveryWrapping, String recoveryCreated,
                                  List<String> retiredRecovery) {
        byte[] iv = SecureNote.random(12);
        byte[] check = SecureNote.encrypt(wrappingKey, iv, CHECK_TEXT.getBytes(StandardCharsets.UTF_8), CHECK_AAD);
        Recovery recovery = null;
        if (recoveryGeneration != null) {
            String id = recoveryGeneration.keyId();
            byte[] recoveryIv = SecureNote.random(12);
            byte[] chainIv = SecureNote.random(12);
            byte[] recoveryRaw = recoveryWrapping.getEncoded();
            byte[] chainRaw = wrappingKey.getEncoded();
            try {
                recovery = new Recovery(recoveryGeneration, recoveryCreated,
                        recoveryIv, SecureNote.encrypt(wrappingKey, recoveryIv, recoveryRaw, recoveryAad(id)),
                        chainIv, SecureNote.encrypt(recoveryWrapping, chainIv, chainRaw, chainAad(id)));
            } finally {
                Arrays.fill(recoveryRaw, (byte) 0);
                Arrays.fill(chainRaw, (byte) 0);
            }
        }
        return new Unlocked(new KeyChain(generation, iv, check, previous, recovery, retiredRecovery), wrappingKey);
    }

    private static String today() {
        return java.time.LocalDate.now().toString();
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

    private static byte[] recoveryAad(String keyId) {
        return (FORMAT + "/1/recovery/" + keyId).getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] chainAad(String keyId) {
        return (FORMAT + "/1/chain/" + keyId).getBytes(StandardCharsets.US_ASCII);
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
        json.append(previous.isEmpty() ? "]" : "\n  ]");
        if (recovery != null) {
            json.append(",\n  \"recovery\": { ").append(generationJson(recovery.generation()))
                    .append(recovery.created() != null ? ", \"created\": \"" + recovery.created() + "\"" : "")
                    .append(", \"iv\": \"").append(encode(recovery.iv())).append("\", \"key\": \"").append(encode(recovery.key()))
                    .append("\", \"chainIv\": \"").append(encode(recovery.chainIv()))
                    .append("\", \"chainKey\": \"").append(encode(recovery.chainKey())).append("\" }");
        }
        if (!retiredRecovery.isEmpty()) {
            json.append(",\n  \"retiredRecovery\": [");
            for (int i = 0; i < retiredRecovery.size(); i++) {
                json.append(i == 0 ? "" : ", ").append('"').append(retiredRecovery.get(i)).append('"');
            }
            json.append("]");
        }
        json.append("\n}\n");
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
        Recovery recovery = null;
        JsonNode rec = root.path("recovery");
        if (rec.isObject()) {
            String created = rec.path("created").asText("");
            recovery = new Recovery(generation(rec), created.matches("\\d{4}-\\d{2}-\\d{2}") ? created : null,
                    bytes(rec, "iv"), bytes(rec, "key"), bytes(rec, "chainIv"), bytes(rec, "chainKey"));
        }
        List<String> retired = new ArrayList<>();
        for (JsonNode id : root.path("retiredRecovery")) {
            if (isValidKeyId(id.asText("")) && retired.size() < MAX_RETIRED) {
                retired.add(id.asText());
            }
        }
        return new KeyChain(current, bytes(cur, "iv"), bytes(cur, "check"), previous, recovery, retired);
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
