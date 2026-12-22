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
import tw.edu.nccu.beatgoogle.expand.BackgroundCorpus;
import tw.edu.nccu.beatgoogle.expand.KeywordExpander;
import tw.edu.nccu.beatgoogle.expand.RelatedTerm;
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

    /** Answers with the same hits; a query containing an extra term gets {@code extraHits}. Counts calls. */
    static final class FixedProvider implements SearchProvider {
        final List<SearchHit> hits;
        final List<SearchHit> extraHits;
        final List<String> queries = new ArrayList<>();

        FixedProvider(List<SearchHit> hits) {
            this(hits, List.of());
        }

        FixedProvider(List<SearchHit> hits, List<SearchHit> extraHits) {
            this.hits = hits;
            this.extraHits = extraHits;
        }

        @Override
        public String name() {
            return "fixed";
        }

        @Override
        public ProviderResult search(String query, SearchLocale locale) {
            queries.add(query);
            return ProviderResult.of(queries.size() == 1 ? hits : extraHits);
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
        return reranker(new FixedProvider(hits), fetcher, maxPerSite);
    }

    private GoogleReranker reranker(FixedProvider provider, FakePageFetcher fetcher, int maxPerSite) {
        return reranker(provider, fetcher, maxPerSite, java.time.Duration.ofSeconds(30));
    }

    private GoogleReranker reranker(FixedProvider provider, FakePageFetcher fetcher, int maxPerSite,
            java.time.Duration timeLimit) {
        Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
        SearchService search = new SearchService(provider,
                new QueryBudget(dir.resolve("budget.json"), 100, 0, clock), dir.resolve("search"), clock);
        TreeScorer scorer = new TreeScorer(counter, new PageScorer(3), SiteScoreMode.BEST, 0.1);
        KeywordExpander expander = new KeywordExpander(BackgroundCorpus.build(List.of(
                "我們 使用 工具 可以 公司", "我們 使用 工具 可以 公司", "我們 使用 工具 可以 公司", "我們 使用 工具 可以 公司")));
        return new GoogleReranker(search, fetcher, new LinkPriority(counter), scorer, expander, 5, maxPerSite, timeLimit);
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
    void aSitesGoogleResultAlwaysKeepsOneOfItsTwoPlaces() {
        // Regression from the real search "jev": two pages found through Vercel's Google result
        // (73, 39) took Vercel's two places and pushed the Google result itself (35) to the bottom.
        List<SearchHit> hits = List.of(new SearchHit(1, "https://b.test/", "B", "b"),
                new SearchHit(2, "https://a.test/g", "A", "a"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://b.test/", "<p>" + "ai ".repeat(5) + "</p>")
                .html("https://a.test/g", "<p>" + "ai ".repeat(20) + "</p><a href=\"/f1\">1</a><a href=\"/f2\">2</a>")
                .html("https://a.test/f1", "<title>one</title><p>" + "ai ".repeat(40) + "</p>")
                .html("https://a.test/f2", "<title>two</title><p>" + "ai ".repeat(30) + "</p>");
        List<RerankedResult> results = reranker(hits, fetcher, 2)
                .rerank(parser.parse("ai"), "ai", Purpose.DEVELOPMENT, false).results();
        assertThat(results).extracting(RerankedResult::url).containsExactly(
                "https://a.test/f1",   // 40: the site's best other page
                "https://a.test/g",    // 20: the site's Google result keeps its place
                "https://b.test/",     // 5: the other site
                "https://a.test/f2");  // 30: the site's third page moves down instead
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

    // ---- Stage 4: expansion ------------------------------------------------------------------

    /**
     * Five Google results about a TSMC investor conference: 毛利率 and 資本支出 appear in most of
     * them. Google #6 talks about 毛利率 and 資本支出 a lot but never mentions the typed keywords.
     */
    private static final List<SearchHit> TSMC_HITS = List.of(
            new SearchHit(1, "https://t1.test/", "t1", "s"), new SearchHit(2, "https://t2.test/", "t2", "s"),
            new SearchHit(3, "https://t3.test/", "t3", "s"), new SearchHit(4, "https://t4.test/", "t4", "s"),
            new SearchHit(5, "https://t5.test/", "t5", "s"), new SearchHit(6, "https://t6.test/", "t6", "s"));

    private static FakePageFetcher tsmcPages() {
        return new FakePageFetcher()
                .html("https://t1.test/", "<p>台積電法說會：毛利率創新高，資本支出維持，我們使用工具</p>")
                .html("https://t2.test/", "<p>台積電法說會重點：台積電毛利率優於預期，資本支出不變</p>")
                .html("https://t3.test/", "<p>台積電毛利率與先進製程，資本支出持續</p>")
                .html("https://t4.test/", "<p>法說會：外資看台積電，毛利率</p>")
                .html("https://t5.test/", "<p>台積電股價上漲，法說會，台積電</p>")
                .html("https://t6.test/", "<p>毛利率 毛利率 資本支出 資本支出 毛利率</p>");
    }

    private RerankOutcome expanded(FixedProvider provider, boolean extraSearch) {
        return reranker(provider, tsmcPages(), 0)
                .rerank(parser.parse("台積電 法說會"), "台積電 法說會", Purpose.DEVELOPMENT, false, true, extraSearch);
    }

    @Test
    void expansionLearnsRelatedTermsFromTheTopPages() {
        RerankOutcome outcome = expanded(new FixedProvider(TSMC_HITS), false);
        assertThat(outcome.relatedTerms()).extracting(RelatedTerm::term).startsWith("毛利率").contains("資本支出");
        assertThat(outcome.relatedTerms()).extracting(RelatedTerm::term).doesNotContain("我們", "使用", "工具");
    }

    @Test
    void expansionReRanksAndShowsTheRankBefore() {
        RerankOutcome outcome = expanded(new FixedProvider(TSMC_HITS), false);
        assertThat(outcome.results()).allMatch(r -> r.rankBefore() != null);
        // before: t2 3, t5 3, t1 2, t4 2, t3 0.5, t6 0 (ties in Google's order)
        // after:  t2 3 + 0.5 x 2 = 4, t1 2 + 0.5 x 2 = 3, t5 3 (no related terms), t4 2.5, t3 1.0, t6 0
        RerankedResult t1 = byUrl(outcome.results(), "https://t1.test/");
        assertThat(t1.rankBefore()).isEqualTo(3);
        assertThat(t1.rank()).isEqualTo(2);            // 毛利率 and 資本支出 moved it up
        assertThat(t1.score()).isEqualTo(3.0);
        assertThat(t1.counts()).containsKeys("台積電", "法說會", "毛利率", "資本支出");
        assertThat(byUrl(outcome.results(), "https://t5.test/").rank()).isEqualTo(3); // was 2
    }

    @Test
    void relatedTermsAloneScoreNothing() {
        RerankedResult t6 = byUrl(expanded(new FixedProvider(TSMC_HITS), false).results(), "https://t6.test/");
        assertThat(t6.score()).isZero();          // no typed keyword: coverage 0, however many related terms
        assertThat(t6.coverage()).isZero();
        assertThat(t6.rank()).isEqualTo(6);       // still listed (it is a Google result), last
    }

    @Test
    void relatedTermsAreLearnedFromDifferentSitesOnly() {
        // Regression from the real search "binary search tree": two pages of one site repeated
        // the same menu text ("drag", "brian holt") and it came out as a related term.
        List<SearchHit> hits = List.of(new SearchHit(1, "https://same.test/1", "a", "s"),
                new SearchHit(2, "https://same.test/2", "b", "s"), new SearchHit(3, "https://x.test/", "c", "s"),
                new SearchHit(4, "https://y.test/", "d", "s"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://same.test/1", "<p>binary tree node node, menu brian holt drag drag</p>")
                .html("https://same.test/2", "<p>binary tree node, menu brian holt drag</p>")
                .html("https://x.test/", "<p>binary tree subtree subtree node</p>")
                .html("https://y.test/", "<p>binary tree subtree</p>");
        RerankOutcome outcome = reranker(new FixedProvider(hits), fetcher, 0)
                .rerank(parser.parse("binary tree"), "binary tree", Purpose.DEVELOPMENT, false, true, false);
        assertThat(outcome.relatedTerms()).extracting(RelatedTerm::term)
                .doesNotContain("brian", "holt", "drag", "menu").contains("node", "subtree");
    }

    @Test
    void withoutExpansionNothingChanges() {
        RerankOutcome outcome = reranker(new FixedProvider(TSMC_HITS), tsmcPages(), 0)
                .rerank(parser.parse("台積電 法說會"), "台積電 法說會", Purpose.DEVELOPMENT, false, false, false);
        assertThat(outcome.relatedTerms()).isEmpty();
        assertThat(outcome.results()).allMatch(r -> r.rankBefore() == null);
        assertThat(outcome.extraQuery()).isNull();
    }

    @Test
    void extraSearchUsesTheTypedQueryPlusTwoRelatedTermsAndCostsOneMoreSearch() {
        List<SearchHit> extra = List.of(new SearchHit(1, "https://new.test/", "new", "s"),
                new SearchHit(2, "https://t1.test/", "t1 again", "s"));
        FixedProvider provider = new FixedProvider(TSMC_HITS, extra);
        RerankOutcome outcome = reranker(provider, tsmcPages().html("https://new.test/",
                "<p>台積電法說會 毛利率 資本支出 台積電</p>"), 0)
                .rerank(parser.parse("台積電 法說會"), "台積電 法說會", Purpose.DEVELOPMENT, false, true, true);
        assertThat(provider.queries).hasSize(2);
        assertThat(provider.queries.get(1)).startsWith("台積電 法說會 ").contains("毛利率");
        assertThat(outcome.extraQuery()).isEqualTo(provider.queries.get(1));
        RerankedResult fresh = byUrl(outcome.results(), "https://new.test/");
        assertThat(fresh.extraRank()).isEqualTo(1);
        assertThat(fresh.googleRank()).isNull();
        assertThat(fresh.rankBefore()).isNull();              // it was not in the list before
        assertThat(byUrl(outcome.results(), "https://t1.test/").extraRank()).isEqualTo(2); // also found again
        assertThat(outcome.results().stream().filter(r -> r.url().equals("https://t1.test/"))).hasSize(1);
    }

    @Test
    void repeatingAnExpandedSearchCostsNothing() {
        FixedProvider provider = new FixedProvider(TSMC_HITS, List.of());
        GoogleReranker reranker = reranker(provider, tsmcPages(), 0);
        reranker.rerank(parser.parse("台積電 法說會"), "台積電 法說會", Purpose.DEVELOPMENT, false, true, true);
        reranker.rerank(parser.parse("台積電 法說會"), "台積電 法說會", Purpose.DEVELOPMENT, false, true, true);
        assertThat(provider.queries).hasSize(2); // both searches came from the cache the second time
    }

    @Test
    void pagesNotLoadedInTimeAreScoredFromTheirSnippet() {
        // A search must not hang on one slow site: after the time limit the result is scored from
        // Google's title + snippet.
        List<SearchHit> hits = List.of(new SearchHit(1, "https://fast.test/", "fast", "ai"),
                new SearchHit(2, "https://slow.test/", "AI slow", "ai ai"));
        FakePageFetcher fetcher = new FakePageFetcher() {
            @Override
            public tw.edu.nccu.beatgoogle.model.WebPage fetch(String url, tw.edu.nccu.beatgoogle.fetch.FetchOptions o) {
                if (url.startsWith("https://slow.test")) {
                    try {
                        Thread.sleep(5_000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.fetch(url, o);
            }
        }.html("https://fast.test/", "<p>ai</p>").html("https://slow.test/", "<p>ai ai ai ai ai ai ai</p>");
        long start = System.nanoTime();
        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 0, java.time.Duration.ofMillis(500))
                .rerank(parser.parse("ai"), "ai", Purpose.DEVELOPMENT, false).results();
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - start)).isLessThan(java.time.Duration.ofSeconds(3));
        RerankedResult slow = byUrl(results, "https://slow.test/");
        assertThat(slow.usedSnippet()).isTrue();
        assertThat(slow.fetchError()).isEqualTo("too slow (search time limit)");
        assertThat(slow.score()).isEqualTo(5.0); // title "AI slow" 3 + snippet "ai ai" 2
        assertThat(byUrl(results, "https://fast.test/").usedSnippet()).isFalse();
    }

    @Test
    void secondSearchComesFromTheCache() {
        GoogleReranker reranker = reranker(HITS, pages());
        assertThat(reranker.rerank(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT, false).search().fromCache()).isFalse();
        assertThat(reranker.rerank(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT, false).search().fromCache()).isTrue();
    }

    @Test
    void companyJobPagesArePinnedWithGoogleResultsFirstInGooglesOrder() {
        List<SearchHit> hits = List.of(
                new SearchHit(1, "https://wiki.test/sinopac", "永豐金控 - 維基百科", "永豐金控 職涯 介紹"),
                new SearchHit(2, "https://bank.test/careers", "永豐銀行 人才招募", "最新職缺列表"),
                new SearchHit(3, "https://sinopac.test/home", "永豐金控 首頁", "永豐金控"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://wiki.test/sinopac",
                        "<title>永豐金控 職涯 介紹</title><p>" + "永豐金控 職涯 ".repeat(10) + "</p>")
                .html("https://bank.test/careers",
                        "<title>永豐銀行 人才招募</title><p>最新職缺列表，歡迎應徵儲備幹部。</p>")
                .html("https://sinopac.test/home",
                        "<title>永豐金控 首頁</title><p>永豐金控</p><a href=\"/ma\">儲備幹部招募</a>")
                .html("https://sinopac.test/ma",
                        "<title>永豐金控 儲備幹部招募</title><p>歡迎投遞履歷</p>");
        tw.edu.nccu.beatgoogle.model.Keyword topic = new tw.edu.nccu.beatgoogle.model.Keyword("職涯", 1.0, "職涯");
        List<tw.edu.nccu.beatgoogle.model.Keyword> keywords = List.of(
                new tw.edu.nccu.beatgoogle.model.Keyword("永豐金控", 1.0, "永豐金控"), topic);

        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 3)
                .rerank(keywords, "永豐金控 職涯", Purpose.DEVELOPMENT, false, false, false, topic).results();

        // bank/careers has score 0 (永豐銀行, not 永豐金控) and /ma has score 1.5, yet both are pinned above
        // wiki (score 26.0) and sinopac home (score 2.0). Inside the job group Google's result comes first
        // (Google finds a company's own site well; our counts favour job boards that repeat the name).
        assertThat(results).extracting(RerankedResult::url).containsExactly(
                "https://bank.test/careers",
                "https://sinopac.test/ma",
                "https://wiki.test/sinopac",
                "https://sinopac.test/home");
        assertThat(results).extracting(RerankedResult::jobMatch).containsExactly(true, true, false, false);
    }

    @Test
    void maxPerSiteIsStillEnforcedWithinPinnedJobTier() {
        List<SearchHit> hits = List.of(
                new SearchHit(1, "https://a.test/home", "台積電 首頁", "台積電"),
                new SearchHit(2, "https://b.test/jobs", "台積電 職缺 - 人力銀行", "台積電 徵才"),
                new SearchHit(3, "https://c.test/home", "台積電 新聞", "台積電"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://a.test/home",
                        "<title>台積電 首頁</title><p>" + "台積電 ".repeat(10) + "</p>"
                                + "<a href=\"/j1\">職缺1</a><a href=\"/j2\">職缺2</a>"
                                + "<a href=\"/j3\">職缺3</a><a href=\"/j4\">職缺4</a>")
                .html("https://a.test/j1", "<title>台積電 職缺1</title><p>" + "台積電 ".repeat(5) + "</p>")
                .html("https://a.test/j2", "<title>台積電 職缺2</title><p>" + "台積電 ".repeat(4) + "</p>")
                .html("https://a.test/j3", "<title>台積電 職缺3</title><p>" + "台積電 ".repeat(3) + "</p>")
                .html("https://a.test/j4", "<title>台積電 職缺4</title><p>" + "台積電 ".repeat(2) + "</p>")
                .html("https://b.test/jobs", "<title>台積電 職缺</title><p>台積電</p>")
                .html("https://c.test/home", "<title>台積電 新聞</title><p>台積電</p><a href=\"/job\">職缺</a>")
                .html("https://c.test/job", "<title>台積電 職缺</title><p></p>");

        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 3)
                .rerank(parser.parse("台積電 職缺"), "台積電 職缺", Purpose.DEVELOPMENT, false).results();

        // Job group: Google's job result b first, then sub-pages by score (j1 11, j2 10, j3 9, j4 8, c/job 6),
        // but site a keeps at most 3 of them before c's job page; a's 4th still stays above the non-job pages.
        assertThat(results).extracting(RerankedResult::url).containsExactly(
                "https://b.test/jobs",
                "https://a.test/j1",
                "https://a.test/j2",
                "https://a.test/j3",
                "https://c.test/job",
                "https://a.test/j4",
                "https://a.test/home",
                "https://c.test/home");
        assertThat(results).extracting(RerankedResult::jobMatch)
                .containsExactly(true, true, true, true, true, true, false, false);
    }

    @Test
    void jobTitleSearchIsNotPinnedAndStaysInScoreOrder() {
        List<SearchHit> hits = List.of(
                new SearchHit(1, "https://a.test/intro", "資料分析師 是什麼", "介紹"),
                new SearchHit(2, "https://b.test/jobs", "資料分析師 職缺", "徵才"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://a.test/intro", "<title>資料分析師 是什麼</title><p>" + "資料分析師 ".repeat(9) + "</p>")
                .html("https://b.test/jobs", "<title>資料分析師 職缺</title><p>資料分析師 徵才</p>");

        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 3)
                .rerank(parser.parse("資料分析師"), "資料分析師", Purpose.DEVELOPMENT, false).results();

        assertThat(results).extracting(RerankedResult::url).containsExactly("https://a.test/intro", "https://b.test/jobs");
        assertThat(results).extracting(RerankedResult::jobMatch).containsExactly(false, false);
    }

    @Test
    void topicOnlySubPagesScoreZeroAndAreExcludedAndCrawlPrioritizesTypedKeywords() {
        // Regression from the real search "永豐金控": generic university career sub-pages
        // ("關於學生職涯發展", "職涯諮詢") repeated 職涯 14–23 times with 0 mentions of 永豐金控
        // and outranked Google's official sinopac.com result.
        List<SearchHit> hits = List.of(
                new SearchHit(1, "https://sinopac.test/news", "永豐金控 SinoPac Holdings", "永豐金控 職涯"),
                new SearchHit(2, "https://nsysu.test/article", "永豐金控 校園分享", "永豐金控 職涯"));
        StringBuilder manyLinks = new StringBuilder("<title>永豐金控 校園分享</title><p>永豐金控 職涯</p>");
        // 5 generic topic links followed by 1 typed-keyword link; subPages = 5, so without
        // prioritizing typed keywords the crawler wastes budget on topic links.
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://sinopac.test/news",
                        "<title>永豐金控 SinoPac Holdings</title><p>永豐金控 職涯</p>")
                .html("https://nsysu.test/article",
                        manyLinks.toString()
                                + "<a href=\"/career1\">學生職涯發展</a>"
                                + "<a href=\"/career2\">職涯諮詢</a>"
                                + "<a href=\"/career3\">職涯平台</a>"
                                + "<a href=\"/career4\">職涯規劃</a>"
                                + "<a href=\"/career5\">職涯輔導</a>"
                                + "<a href=\"/sinopac\">永豐金控介紹</a>")
                .html("https://nsysu.test/career1", "<title>關於學生職涯發展</title><p>" + "職涯 ".repeat(22) + "</p>")
                .html("https://nsysu.test/career2", "<title>職涯諮詢</title><p>" + "職涯 ".repeat(14) + "</p>")
                .html("https://nsysu.test/career3", "<title>職涯平台</title><p>" + "職涯 ".repeat(10) + "</p>")
                .html("https://nsysu.test/career4", "<title>職涯規劃</title><p>" + "職涯 ".repeat(10) + "</p>")
                .html("https://nsysu.test/career5", "<title>職涯輔導</title><p>" + "職涯 ".repeat(10) + "</p>")
                .html("https://nsysu.test/sinopac", "<title>永豐金控介紹</title><p>永豐金控 相關資訊</p>");
        tw.edu.nccu.beatgoogle.model.Keyword topic = new tw.edu.nccu.beatgoogle.model.Keyword("職涯", 1.0, "職涯");
        List<tw.edu.nccu.beatgoogle.model.Keyword> keywords = List.of(
                new tw.edu.nccu.beatgoogle.model.Keyword("永豐金控", 1.0, "永豐金控"), topic);

        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 3)
                .rerank(keywords, "永豐金控 職涯", Purpose.DEVELOPMENT, false, false, false, topic).results();

        // Topic-only sub-pages must be completely excluded; the 永豐金控 sub-page IS crawled and kept.
        assertThat(results).extracting(RerankedResult::url).containsExactlyInAnyOrder(
                "https://sinopac.test/news",
                "https://nsysu.test/article",
                "https://nsysu.test/sinopac");
        assertThat(results).extracting(RerankedResult::url)
                .doesNotContain("https://nsysu.test/career1", "https://nsysu.test/career2");
    }

    @Test
    void topicOnlyGoogleResultScoresZero() {
        List<SearchHit> hits = List.of(
                new SearchHit(1, "https://career-only.test/", "職涯發展", "職涯 職涯 職涯"),
                new SearchHit(2, "https://sinopac.test/", "永豐金控", "永豐金控"));
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://career-only.test/", "<title>關於學生職涯發展</title><p>" + "職涯 ".repeat(20) + "</p>")
                .html("https://sinopac.test/", "<title>永豐金控</title><p>永豐金控</p>");
        tw.edu.nccu.beatgoogle.model.Keyword topic = new tw.edu.nccu.beatgoogle.model.Keyword("職涯", 1.0, "職涯");
        List<tw.edu.nccu.beatgoogle.model.Keyword> keywords = List.of(
                new tw.edu.nccu.beatgoogle.model.Keyword("永豐金控", 1.0, "永豐金控"), topic);

        List<RerankedResult> results = reranker(new FixedProvider(hits), fetcher, 3)
                .rerank(keywords, "永豐金控 職涯", Purpose.DEVELOPMENT, false, false, false, topic).results();

        assertThat(results).extracting(RerankedResult::url)
                .containsExactly("https://sinopac.test/", "https://career-only.test/");
        assertThat(byUrl(results, "https://career-only.test/").score()).isZero();
    }

    @Test
    void noHits() {
        assertThat(rerank(new ArrayList<>(), new FakePageFetcher(), "zzz")).isEmpty();
    }
}
