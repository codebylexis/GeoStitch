package geostitch.pattern;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class CrochetPatternTest {

    @Test
    void transitionsReadLikeAPattern() {
        assertEquals("6 inc", CrochetPattern.describe(StitchMatcher.evenSteps(6, 12)));
        assertEquals("(sc, inc) × 6", CrochetPattern.describe(StitchMatcher.evenSteps(12, 18)));
        assertEquals("(2 sc, dec) × 6", CrochetPattern.describe(StitchMatcher.evenSteps(24, 18)));
        assertEquals("18 sc", CrochetPattern.describe(StitchMatcher.evenSteps(18, 18)));
        assertEquals("(3 sc, inc) × 2, (2 sc, inc) × 4", CrochetPattern.describe(StitchMatcher.evenSteps(20, 26)));
        assertEquals("5 inc, inc3", CrochetPattern.describe(StitchMatcher.evenSteps(6, 13)));
    }

    /** Works through the text and checks that it uses up the old row and produces the new one. */
    @Test
    void everyTransitionAddsUp() {
        Pattern token = Pattern.compile("\\(([^)]*)\\) × (\\d+)|([^,()]+)");
        for (int from = 3; from <= 40; from++) {
            for (int to = 3; to <= 40; to++) {
                int[] total = new int[2];
                String text = CrochetPattern.describe(StitchMatcher.evenSteps(from, to));
                Matcher matcher = token.matcher(text);
                while (matcher.find()) {
                    if (matcher.group(1) == null) {
                        count(matcher.group(3), 1, total);
                    } else {
                        for (String part : matcher.group(1).split(",")) {
                            count(part, Integer.parseInt(matcher.group(2)), total);
                        }
                    }
                }
                assertArrayEquals(new int[] {from, to}, total, from + " to " + to + ": " + text);
            }
        }
    }

    private static void count(String part, int times, int[] total) {
        if (part.isBlank()) return;
        String[] words = part.trim().split(" ");
        int repeat = times * (words.length == 2 ? Integer.parseInt(words[0]) : 1);
        String stitch = words[words.length - 1];
        int size = stitch.equals("sc") ? 1 : stitch.length() == 3 ? 2 : Integer.parseInt(stitch.substring(3));
        total[0] += repeat * (stitch.startsWith("dec") ? size : 1);
        total[1] += repeat * (stitch.startsWith("inc") ? size : 1);
    }

    /** A flat circle of the given length around the y axis. */
    private static Row circle(double length, double y) {
        List<Row.Point> points = new ArrayList<>();
        double r = length / (2 * Math.PI);
        for (int i = 0; i <= 200; i++) {
            double a = 2 * Math.PI * i / 200;
            points.add(new Row.Point(new double[] {r * Math.cos(a), y, r * Math.sin(a)}, length * i / 200, 0));
        }
        return new Row(y, points);
    }

    private static CrochetPattern circles(double width, double height, double... lengths) {
        List<Row> rows = new ArrayList<>();
        for (double length : lengths) rows.add(circle(length, rows.size() * height));
        return CrochetPattern.fromRows(rows, width, height, false);
    }

    @Test
    void roundShapesGetEvenlySpreadShaping() {
        String text = circles(0.5, 0.5, 3.1, 5.8, 9.2, 6.1, 0.6).instructions();
        assertTrue(text.contains("Row 1: 6 sc in a magic ring [6]\nRow 2: 6 inc [12]\nRow 3: (sc, inc) × 6 [18]\n"
                + "Row 4: (sc, dec) × 6 [12]\n"), text);
        assertTrue(text.endsWith("gather the last 12 stitches and pull closed.\n"), text);
    }

    @Test
    void sharplyDecreasedLastRowIsGatheredInstead() {
        assertArrayEquals(new int[] {15, 9}, CrochetPattern.stitchCounts(new double[] {15, 9, 3}, 1, false));
        assertArrayEquals(new int[] {15, 9, 5}, CrochetPattern.stitchCounts(new double[] {15, 9, 5}, 1, false));
        assertArrayEquals(new int[] {22, 16, 8}, CrochetPattern.stitchCounts(new double[] {22, 16, 5}, 1, false));
        assertArrayEquals(new int[] {24, 8}, CrochetPattern.stitchCounts(new double[] {24, 8}, 1, false));
    }

    @Test
    void impracticalInstructionsCarryAWarning() {
        assertTrue(circles(1, 1, 6, 12, 18).warnings().isEmpty());
        List<String> ring = circles(1, 6, 37, 74).warnings();
        assertEquals(1, ring.size());
        assertTrue(ring.get(0).contains("Row 1 has 37 stitches"), ring.get(0));
        CrochetPattern steep = circles(1, 1, 3, 20);
        assertTrue(steep.warnings().get(0).startsWith("Row 2 needs 7 stitches in one stitch"));
    }

    @Test
    void warningsNameTheLargestStepEvenIfTheRowChangesTheOtherWay() {
        int[] shrinksButIncreases = {1, 4, -2, -2, -2, -2, -2, -2};
        int[] growsButDecreases = {-4, 3, 3, 3, 1};
        assertEquals("Row 2 needs 4 stitches in one stitch", firstWarning(14, 11, shrinksButIncreases));
        assertEquals("Row 2 needs 4 stitches joined into one", firstWarning(8, 11, growsButDecreases));
    }

    private static String firstWarning(int from, int to, int[] steps) {
        CrochetPattern pattern = new CrochetPattern(1, 1, false, new int[] {from, to}, List.of(steps));
        return pattern.warnings().stream().filter(w -> w.startsWith("Row 2")).findFirst().orElseThrow().split("\\.")[0];
    }

    @Test
    void shapingOfAlternateRowsIsStaggered() {
        assertEquals("(3 sc, inc) × 6", CrochetPattern.describe(StitchMatcher.evenSteps(24, 30, false)));
        assertEquals("2 sc, inc, (3 sc, inc) × 5, sc", CrochetPattern.describe(StitchMatcher.evenSteps(24, 30, true)));
        for (int from = 3; from <= 40; from++) {
            for (int to = 3; to <= 40; to++) {
                int[] shifted = StitchMatcher.evenSteps(from, to, true);
                int[] plain = StitchMatcher.evenSteps(from, to);
                Arrays.sort(shifted);
                Arrays.sort(plain);
                assertArrayEquals(plain, shifted);
            }
        }
    }

    @Test
    void longRowsShowRunningCounts() {
        int[] steps = {1, 1, 2, 1, -2, 1, 1, 1, 2, 2, 1};
        assertEquals("2 sc {2}, inc {4}, sc {5}, dec {6}, 3 sc {9}, 2 inc {13}, sc", CrochetPattern.describe(steps, 4));
        assertEquals("2 sc, inc, sc, dec, 3 sc, 2 inc, sc", CrochetPattern.describe(steps));
    }

    @Test
    void necksAreFound() {
        assertEquals(6, circles(1, 1, 6, 14, 24, 30, 24, 16, 22, 28, 20, 10).narrowRow());
        assertEquals(0, circles(1, 1, 6, 14, 24, 30, 28, 30, 24, 16, 10).narrowRow());
        assertEquals(0, circles(1, 1, 6, 12, 10, 12, 12).narrowRow(), "small pieces are only a few stitches off");
    }

    @Test
    void openPiecesKeepTheirLastRow() {
        assertArrayEquals(new int[] {15, 9, 3}, CrochetPattern.stitchCounts(new double[] {15, 9, 3}, 1, true));
    }

    @Test
    void warpingHandlesVeryLargeSteps() {
        double[] target = {64, 192, 320};
        assertArrayEquals(new int[] {128, 128, 128}, StitchMatcher.warp(target, 384));
    }

    @Test
    void stitchesThatDoNotFitAreRejected() {
        assertThrows(PatternException.class, () -> CrochetPattern.stitchCounts(new double[] {1, 1}, 1, false));
        assertThrows(PatternException.class, () -> CrochetPattern.stitchCounts(new double[] {6, 1, 6}, 1, false));
        assertThrows(PatternException.class, () -> CrochetPattern.stitchCounts(new double[] {6, 60}, 0.001, false));
    }

    @Test
    void warpingUsesUpBothRowsAndFollowsTheTargets() {
        int m = 20;
        for (int n : new int[] {7, 10, 19, 20, 23, 40, 65}) {
            // All of the growth (or shrinkage) belongs in the first half of the row.
            double[] target = new double[m];
            for (int i = 0; i < m; i++) {
                double s = (i + 0.5) / m;
                target[i] = n * (n >= m ? Math.min(1, 1.5 * s) : Math.max(0, 1.5 * s - 0.5));
            }
            int from = 0;
            int to = 0;
            for (int step : StitchMatcher.warp(target, n)) {
                from += Math.max(-step, 1);
                to += Math.max(step, 1);
            }
            assertEquals(m, from);
            assertEquals(n, to);
        }
        double[] shifted = {0.5, 1.5, 3, 5, 6.5, 7.5};
        assertArrayEquals(new int[] {1, 1, 2, 2, 1, 1}, StitchMatcher.warp(shifted, 8));
    }
}
