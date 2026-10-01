package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.RankedSite;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class SiteRankerTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);

    private SiteRanker ranker(FakePageFetcher fetcher) {
        WordCounter counter = new WordCounter(normalizer);
        SiteCrawler crawler = new SiteCrawler(fetcher, new LinkPriority(counter), 2, 20);
        return new SiteRanker(crawler, new TreeScorer(counter, new PageScorer(3), SiteScoreMode.BEST, 0.1));
    }

    /**
     * Site A: home (title "AI", body "ai ai" -> 3*1 + 2 = 5) with one sub-page (body "ai" -> 1): total 6.
     * Site B: one page, body "ai" x 7 -> 7.
     */
    private FakePageFetcher twoSites() {
        return new FakePageFetcher()
                .html("https://a.test/", "<title>AI</title><p>ai ai</p><a href=\"/sub\">sub</a>")
                .html("https://a.test/sub", "<p>ai</p>")
                .html("https://b.test/", "<p>ai ai ai ai ai ai ai</p>");
    }

    @Test
    void sumModeAddsUpTheWholeTree() {
        List<RankedSite> sites = ranker(twoSites()).rank(parser.parse("ai"),
                List.of("https://a.test/", "https://b.test/"), false, SiteScoreMode.SUM);
        assertThat(sites).extracting(RankedSite::rootUrl).containsExactly("https://b.test/", "https://a.test/");
        assertThat(sites).extracting(RankedSite::score).containsExactly(7.0, 6.0);
        assertThat(sites).extracting(RankedSite::pages).containsExactly(1, 2);
        assertThat(sites).extracting(RankedSite::rank).containsExactly(1, 2);

        WebNode home = sites.get(1).tree().getRoot();
        assertThat(home.getCounts().get("ai")).isEqualTo(new KeywordCount(1, 2));
        assertThat(home.getOwnScore()).isEqualTo(5.0);
        assertThat(home.getNodeScore()).isEqualTo(6.0);
        assertThat(home.getChildren().get(0).getOwnScore()).isEqualTo(1.0);
    }

    /** Site A: one excellent page (score 50). Site B: 10 so-so pages (score 8 each, 80 in total). */
    private FakePageFetcher excellentVersusMany() {
        FakePageFetcher fetcher = new FakePageFetcher().html("https://a.test/", "<p>" + "ai ".repeat(50) + "</p>");
        StringBuilder home = new StringBuilder("<p>" + "ai ".repeat(8) + "</p>");
        for (int i = 1; i <= 9; i++) {
            home.append("<a href=\"/p").append(i).append("\">page</a>");
            fetcher.html("https://b.test/p" + i, "<title>page " + i + "</title><p>" + "ai ".repeat(8) + "</p>");
        }
        return fetcher.html("https://b.test/", home.toString());
    }

    @Test
    void sumModeLetsManyPagesWin() {
        List<RankedSite> sites = ranker(excellentVersusMany()).rank(parser.parse("ai"),
                List.of("https://a.test/", "https://b.test/"), false, SiteScoreMode.SUM);
        assertThat(sites).extracting(RankedSite::rootUrl).containsExactly("https://b.test/", "https://a.test/");
        assertThat(sites).extracting(RankedSite::score).containsExactly(80.0, 50.0);
    }

    @Test
    void bestModeLetsTheExcellentPageWin() {
        List<RankedSite> sites = ranker(excellentVersusMany()).rank(parser.parse("ai"),
                List.of("https://a.test/", "https://b.test/"), false, SiteScoreMode.BEST);
        assertThat(sites).extracting(RankedSite::rootUrl).containsExactly("https://a.test/", "https://b.test/");
        // A: 50 + 0.1 x 0 = 50;  B: 8 + 0.1 x (80 - 8) = 15.2
        assertThat(sites.get(0).score()).isEqualTo(50.0);
        assertThat(sites.get(1).score()).isCloseTo(15.2, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void defaultModeComesFromTheSettings() {
        List<RankedSite> sites = ranker(excellentVersusMany()).rank(parser.parse("ai"),
                List.of("https://a.test/", "https://b.test/"), false);
        assertThat(sites.get(0).rootUrl()).isEqualTo("https://a.test/"); // BEST
    }

    @Test
    void tiesByUrlAndDeadSitesLast() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://z.test/", "<p>nothing here</p>")
                .html("https://y.test/", "<p>nothing either</p>");
        List<RankedSite> sites = ranker(fetcher).rank(parser.parse("ai"),
                List.of("https://dead.test/", "https://z.test/", "https://y.test/"), false);
        assertThat(sites).extracting(RankedSite::rootUrl)
                .containsExactly("https://y.test/", "https://z.test/", "https://dead.test/");
    }

    @Test
    void chineseKeywordsAcrossSites() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://hans.test/", "<title>机器学习</title><p>机器学习</p>")
                .html("https://hant.test/", "<p>機器學習</p>");
        List<RankedSite> sites = ranker(fetcher).rank(parser.parse("機器學習"),
                List.of("https://hant.test/", "https://hans.test/"), false);
        assertThat(sites).extracting(RankedSite::score).containsExactly(4.0, 1.0); // 3*1+1, 1 (single pages)
        assertThat(sites.get(0).rootUrl()).isEqualTo("https://hans.test/");
    }

    @Test
    void duplicateSitesAreRankedOnce() {
        List<RankedSite> sites = ranker(twoSites()).rank(parser.parse("ai"),
                List.of("https://a.test/", "https://A.test/#x"), false);
        assertThat(sites).hasSize(1);
    }
}
