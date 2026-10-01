package tw.edu.nccu.beatgoogle.text;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.model.Keyword;

/**
 * Turns what the user typed into normalized keywords.
 *
 * <ul>
 *   <li>Keywords are separated by spaces (also the full-width space) and by {@code ,} {@code ，} {@code 、}.</li>
 *   <li>Text in {@code "..."}, {@code “...”} or {@code 「...」} stays one phrase.</li>
 *   <li>{@code word:2} gives a keyword weight 2 (default 1); {@code ：} works too.</li>
 *   <li>Duplicates are removed; the first one wins.</li>
 * </ul>
 * Each keyword keeps the words as typed ({@code display}) and a normalized form for matching
 * ({@code text}). Example: {@code 机器学习，代理} → shown as {@code 机器学习}, {@code 代理};
 * matched as {@code 機器學習}, {@code 代理}.
 */
@Component
public class QueryParser {

    private static final String WEIGHT = "(?::(\\d+(?:\\.\\d+)?))?";
    private static final Pattern TOKEN = Pattern.compile(
            "\"([^\"]+)\"" + WEIGHT + "|“([^”]+)”" + WEIGHT + "|「([^」]+)」" + WEIGHT + "|([^\\s,、]+)");
    private static final Pattern PLAIN_WEIGHT = Pattern.compile("(.+):(\\d+(?:\\.\\d+)?)");
    private static final String EDGE_PUNCTUATION = ".;!?()[]{}<>'\"。；！？【】《》〈〉";

    private final TextNormalizer normalizer;

    public QueryParser(TextNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    /**
     * Parses a query. Returns an empty list if there are no keywords.
     *
     * @throws IllegalArgumentException if a weight is zero
     */
    public List<Keyword> parse(String query) {
        if (query == null) {
            return List.of();
        }
        // Only NFKC here (full-width → half-width): the full normalization would remove
        // the spaces between Chinese words that separate the keywords.
        String text = Normalizer.normalize(query, Normalizer.Form.NFKC);
        Map<String, Keyword> keywords = new LinkedHashMap<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            String term;
            String weight = null;
            if (m.group(7) != null) {
                term = strip(m.group(7));
                Matcher w = PLAIN_WEIGHT.matcher(term);
                if (w.matches()) {
                    term = strip(w.group(1));
                    weight = w.group(2);
                }
            } else {
                int phrase = m.group(1) != null ? 1 : m.group(3) != null ? 3 : 5;
                term = m.group(phrase);
                weight = m.group(phrase + 1);
            }
            String normalized = normalizer.normalize(term);
            if (!normalized.isEmpty()) {
                double w = weight == null ? 1.0 : Double.parseDouble(weight);
                String typed = term.strip().replaceAll("\\s+", " ");
                keywords.putIfAbsent(normalized, new Keyword(normalized, w, typed));
            }
        }
        return new ArrayList<>(keywords.values());
    }

    private static String strip(String term) {
        int start = 0;
        int end = term.length();
        while (start < end && EDGE_PUNCTUATION.indexOf(term.charAt(start)) >= 0) {
            start++;
        }
        while (end > start && EDGE_PUNCTUATION.indexOf(term.charAt(end - 1)) >= 0) {
            end--;
        }
        return term.substring(start, end);
    }
}
