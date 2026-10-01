package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.rank.LinkPriority;
import tw.edu.nccu.beatgoogle.rank.PageScorer;
import tw.edu.nccu.beatgoogle.rank.TreeScorer;
import tw.edu.nccu.beatgoogle.rank.WordCounter;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class GoogleRerankerTest {

    /** Always answers with the same hits. */
    record FixedProvider(List<SearchHit> hits) implements SearchProvider {
        @Override
        public String name() {
            return "fixed";
        }

        @Override
        public List<SearchHit> search(String query, SearchLocale locale) {
            return hits;
        }
    }

    @TempDir
    Path dir;

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);
    private final WordCounter counter = new WordCounter(normalizer);

    private GoogleReranker reranker(List<SearchHit> hits, FakePageFetcher fetcher) {
        return reranker(hits, fetcher, 0); // 0 = no per-site limit
    }

    private GoogleReranker reranker(List<SearchHit> hits, FakePageFetcher fetcher, int maxPerSite) {
        Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
        SearchService search = new SearchService(new FixedProvider(hits),
                new QueryBudget(dir.resolve("budget.json"), 100, 0, clock), dir.resolve("search"), clock);
        TreeScorer scorer = new TreeScorer(counter, new PageScorer(3), SiteScoreMode.BEST, 0.1);
        return new GoogleReranker(search, fetcher, new LinkPriority(counter), scorer, 5, maxPerSite);
    }

    private List<RerankedResult> rerank(List<SearchHit> hits, FakePageFetcher fetcher, String query) {
        return reranker(hits, fetcher).rerank(parser.parse(query), query, Purpose.DEVELOPMENT, false).results();
    }

    private static RerankedResult byUrl(List<RerankedResult> results, String url) {
        return results.stream().filter(r -> r.url().equals(url)).findFirst().orElseThrow();
    }

    /**
     * Keywords "ai agent". Page score = own score x keyword coverage.
     * <ul>
     *   <li>Google #1 g1: body "ai" -> own 1, coverage 1/2 -> 0.5</li>
     *   <li>Google #2 g2: title "AI agent" (3+3), body "ai agent ai agent" (2+2) -> 10, coverage 1 -> 10;
     *       links to /p1 ... /p7 (only the best 5 are fetched)</li>
     *   <li>g2/p1, a profile page: title "AI agent profile" (3+3), body ai x3 + agent x3 -> 12, coverage 1 -> 12</li>
     *   <li>g2/p2 ... p5: body "ai" -> 0.5 each</li>
     *   <li>Google #3 Wikipedia: blocked (404 here) -> Google's title (3+3) + snippet (1+1) = 8</li>
     *   <li>Google #4: g2 again with a fragment -> the same page, listed once</li>
     * </ul>
     */
    private static final List<SearchHit> HITS = List.of(
            new SearchHit(1, "https://g1.test/", "G1", "weak"),
            new SearchHit(2, "https://g2.test/", "G2", "strong"),
            new SearchHit(3, "https://en.wikipedia.org/wiki/Intelligent_agent", "AI agent - Wikipedia",
                    "an ai agent is software"),
            new SearchHit(4, "https://g2.test/#top", "G2 again", "duplicate"));

    private static FakePageFetcher pages() {
        StringBuilder g2 = new StringBuilder("<title>AI agent</title><p>ai agent ai agent</p>");
        g2.append("<a href=\"/p1\">profile</a>");
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://g1.test/", "<p>ai</p>")
                .html("https://g2.test/p1", "<title>AI agent profile</title><p>ai agent ai agent ai agent</p>");
        for (int i = 2; i <= 7; i++) {
            g2.append("<a href=\"/p").append(i).append("\">page").append(i).append("</a>");
            fetcher.html("https://g2.test/p" + i, "<title>page " + i + "</title><p>ai</p>");
        }
        return fetcher.html("https://g2.test/", g2.toString());
    }

    @Test
    void oneListOfAllPagesSortedByScore() {
        List<RerankedResult> results = rerank(HITS, pages(), "ai agent");
        assertThat(results).extracting(RerankedResult::url).startsWith(
                "https://g2.test/p1",                               // 12: a sub-page beats Google's results
                "https://g2.test/",                                 // 10: Google #2
                "https://en.wikipedia.org/wiki/Intelligent_agent",  // 8: Google #3 from its snippet
                "https://g1.test/");                                // 0.5: Google #1 (before sub-pages with 0.5)
        assertThat(results).extracting(RerankedResult::rank).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(results).extracting(RerankedResult::score).containsExactly(12.0, 10.0, 8.0, 0.5, 0.5, 0.5, 0.5, 0.5);
    }

    @Test
    void googleResultsShowTheirGoogleRankAndChange() {
        List<RerankedResult> results = rerank(HITS, pages(), "ai agent");
        RerankedResult g1 = byUrl(results, "https://g1.test/");
        assertThat(g1.googleRank()).isEqualTo(1);
        assertThat(g1.rankChange()).isEqualTo(-3);   // Google #1 -> our #4
        assertThat(byUrl(results, "https://g2.test/").rankChange()).isZero();
        RerankedResult profile = byUrl(results, "https://g2.test/p1");
        assertThat(profile.googleRank()).isNull();   // not a Google result: found through one
        assertThat(profile.rankChange()).isNull();
        assertThat(profile.foundVia()).containsExactly(2);
        assertThat(profile.fromGoogle()).isFalse();
    }

    @Test
    void scoreIsOwnScoreTimesKeywordCoverage() {
        RerankedResult g1 = byUrl(rerank(HITS, pages(), "ai agent"), "https://g1.test/");
        assertThat(g1.ownScore()).isEqualTo(1.0);
        assertThat(g1.coverage()).isEqualTo(0.5);
        assertThat(g1.score()).isEqualTo(0.5);
        assertThat(g1.counts()).containsOnlyKeys("ai", "agent");
    }

    @Test
    void onlyTheFiveBestLinksOfAResultAreFetchedAndDuplicatesAreListedOnce() {
        List<RerankedResult> results = rerank(HITS, pages(), "ai agent");
        assertThat(results).filteredOn(r -> r.url().startsWith("https://g2.test/p")).hasSize(5);
        assertThat(results).filteredOn(r -> r.url().equals("https://g2.test/")).hasSize(1);
        assertThat(byUrl(results, "https://g2.test/").foundVia()).containsExactly(2, 4); // Google listed it twice
    }

    @Test
    void blockedGoogleResultIsScoredFromItsSnippet() {
        RerankedResult wiki = byUrl(rerank(HITS, pages(), "ai agent"), "https://en.wikipedia.org/wiki/Intelligent_agent");
        assertThat(wiki.usedSnippet()).isTrue();
        assertThat(wiki.fetchError()).isEqualTo("HTTP 404");
        assertThat(wiki.score()).isEqualTo(8.0);
        assertThat(wiki.title()).isEqualTo("AI agent - Wikipedia");
        assertThat(wiki.snippet()).isEqualTo("an ai agent is software");
    }

    @Test
    void emptyPageIsScoredFromGooglesTitleAndSnippetToo() {
        // Regression from the real search: creatio.com answered 200 with no text at all.
        List<SearchHit> hits = List.of(new SearchHit(1, "https://js.test/", "AI agent guide", "what an ai agent does"));
        FakePageFetcher fetcher = new FakePageFetcher().html("https://js.test/", "<html><body><script>app()</script></body></html>");
        RerankedResult result = rerank(hits, fetcher, "ai agent").get(0);
        assertThat(result.usedSnippet()).isTrue();
        assertThat(result.fetchError()).isEqualTo("empty page (JavaScript-only or blocked)");
        assertThat(result.score()).isEqualTo(8.0); // title ai + agent: 3 + 3; snippet: 1 + 1; coverage 1
    }

    @Test
    void pageSharedByTwoResultsIsListedOnceWithBothSources() {
        // Problem B from the real search: results on one site all linked the department homepage.
        List<SearchHit> hits = List.of(new SearchHit(1, "https://s.test/a", "A", "a"),
                new SearchHit(2, "https://s.test/b", "B", "b"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://s.test/a", "<title>a</title><p>ai agent</p><a href=\"/\">home</a>")
                .html("https://s.test/b", "<title>b</title><p>ai agent</p><a href=\"/\">home</a>")
                .html("https://s.test/", "<title>home</title><p>ai ai ai</p>");
        List<RerankedResult> results = rerank(hits, fetcher, "ai agent");
        RerankedResult home = byUrl(results, "https://s.test/");
        assertThat(home.foundVia()).containsExactly(1, 2);
        assertThat(home.score()).isEqualTo(1.5);  // own 3, but only "ai": coverage 1/2
        assertThat(results).extracting(RerankedResult::url)
                .containsExactly("https://s.test/a", "https://s.test/b", "https://s.test/"); // ties: Google order
    }

    @Test
    void googleResultLinkedFromAnotherResultKeepsItsGoogleRank() {
        List<SearchHit> hits = List.of(new SearchHit(1, "https://s.test/a", "A", "a"),
                new SearchHit(2, "https://s.test/b", "B", "b"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://s.test/a", "<title>a</title><p>ai</p><a href=\"/b\">b</a>")
                .html("https://s.test/b", "<title>b</title><p>ai ai</p>");
        RerankedResult b = byUrl(rerank(hits, fetcher, "ai"), "https://s.test/b");
        assertThat(b.googleRank()).isEqualTo(2);
        assertThat(b.foundVia()).containsExactly(1, 2);
    }

    @Test
    void brokenOrZeroScoreSubPagesAreLeftOutButGoogleResultsStay() {
        List<SearchHit> hits = List.of(new SearchHit(1, "https://s.test/", "S", "nothing"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://s.test/", "<title>nothing here</title><a href=\"/missing\">x</a> <a href=\"/other\">y</a>")
                .html("https://s.test/other", "<title>other</title><p>still nothing</p>");
        List<RerankedResult> results = rerank(hits, fetcher, "ai");
        assertThat(results).extracting(RerankedResult::url).containsExactly("https://s.test/");
        assertThat(results.get(0).score()).isZero();
    }

    /** Site a: its Google result (10) and three sub-pages (9, 8, 7). Site b: one Google result (5). Keyword "ai". */
    private static FakePageFetcher busySite() {
        return new FakePageFetcher()
                .html("https://a.test/", "<p>" + "ai ".repeat(10) + "</p><a href=\"/1\">1</a><a href=\"/2\">2</a><a href=\"/3\">3</a>")
                .html("https://a.test/1", "<title>one</title><p>" + "ai ".repeat(9) + "</p>")
                .html("https://a.test/2", "<title>two</title><p>" + "ai ".repeat(8) + "</p>")
                .html("https://a.test/3", "<title>three</title><p>" + "ai ".repeat(7) + "</p>")
                .html("https://b.test/", "<p>" + "ai ".repeat(5) + "</p>");
    }

    private static final List<SearchHit> BUSY_HITS = List.of(new SearchHit(1, "https://a.test/", "A", "a"),
            new SearchHit(2, "https://b.test/", "B", "b"));

    @Test
    void atMostTwoPagesPerSiteBeforeOtherSites() {
        // Regression from the real search: for "ai agent", 6 of the top 10 pages were from solulab.com.
        List<RerankedResult> results = reranker(BUSY_HITS, busySite(), 2)
                .rerank(parser.parse("ai"), "ai", Purpose.DEVELOPMENT, false).results();
        assertThat(results).extracting(RerankedResult::url).containsExactly(
                "https://a.test/", "https://a.test/1",   // site a's best two
                "https://b.test/",                        // then the other site
                "https://a.test/2", "https://a.test/3");  // a's extra pages moved down, not removed
        assertThat(results).extracting(RerankedResult::rank).containsExactly(1, 2, 3, 4, 5);
        assertThat(results).extracting(RerankedResult::score).containsExactly(10.0, 9.0, 5.0, 8.0, 7.0);
        assertThat(results.get(2).rankChange()).isEqualTo(-1); // Google #2 -> our #3
    }

    @Test
    void zeroMeansNoPerSiteLimit() {
        List<RerankedResult> results = reranker(BUSY_HITS, busySite(), 0)
                .rerank(parser.parse("ai"), "ai", Purpose.DEVELOPMENT, false).results();
        assertThat(results).extracting(RerankedResult::score).containsExactly(10.0, 9.0, 8.0, 7.0, 5.0);
    }

    @Test
    void wwwCountsAsTheSameSiteForTheLimit() {
        List<SearchHit> hits = List.of(new SearchHit(1, "https://www.c.test/", "C", "c"),
                new SearchHit(2, "https://d.test/", "D", "d"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://www.c.test/", "<p>ai ai ai ai</p><a href=\"https://c.test/1\">1</a><a href=\"https://c.test/2\">2</a>")
                .html("https://c.test/1", "<title>one</title><p>ai ai ai</p>")
                .html("https://c.test/2", "<title>two</title><p>ai ai</p>")
                .html("https://d.test/", "<p>ai</p>");
        List<RerankedResult> results = reranker(hits, fetcher, 2)
                .rerank(parser.parse("ai"), "ai", Purpose.DEVELOPMENT, false).results();
        assertThat(results).extracting(RerankedResult::url)
                .containsExactly("https://www.c.test/", "https://c.test/1", "https://d.test/", "https://c.test/2");
    }

    @Test
    void secondSearchComesFromTheCache() {
        GoogleReranker reranker = reranker(HITS, pages());
        assertThat(reranker.rerank(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT, false).search().fromCache()).isFalse();
        assertThat(reranker.rerank(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT, false).search().fromCache()).isTrue();
    }

    @Test
    void noHits() {
        assertThat(rerank(new ArrayList<>(), new FakePageFetcher(), "zzz")).isEmpty();
    }
}
