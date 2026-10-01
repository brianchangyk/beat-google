package tw.edu.nccu.beatgoogle.rank;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.model.WebTree;

/**
 * Scores a site tree: counts and scores every page (Stage 1), then combines the page scores
 * with a post-order traversal into one site score ({@link SiteScoreMode}).
 * Used by the site ranking (Stage 2) and the Google re-ranking (Stage 3).
 */
@Component
public class TreeScorer {

    private final WordCounter counter;
    private final PageScorer scorer;
    private final SiteScoreMode defaultMode;
    private final double otherPagesWeight;

    @Autowired
    public TreeScorer(WordCounter counter, PageScorer scorer, BeatGoogleProperties properties) {
        this(counter, scorer, properties.score().siteMode(), properties.score().otherPagesWeight());
    }

    public TreeScorer(WordCounter counter, PageScorer scorer, SiteScoreMode defaultMode, double otherPagesWeight) {
        this.counter = counter;
        this.scorer = scorer;
        this.defaultMode = defaultMode;
        this.otherPagesWeight = otherPagesWeight;
    }

    /** The site score mode used when none is given. */
    public SiteScoreMode defaultMode() {
        return defaultMode;
    }

    /** Scores every page of {@code tree} and returns the site score in {@code mode}. */
    public double score(WebTree tree, List<Keyword> keywords, SiteScoreMode mode) {
        scorePages(tree, keywords);
        tree.computeScores();
        return tree.siteScore(mode, otherPagesWeight);
    }

    /** Counts the keywords and sets the own score of every page (no combining). */
    public void scorePages(WebTree tree, List<Keyword> keywords) {
        for (WebNode node : tree.preOrder()) {
            PageScore score = scorePage(node.getPage(), keywords);
            node.setCounts(score.counts());
            node.setOwnScore(score.ownScore());
        }
    }

    /** One page's keyword counts and Stage 1 score (0 for a failed page). */
    public PageScore scorePage(WebPage page, List<Keyword> keywords) {
        Map<String, KeywordCount> counts = counter.count(page, keywords);
        return new PageScore(counts, page.isOk() ? scorer.score(counts, keywords) : 0.0);
    }

    /** Keyword counts (keyed by the keyword as typed) and the score computed from them. */
    public record PageScore(Map<String, KeywordCount> counts, double ownScore) {
    }
}
