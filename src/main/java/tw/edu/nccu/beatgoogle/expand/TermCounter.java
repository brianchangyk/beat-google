package tw.edu.nccu.beatgoogle.expand;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits text into candidate terms without a dictionary: every Chinese string of 2–6
 * characters (inside a run of Chinese characters; punctuation, spaces and Latin letters end a
 * run) and every English word of 3+ letters (lowercased). Counts how often each appears.
 */
public final class TermCounter {

    static final int MIN_CHINESE = 2;
    static final int MAX_CHINESE = 6;
    private static final Pattern CHINESE_RUN = Pattern.compile("[\\u3400-\\u4dbf\\u4e00-\\u9fff\\uf900-\\ufaff]+");
    private static final Pattern ENGLISH_WORD = Pattern.compile("[A-Za-z]{3,}");

    private TermCounter() {
    }

    /** Term → number of times it appears in {@code text}. */
    public static Map<String, Integer> count(String text) {
        Map<String, Integer> counts = new HashMap<>();
        if (text == null) {
            return counts;
        }
        Matcher run = CHINESE_RUN.matcher(text);
        while (run.find()) {
            String chars = run.group();
            for (int n = MIN_CHINESE; n <= MAX_CHINESE; n++) {
                for (int i = 0; i + n <= chars.length(); i++) {
                    counts.merge(chars.substring(i, i + n), 1, Integer::sum);
                }
            }
        }
        Matcher word = ENGLISH_WORD.matcher(text);
        while (word.find()) {
            counts.merge(word.group().toLowerCase(Locale.ROOT), 1, Integer::sum);
        }
        return counts;
    }

    /** {@code true} if the term is Chinese (not an English word). */
    static boolean isChinese(String term) {
        return CHINESE_RUN.matcher(term).matches();
    }
}
