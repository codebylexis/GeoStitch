package geostitch.pattern;

import org.junit.jupiter.api.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class CrochetPatternTest {

    @Test
    void transitionsReadLikeAPattern() {
        assertEquals("6 inc", CrochetPattern.transition(6, 12));
        assertEquals("(sc, inc) × 6", CrochetPattern.transition(12, 18));
        assertEquals("(2 sc, dec) × 6", CrochetPattern.transition(24, 18));
        assertEquals("18 sc", CrochetPattern.transition(18, 18));
        assertEquals("(3 sc, inc) × 2, (2 sc, inc) × 4", CrochetPattern.transition(20, 26));
        assertEquals("5 inc, inc3", CrochetPattern.transition(6, 13));
    }

    /** Works through the text and checks that it uses up the old row and produces the new one. */
    @Test
    void everyTransitionAddsUp() {
        Pattern token = Pattern.compile("\\(([^)]*)\\) × (\\d+)|([^,()]+)");
        for (int from = 3; from <= 40; from++) {
            for (int to = 3; to <= 40; to++) {
                int[] total = new int[2];
                String text = CrochetPattern.transition(from, to);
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

    @Test
    void stitchCountsAreRoundedRowLengths() {
        CrochetPattern pattern = CrochetPattern.fromLengths(new double[] {3.1, 5.8, 9.2, 6.1, 0.6}, 0.5, 0.5);
        assertEquals(4, pattern.rowCount());
        assertEquals(6, pattern.stitches(0));
        assertEquals(12, pattern.stitches(1));
        assertEquals(18, pattern.stitches(2));
        String text = pattern.toText("test");
        assertTrue(text.contains("Row 1: 6 sc in a magic ring [6]\nRow 2: 6 inc [12]\nRow 3: (sc, inc) × 6 [18]\n"), text);
        assertTrue(text.endsWith("gather the last 12 stitches and pull closed.\n"), text);
    }

    @Test
    void stitchesThatDoNotFitAreRejected() {
        assertThrows(PatternException.class, () -> CrochetPattern.fromLengths(new double[] {1, 1}, 1, 1));
        assertThrows(PatternException.class, () -> CrochetPattern.fromLengths(new double[] {6, 1, 6}, 1, 1));
    }
}
