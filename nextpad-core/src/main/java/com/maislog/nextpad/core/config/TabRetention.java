package com.maislog.nextpad.core.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Which tabs to close automatically because nobody has looked at them for a while.
 * Only tabs that can be closed without losing anything qualify: a saved file with no unsaved changes,
 * not pinned, and not the tab on screen. Untitled tabs are never closed.
 */
public final class TabRetention {

    /** What the rule needs to know about a tab. */
    public record Candidate<T>(T tab, boolean hasFile, boolean modified, boolean pinned, boolean selected,
                               long lastViewedMillis) {
    }

    private TabRetention() {
    }

    public static <T> List<T> tabsToClose(List<Candidate<T>> tabs, long nowMillis, int days) {
        long limit = nowMillis - Duration.ofDays(Math.max(1, days)).toMillis();
        List<T> close = new ArrayList<>();
        for (Candidate<T> c : tabs) {
            if (c.hasFile() && !c.modified() && !c.pinned() && !c.selected()
                    && c.lastViewedMillis() > 0 && c.lastViewedMillis() < limit) {
                close.add(c.tab());
            }
        }
        return close;
    }
}
