package tw.edu.nccu.beatgoogle.rank;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;

/**
 * {@code score = Σ weight × (titleBonus × titleCount + bodyCount)} over all keywords, and
 * {@link #coverage}: how much of the query a page contains.
 */
@Component
public class PageScorer {

    private final double titleBonus;

    @Autowired
    public PageScorer(BeatGoogleProperties properties) {
        this(properties.score().titleBonus());
    }

    public PageScorer(double titleBonus) {
        this.titleBonus = titleBonus;
    }

    /** Scores one page from its keyword counts. */
    public double score(Map<String, KeywordCount> counts, List<Keyword> keywords) {
        double score = 0;
        for (Keyword keyword : keywords) {
            KeywordCount count = counts.getOrDefault(keyword.display(), KeywordCount.ZERO);
            score += keyword.weight() * (titleBonus * count.title() + count.body());
        }
        return score;
    }

    /**
     * The share of the keywords (by weight) that appear on the page at least once: 1 if all
     * appear, 0.5 if one of two appears, 0 if none (or no keywords). Counts are keyed by
     * {@code Keyword.display()}.
     */
    public static double coverage(Map<String, KeywordCount> counts, List<Keyword> keywords) {
        double total = 0;
        double found = 0;
        for (Keyword keyword : keywords) {
            total += keyword.weight();
            if (counts.getOrDefault(keyword.display(), KeywordCount.ZERO).total() > 0) {
                found += keyword.weight();
            }
        }
        return total == 0 ? 0 : found / total;
    }
}
