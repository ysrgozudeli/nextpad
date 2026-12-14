package com.maislog.nextpad.core.config;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentFilesTest {

    private static Path p(String name) {
        return Path.of(name).toAbsolutePath().normalize();
    }

    @Test
    void newestFirstWithoutDuplicates() {
        RecentFiles recent = new RecentFiles(10);
        recent.add(Path.of("a.txt"));
        recent.add(Path.of("b.txt"));
        recent.add(Path.of("./a.txt")); // same file, moves to the top
        assertEquals(List.of(p("a.txt"), p("b.txt")), recent.list());
    }

    @Test
    void keepsAtMostCapacity() {
        RecentFiles recent = new RecentFiles(3);
        for (String name : List.of("1", "2", "3", "4", "5")) {
            recent.add(Path.of(name));
        }
        assertEquals(List.of(p("5"), p("4"), p("3")), recent.list());
    }

    @Test
    void encodeDecodeKeepsOrder() {
        RecentFiles recent = new RecentFiles(10);
        recent.add(Path.of("old.txt"));
        recent.add(Path.of("new.txt"));
        assertEquals(recent.list(), RecentFiles.decode(recent.encode(), 10).list());
    }

    @Test
    void decodeToleratesNothingStored() {
        assertTrue(RecentFiles.decode(null, 10).list().isEmpty());
        assertTrue(RecentFiles.decode("\n  \n", 10).list().isEmpty());
    }

    @Test
    void encodedValueFitsPreferences() {
        RecentFiles recent = new RecentFiles(500);
        for (int i = 0; i < 500; i++) {
            recent.add(Path.of("folder-with-a-long-name-" + i, "file-" + i + ".txt"));
        }
        assertTrue(recent.encode().length() <= RecentFiles.MAX_STORED_LENGTH);
    }
}
