package com.maislog.nextpad.core.document;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compares two texts line by line and reports which lines of the newer text are new or changed, so the
 * editor can mark unsaved edits in the line numbers (see {@code ChangeMarks}).
 *
 * <p>The common prefix and suffix are trimmed first, so an edit in a large file costs about the size of
 * the edit rather than the size of the file. Only a middle that still does not fit the table below is
 * taken as changed whole, instead of being matched line by line.
 *
 * <p>Both texts are expected with plain LF line ends, the way the editor holds them.
 */
public final class LineDiff {

    /**
     * Comparison table cells (baseline lines x current lines) beyond which the middle is marked as changed
     * without being matched. Keeps the diff cheap; a middle that big is a rewrite anyway.
     */
    private static final long MAX_CELLS = 1_000_000L;

    /**
     * A run of changed lines, {@code [start, end)} of 0-based line indices in the newer text.
     */
    public record Range(int start, int end) {
        public int length() {
            return end - start;
        }
    }

    private LineDiff() {
    }

    /**
     * The lines of {@code current} that are not in {@code baseline}: added or changed lines, as ranges of
     * 0-based line indices, sorted and not overlapping. A removed line has no place to be marked, so
     * removals alone give an empty list. A null baseline gives an empty list.
     */
    public static List<Range> changedRanges(String baseline, String current) {
        if (baseline == null || baseline.equals(current)) {
            return List.of();
        }
        String[] before = split(baseline);
        String[] after = split(current);

        int prefix = 0;
        while (prefix < before.length && prefix < after.length && before[prefix].equals(after[prefix])) {
            prefix++;
        }
        int suffix = 0;
        while (suffix < before.length - prefix && suffix < after.length - prefix
                && before[before.length - 1 - suffix].equals(after[after.length - 1 - suffix])) {
            suffix++;
        }

        int from = prefix;                      // first line of the middle, in both texts
        int beforeEnd = before.length - suffix; // exclusive
        int afterEnd = after.length - suffix;   // exclusive

        boolean[] changed = new boolean[Math.max(0, afterEnd - from)];
        markMiddle(before, from, beforeEnd, after, from, afterEnd, changed);

        List<Range> ranges = new ArrayList<>();
        int start = -1;
        for (int i = 0; i < changed.length; i++) {
            if (changed[i]) {
                if (start < 0) {
                    start = i;
                }
            } else if (start >= 0) {
                ranges.add(new Range(from + start, from + i));
                start = -1;
            }
        }
        if (start >= 0) {
            ranges.add(new Range(from + start, from + changed.length));
        }
        return ranges;
    }

    /** Fills {@code changed} with the lines of the middle of {@code after} that the baseline does not have. */
    private static void markMiddle(String[] before, int bStart, int bEnd,
                                   String[] after, int aStart, int aEnd, boolean[] changed) {
        int n = bEnd - bStart; // baseline lines in the middle
        int m = aEnd - aStart; // current lines in the middle
        if (m == 0) {
            return; // nothing added or changed in the middle
        }
        if (n == 0) {
            Arrays.fill(changed, true); // pure insertion
            return;
        }
        if ((long) n * m > MAX_CELLS) {
            Arrays.fill(changed, true); // too big to match line by line
            return;
        }

        // dp[i][j]: how many lines of the two middles, from i and j on, can be matched in order.
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                dp[i][j] = before[bStart + i].equals(after[aStart + j])
                        ? dp[i + 1][j + 1] + 1
                        : Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }

        // Walk the table: a matched line is unchanged, a skipped baseline line was removed, and a current
        // line reached without a match is new or changed.
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (before[bStart + i].equals(after[aStart + j])) {
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++;
            } else {
                changed[j] = true;
                j++;
            }
        }
        while (j < m) {
            changed[j] = true;
            j++;
        }
    }

    /**
     * The lines in {@code ranges} that are not in {@code remove}, both sorted and not overlapping (as
     * {@link #changedRanges} gives them). Used to show "changed and saved" lines apart from unsaved ones.
     */
    public static List<Range> subtract(List<Range> ranges, List<Range> remove) {
        List<Range> result = new ArrayList<>();
        int k = 0;
        for (Range range : ranges) {
            while (k < remove.size() && remove.get(k).end() <= range.start()) {
                k++;
            }
            int start = range.start();
            for (int r = k; r < remove.size() && remove.get(r).start() < range.end(); r++) {
                Range cut = remove.get(r);
                if (cut.start() > start) {
                    result.add(new Range(start, cut.start()));
                }
                start = Math.max(start, cut.end());
            }
            if (start < range.end()) {
                result.add(new Range(start, range.end()));
            }
        }
        return result;
    }

    /** Splits into lines the way the editor's paragraphs are: a trailing line break leaves one more line. */
    private static String[] split(String text) {
        return text.split("\n", -1);
    }
}