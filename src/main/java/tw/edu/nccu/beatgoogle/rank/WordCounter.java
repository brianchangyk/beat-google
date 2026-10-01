package tw.edu.nccu.beatgoogle.rank;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.dsa.BoyerMooreMatcher;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * Counts how often each keyword appears in a page's title and body, using Boyer-Moore on
 * normalized text. A Chinese keyword counts everywhere it appears (Chinese has no spaces).
 * An English keyword counts only as a whole word: the characters around it must not be
 * English letters or digits, so {@code ai} is not counted in {@code said} but is counted
 * in {@code AI代理}. Counts are keyed by the keyword as the user typed it ({@code display}).
 */
@Component
public class WordCounter {

    private final TextNormalizer normalizer;

    public WordCounter(TextNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    /** Counts every keyword (keyed by {@code display}); each keyword gets an entry, also when the page failed. */
    public Map<String, KeywordCount> count(WebPage page, List<Keyword> keywords) {
        String title = normalizer.normalize(page.title());
        String body = normalizer.normalize(page.body());
        Map<String, KeywordCount> counts = new LinkedHashMap<>();
        for (Keyword keyword : keywords) {
            String pattern = normalizer.normalize(keyword.text());
            if (pattern.isEmpty()) {
                counts.put(keyword.display(), KeywordCount.ZERO);
                continue;
            }
            BoyerMooreMatcher matcher = new BoyerMooreMatcher(pattern);
            counts.put(keyword.display(), new KeywordCount(countIn(title, matcher), countIn(body, matcher)));
        }
        return counts;
    }

    /** How often {@code keyword} appears in any text (both are normalized first). */
    public int occurrences(String text, String keyword) {
        String pattern = normalizer.normalize(keyword);
        return pattern.isEmpty() ? 0 : countIn(normalizer.normalize(text), new BoyerMooreMatcher(pattern));
    }

    /** Non-overlapping matches in {@code text} that pass the English word-boundary check. */
    static int countIn(String text, BoyerMooreMatcher matcher) {
        String pattern = matcher.pattern();
        boolean checkStart = isWordChar(pattern.charAt(0));
        boolean checkEnd = isWordChar(pattern.charAt(pattern.length() - 1));
        int count = 0;
        int i = matcher.indexOf(text, 0);
        while (i >= 0) {
            int end = i + pattern.length();
            boolean startOk = !checkStart || i == 0 || !isWordChar(text.charAt(i - 1));
            boolean endOk = !checkEnd || end == text.length() || !isWordChar(text.charAt(end));
            if (startOk && endOk) {
                count++;
                i = matcher.indexOf(text, end);
            } else {
                i = matcher.indexOf(text, i + 1); // not a whole word; keep looking
            }
        }
        return count;
    }

    /** English letters (incl. accented), digits and underscore. Chinese characters are not. */
    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'
                || (c >= 'À' && c <= 'ɏ');
    }
}
