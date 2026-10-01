package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;

class PageScorerTest {

    private final Map<String, KeywordCount> counts = Map.of(
            "ai", new KeywordCount(1, 4), "代理", new KeywordCount(0, 2));

    @Test
    void handComputedScore() {
        // ai: 1 * (3*1 + 4) = 7;  代理: 0.5 * (3*0 + 2) = 1
        double score = new PageScorer(3).score(counts, List.of(new Keyword("ai"), new Keyword("代理", 0.5)));
        assertThat(score).isEqualTo(8.0);
    }

    @Test
    void titleBonusIsConfigurable() {
        assertThat(new PageScorer(5).score(counts, List.of(new Keyword("ai")))).isEqualTo(9.0);
    }

    @Test
    void missingKeywordCountsAsZero() {
        assertThat(new PageScorer(3).score(Map.of(), List.of(new Keyword("ai")))).isZero();
    }

    @Test
    void coverageIsTheShareOfKeywordsOnThePage() {
        List<Keyword> keywords = List.of(new Keyword("ai"), new Keyword("代理"));
        assertThat(PageScorer.coverage(Map.of("ai", new KeywordCount(1, 0), "代理", new KeywordCount(0, 3)), keywords))
                .isEqualTo(1.0);
        assertThat(PageScorer.coverage(Map.of("ai", new KeywordCount(0, 5), "代理", KeywordCount.ZERO), keywords))
                .isEqualTo(0.5);
        assertThat(PageScorer.coverage(Map.of(), keywords)).isZero();
        assertThat(PageScorer.coverage(Map.of(), List.of())).isZero();
    }

    @Test
    void coverageUsesKeywordWeights() {
        List<Keyword> keywords = List.of(new Keyword("ai", 2), new Keyword("agent"));
        assertThat(PageScorer.coverage(Map.of("ai", new KeywordCount(0, 1)), keywords)).isEqualTo(2.0 / 3);
    }
}
