package tw.edu.nccu.beatgoogle.dsa;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Boyer-Moore string matching with the last-occurrence (bad character) rule.
 *
 * <p>The pattern is compared from right to left. On a mismatch at text character {@code c},
 * the pattern jumps forward so that the last occurrence of {@code c} in the pattern lines up
 * with it (or past it, if {@code c} does not occur in the pattern).
 *
 * <p>The last-occurrence table is a {@code HashMap} instead of the textbook's array indexed
 * by character, because Chinese text makes the alphabet too large for an array.
 */
public class BoyerMooreMatcher {

    private final String pattern;
    private final Map<Character, Integer> lastOccurrence = new HashMap<>();

    /** Prepares the last-occurrence table for {@code pattern} (must not be empty). */
    public BoyerMooreMatcher(String pattern) {
        Objects.requireNonNull(pattern, "pattern");
        if (pattern.isEmpty()) {
            throw new IllegalArgumentException("pattern is empty");
        }
        this.pattern = pattern;
        for (int k = 0; k < pattern.length(); k++) {
            lastOccurrence.put(pattern.charAt(k), k); // later positions overwrite earlier ones
        }
    }

    /** Returns the first index {@code >= from} where the pattern starts in {@code text}, or -1. */
    public int indexOf(String text, int from) {
        int n = text.length();
        int m = pattern.length();
        int i = from + m - 1; // index into text
        int k = m - 1;        // index into pattern
        while (i < n) {
            if (text.charAt(i) == pattern.charAt(k)) {
                if (k == 0) {
                    return i; // whole pattern matched
                }
                i--;
                k--;
            } else {
                int last = lastOccurrence.getOrDefault(text.charAt(i), -1);
                i += m - Math.min(k, 1 + last); // jump
                k = m - 1;
            }
        }
        return -1;
    }

    /** Start indices of all non-overlapping occurrences, from left to right. */
    public List<Integer> findAll(String text) {
        List<Integer> found = new ArrayList<>();
        int i = indexOf(text, 0);
        while (i >= 0) {
            found.add(i);
            i = indexOf(text, i + pattern.length());
        }
        return found;
    }

    public String pattern() {
        return pattern;
    }
}
