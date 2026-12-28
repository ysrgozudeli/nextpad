package com.maislog.nextpad.core.document;

import com.maislog.nextpad.core.document.LineDiff.Range;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LineDiffTest {

    @Test
    void identicalTextsHaveNoChanges() {
        assertEquals(List.of(), LineDiff.changedRanges("a\nb\nc", "a\nb\nc"));
        assertEquals(List.of(), LineDiff.changedRanges("", ""));
    }

    @Test
    void nullBaselineHasNoChanges() {
        assertEquals(List.of(), LineDiff.changedRanges(null, "a\nb"));
    }

    @Test
    void changedLineInTheMiddleIsMarked() {
        assertEquals(list(range(1, 2)), LineDiff.changedRanges("a\nb\nc", "a\nB\nc"));
    }

    @Test
    void insertedLineIsMarked() {
        assertEquals(list(range(1, 2)), LineDiff.changedRanges("a\nc", "a\nb\nc"));
    }

    @Test
    void severalInsertedLinesAreOneRange() {
        assertEquals(list(range(1, 3)), LineDiff.changedRanges("a\nd", "a\nb\nc\nd"));
    }

    @Test
    void removedLineIsNotMarked() {
        assertEquals(List.of(), LineDiff.changedRanges("a\nb\nc", "a\nc"));
    }

    @Test
    void changedLineAtTheStartAndEnd() {
        assertEquals(list(range(0, 1), range(2, 3)), LineDiff.changedRanges("a\nm\nb", "A\nm\nB"));
    }

    @Test
    void twoSeparateChangesAreTwoRanges() {
        assertEquals(list(range(1, 2), range(4, 5)), LineDiff.changedRanges("a\nb\nc\nd\ne", "a\nB\nc\nd\nE"));
    }

    @Test
    void wholeTextReplacedIsOneRange() {
        assertEquals(list(range(0, 3)), LineDiff.changedRanges("a\nb\nc", "x\ny\nz"));
    }

    @Test
    void emptyToTextMarksEverything() {
        assertEquals(list(range(0, 2)), LineDiff.changedRanges("", "a\nb"));
    }

    @Test
    void textToEmptyMarksTheLineThatIsLeft() {
        // Deleting everything leaves one empty line, which the baseline does not have.
        assertEquals(list(range(0, 1)), LineDiff.changedRanges("a\nb", ""));
    }

    @Test
    void trailingLineBreakIsAMatch() {
        assertEquals(List.of(), LineDiff.changedRanges("a\n", "a\n"));
        assertEquals(list(range(1, 2)), LineDiff.changedRanges("a\n", "a\nb\n"));
    }

    @Test
    void carriageReturnsAreNotLineBreaksHere() {
        // The editor holds LF only; a lone CR is part of the line.
        assertEquals(List.of(), LineDiff.changedRanges("a\rb", "a\rb"));
    }

    @Test
    void repeatedLinesAreMatchedInOrder() {
        assertEquals(List.of(), LineDiff.changedRanges("a\na\na", "a\na\na"));
        assertEquals(list(range(1, 2)), LineDiff.changedRanges("a\na\na", "a\nb\na"));
    }

    @Test
    void rangesAreSortedAndInsideTheText() {
        String baseline = "l0\nl1\nl2\nl3\nl4\nl5\nl6\nl7\nl8\nl9";
        String current = "l0\nX\nl2\nl3\nl4\nl5\nl6\nl7\nY\nl9";
        List<Range> ranges = LineDiff.changedRanges(baseline, current);
        assertEquals(list(range(1, 2), range(8, 9)), ranges);
        for (Range range : ranges) {
            assertTrue(range.start() >= 0 && range.length() > 0
                    && range.end() <= current.split("\n", -1).length);
        }
    }

    @Test
    void largeMiddleIsMarkedWholeRatherThanMatched() {
        // Beyond the table the diff gives up on matching and marks the middle, which is still correct.
        StringBuilder before = new StringBuilder();
        StringBuilder middle = new StringBuilder();
        for (int i = 0; i < 1200; i++) {
            before.append("b").append(i).append('\n');
            middle.append("a").append(i).append('\n');
        }
        String baseline = "head\n" + before + "tail";
        String current = "head\n" + middle + "tail";
        List<Range> ranges = LineDiff.changedRanges(baseline, current);
        assertEquals(list(range(1, 1201)), ranges);
    }

    @Test
    void rangeReportsItsLength() {
        assertEquals(3, new Range(2, 5).length());
    }

    private static List<Range> list(Range... ranges) {
        return List.of(ranges);
    }

    private static Range range(int start, int end) {
        return new Range(start, end);
    }

    @Test
    void subtractRemovesTheUnsavedLinesFromTheSavedOnes() {
        assertEquals(list(range(0, 2), range(5, 6)),
                LineDiff.subtract(list(range(0, 6)), list(range(2, 5))));
        assertEquals(list(range(3, 4)), LineDiff.subtract(list(range(0, 4)), list(range(0, 3))));
        assertEquals(List.of(), LineDiff.subtract(list(range(1, 3)), list(range(0, 5))));
        assertEquals(list(range(1, 3), range(7, 9)),
                LineDiff.subtract(list(range(1, 3), range(6, 9)), list(range(4, 7))));
        assertEquals(list(range(1, 2)), LineDiff.subtract(list(range(1, 2)), List.of()));
    }

    @Test
    void savedAndUnsavedLinesTogether() {
        // Opened as "a b c d", saved as "A b c d", now "A b C d": line 0 is saved, line 2 unsaved.
        String original = "a\nb\nc\nd";
        String saved = "A\nb\nc\nd";
        String current = "A\nb\nC\nd";
        List<Range> unsaved = LineDiff.changedRanges(saved, current);
        assertEquals(list(range(2, 3)), unsaved);
        assertEquals(list(range(0, 1)), LineDiff.subtract(LineDiff.changedRanges(original, current), unsaved));
    }
}
