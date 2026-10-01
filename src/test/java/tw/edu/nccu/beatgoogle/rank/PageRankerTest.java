package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.RankedPage;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class PageRankerTest {

    private static final String BASE = "https://site.test/";

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);

    private PageRanker ranker(FakePageFetcher fetcher) {
        return new PageRanker(fetcher, new WordCounter(normalizer), new PageScorer(3));
    }

    @Test
    void ranksPagesAndPutsFailuresLast() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .fixture(BASE + "normal", "en_normal.html")
                .fixture(BASE + "nav", "heavy_nav.html")
                .fixture(BASE + "empty", "empty.html")
                .fixture(BASE + "mixed", "mixed_zh_en.html")
                .page(WebPage.failed(BASE + "doc.pdf", "non-HTML content: application/pdf"));
        List<String> urls = List.of(BASE + "dead", BASE + "nav", BASE + "doc.pdf", BASE + "empty",
                BASE + "normal", BASE + "mixed");

        List<RankedPage> results = ranker(fetcher).rank(parser.parse("ai agent"), urls, false);

        assertThat(results).extracting(RankedPage::rank).containsExactly(1, 2, 3, 4, 5, 6);
        assertThat(results).extracting(RankedPage::url).containsExactly(
                BASE + "mixed", BASE + "normal",      // by score
                BASE + "empty", BASE + "nav",         // score 0, ties by URL
                BASE + "dead", BASE + "doc.pdf");     // failures last, by URL
        // mixed: ai (2,4) -> 3*2+4 = 10; agent (1,2) -> 3+2 = 5; total 15
        assertThat(results.get(0).score()).isEqualTo(15.0);
        // en_normal: ai (1,4) -> 3+4 = 7; agent (0,5) -> 5; total 12
        assertThat(results.get(1).score()).isEqualTo(12.0);
        assertThat(results.get(1).title()).isEqualTo("AI Agents: A Practical Guide");
        assertThat(results.get(4).error()).isEqualTo("HTTP 404");
        assertThat(results.get(4).score()).isZero();
        assertThat(results.get(4).counts()).containsOnlyKeys("ai", "agent");
        assertThat(results).allMatch(r -> r.originalRank() == null);
    }

    @Test
    void simplifiedQueryRanksTraditionalAndSimplifiedPagesFirst() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .fixture(BASE + "hant", "zh_hant_utf8.html")
                .fixture(BASE + "hans", "zh_hans_utf8.html")
                .fixture(BASE + "big5", "zh_big5.html")
                .fixture(BASE + "en", "en_normal.html");
        List<RankedPage> results = ranker(fetcher).rank(parser.parse("机器学习"),
                List.of(BASE + "en", BASE + "big5", BASE + "hans", BASE + "hant"), false);
        // hant: (1,4) -> 7; hans: (1,3) -> 6
        assertThat(results).extracting(RankedPage::url).startsWith(BASE + "hant", BASE + "hans");
        assertThat(results.get(0).score()).isEqualTo(7.0);
        assertThat(results.get(1).score()).isEqualTo(6.0);
        assertThat(results.get(2).score()).isZero();
    }

    @Test
    void duplicateUrlsAreRankedOnceUnderTheFirstSpelling() {
        FakePageFetcher fetcher = new FakePageFetcher().fixture(BASE + "normal", "en_normal.html");
        List<RankedPage> results = ranker(fetcher).rank(parser.parse("ai"),
                List.of(BASE + "normal", BASE + "normal#top", "HTTPS://SITE.test/normal"), false);
        assertThat(results).extracting(RankedPage::url).containsExactly(BASE + "normal");
        assertThat(fetcher.requested()).containsExactly(BASE + "normal");
    }

    @Test
    void invalidUrlsBecomeErrorRows() {
        List<RankedPage> results = ranker(new FakePageFetcher()).rank(parser.parse("ai"),
                List.of("mailto:a@b.tw", "not a url"), false);
        assertThat(results).extracting(RankedPage::error).containsOnly("unsupported URL");
    }

    @Test
    void acceptLanguageFollowsTheQueryAndRefreshIsPassedOn() {
        FakePageFetcher fetcher = new FakePageFetcher().fixture(BASE + "a", "en_normal.html");
        ranker(fetcher).rank(parser.parse("ai agent"), List.of(BASE + "a"), true);
        ranker(fetcher).rank(parser.parse("AI 代理"), List.of(BASE + "a"), false);
        assertThat(fetcher.options().get(0).acceptLanguage()).startsWith("en,");
        assertThat(fetcher.options().get(0).refresh()).isTrue();
        assertThat(fetcher.options().get(1).acceptLanguage()).startsWith("zh-TW,");
    }

    @Test
    void noUrls() {
        assertThat(ranker(new FakePageFetcher()).rank(parser.parse("ai"), List.of(), false)).isEmpty();
    }
}
