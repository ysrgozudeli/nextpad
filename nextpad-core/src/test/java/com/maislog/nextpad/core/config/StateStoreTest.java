package com.maislog.nextpad.core.config;

import com.maislog.nextpad.core.config.TabRetention.Candidate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateStoreTest {

    @TempDir
    Path dir;

    @Test
    void defaultsWhenNothingStored() {
        StateStore store = new StateStore(dir);
        assertFalse(store.exists());
        Settings settings = store.loadSettings();
        assertFalse(settings.autoCloseUnusedTabs);
        assertEquals(90, settings.autoCloseAfterDays);
        assertTrue(store.loadSession().tabs.isEmpty());
    }

    @Test
    void settingsAndSessionRoundTrip() throws Exception {
        StateStore store = new StateStore(dir);
        Settings settings = new Settings();
        settings.autoCloseUnusedTabs = true;
        settings.autoCloseAfterDays = 30;
        store.saveSettings(settings);

        SessionState session = new SessionState();
        SessionState.TabState tab = new SessionState.TabState();
        tab.path = "C:/notes/todo.md";
        tab.caret = 42;
        tab.scrollLine = 12.5;
        tab.preview = "MARKDOWN";
        tab.pinned = true;
        tab.lastViewed = 1234;
        session.tabs.add(tab);
        session.selectedTab = 0;
        session.recentFiles.add("C:/notes/todo.md");
        store.saveSession(session);

        assertTrue(store.exists());
        assertEquals(30, store.loadSettings().autoCloseAfterDays);
        SessionState loaded = store.loadSession();
        assertEquals(1, loaded.tabs.size());
        SessionState.TabState t = loaded.tabs.get(0);
        assertEquals("C:/notes/todo.md", t.path);
        assertEquals(42, t.caret);
        assertEquals(12.5, t.scrollLine);
        assertEquals("MARKDOWN", t.preview);
        assertTrue(t.pinned);
        assertEquals("text", t.kind);
        assertEquals(List.of("C:/notes/todo.md"), loaded.recentFiles);
    }

    @Test
    void brokenOrHandEditedFilesDoNotBreakStartup() throws Exception {
        StateStore store = new StateStore(dir);
        Files.writeString(store.sessionFile(), "{ not json");
        Files.writeString(store.settingsFile(), "{\"autoCloseUnusedTabs\": true, \"someFutureKey\": 1}");
        assertTrue(store.loadSession().tabs.isEmpty());
        assertTrue(store.loadSettings().autoCloseUnusedTabs);
    }

    @Test
    void backupsAreWrittenReadAndCleanedUp() throws Exception {
        StateStore store = new StateStore(dir);
        String a = store.writeBackup(null, "unsaved text");
        String b = store.writeBackup(null, "other");
        assertEquals("unsaved text", store.readBackup(a));
        assertEquals(a, store.writeBackup(a, "changed"));
        assertEquals("changed", store.readBackup(a));
        store.deleteBackupsExcept(List.of(a));
        assertEquals("changed", store.readBackup(a));
        assertNull(store.readBackup(b));
        assertNull(store.readBackup("../settings.json"));
    }

    @Test
    void retentionClosesOnlySafeOldTabs() {
        long now = Duration.ofDays(1000).toMillis();
        long old = now - Duration.ofDays(91).toMillis();
        long recent = now - Duration.ofDays(10).toMillis();
        List<Candidate<String>> tabs = List.of(
                new Candidate<>("old", true, false, false, false, old),
                new Candidate<>("recent", true, false, false, false, recent),
                new Candidate<>("unsaved", true, true, false, false, old),
                new Candidate<>("untitled", false, false, false, false, old),
                new Candidate<>("pinned", true, false, true, false, old),
                new Candidate<>("onScreen", true, false, false, true, old),
                new Candidate<>("neverViewed", true, false, false, false, 0));
        assertEquals(List.of("old"), TabRetention.tabsToClose(tabs, now, 90));
        assertEquals(List.of("old", "recent"), TabRetention.tabsToClose(tabs, now, 7));
    }
}
