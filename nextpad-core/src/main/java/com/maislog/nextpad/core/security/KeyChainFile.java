package com.maislog.nextpad.core.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Where the key chain lives: {@code keychain.json} in a folder (by default the application data folder; the user
 * may pick another, e.g. a synced one). Writes are atomic and keep the previous version as {@code keychain.json.bak}.
 * Nothing here ever creates a key chain on its own or deletes one silently.
 */
public final class KeyChainFile {

    public static final String FILE_NAME = "keychain.json";
    static final String BACKUP_NAME = FILE_NAME + ".bak";
    private static final String TEMP_NAME = FILE_NAME + ".tmp";

    private final Path folder;

    public KeyChainFile(Path folder) {
        this.folder = folder.toAbsolutePath().normalize();
    }

    public Path folder() {
        return folder;
    }

    public Path path() {
        return folder.resolve(FILE_NAME);
    }

    /** Whether the folder is there (an unplugged drive or a stopped sync client make it disappear). */
    public boolean folderAvailable() {
        return Files.isDirectory(folder);
    }

    public boolean exists() {
        return Files.isRegularFile(path());
    }

    /**
     * The key chain, or null if there is none yet.
     *
     * @throws IOException              if it can't be read
     * @throws IllegalArgumentException if it is damaged or from a newer NextPad
     */
    public KeyChain read() throws IOException {
        if (!exists()) {
            return null;
        }
        return KeyChain.parse(Files.readString(path(), StandardCharsets.UTF_8));
    }

    /**
     * Writes the key chain: to a temporary file first, then renamed over the old one, whose previous content is
     * kept as {@code keychain.json.bak}. The folder must exist (it is never created here: a missing custom folder
     * means "not connected", and a new key chain there would orphan the real one).
     */
    public void write(KeyChain chain) throws IOException {
        writeText(chain.toJson());
    }

    private void writeText(String json) throws IOException {
        if (!folderAvailable()) {
            throw new IOException("The key chain folder isn't available: " + folder);
        }
        Path temp = folder.resolve(TEMP_NAME);
        Files.writeString(temp, json, StandardCharsets.UTF_8);
        if (exists()) {
            Files.copy(path(), folder.resolve(BACKUP_NAME), StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            Files.move(temp, path(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, path(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Moves the key chain to another folder: copied, read back and compared, and only then removed here (with its
     * backup). With {@code replace} false, an existing key chain at the destination is an error.
     */
    public KeyChainFile moveTo(Path otherFolder, boolean replace) throws IOException {
        KeyChainFile target = new KeyChainFile(otherFolder);
        if (target.folder().equals(folder)) {
            return this;
        }
        if (!target.folderAvailable()) {
            throw new IOException("The folder doesn't exist: " + target.folder());
        }
        if (target.exists() && !replace) {
            throw new IOException("There is already a key chain in " + target.folder());
        }
        if (exists()) {
            String json = Files.readString(path(), StandardCharsets.UTF_8);
            KeyChain.parse(json); // never move a damaged file over a good one
            target.writeText(json);
            if (!json.equals(Files.readString(target.path(), StandardCharsets.UTF_8))) {
                throw new IOException("The copy in " + target.folder() + " doesn't match; the key chain stays where it was.");
            }
            Files.deleteIfExists(path());
            Files.deleteIfExists(folder.resolve(BACKUP_NAME));
        }
        return target;
    }

    /**
     * Copies a sync client left next to the key chain ("keychain (conflicted copy).json", "keychain-PC.json"):
     * they are never used, only pointed out.
     */
    public List<Path> conflictCopies() {
        List<Path> copies = new ArrayList<>();
        if (!folderAvailable()) {
            return copies;
        }
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(Files::isRegularFile).forEach(f -> {
                String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.startsWith("keychain") && name.endsWith(".json") && !name.equals(FILE_NAME)) {
                    copies.add(f);
                }
            });
        } catch (IOException ignored) {
            // nothing to point out
        }
        return copies;
    }
}
