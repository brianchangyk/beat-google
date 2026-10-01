package tw.edu.nccu.beatgoogle.rank;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;

/** {@code score = Σ weight × (titleBonus × titleCount + bodyCount)} over all keywords. */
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
            KeywordCount count = counts.getOrDefault(keyword.text(), KeywordCount.ZERO);
            score += keyword.weight() * (titleBonus * count.title() + count.body());
        }
        return score;
    }
}
