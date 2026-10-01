package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebTree;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class SiteCrawlerTest {

    private static final String SITE = "https://site.test/";
    private static final FetchOptions ZH = new FetchOptions(FetchOptions.ZH_TW_FIRST, false);
    /** A keyword no test page contains: every link has priority 0, so the order is plain BFS. */
    private static final List<Keyword> NO_HITS = List.of(new Keyword("zzzz"));

    /**
     * A small site with a cycle (pages link back to /), duplicate links, relative links,
     * an off-site link, a PDF link, and a page that is deeper than the depth limit.
     */
    private static FakePageFetcher fakeSite() {
        return new FakePageFetcher()
                .html(SITE, """
                        <title>home</title>
                        <a href="/a">a</a> <a href="b">b</a> <a href="/a">a again</a>
                        <a href="/a#part">a with fragment</a>
                        <a href="https://other.test/x">off-site</a> <a href="/file.pdf">pdf</a>""")
                .html(SITE + "a", "<title>a</title><a href=\"/\">home</a> <a href=\"a/1\">a1</a> <a href=\"/b\">b</a>")
                .html(SITE + "b", "<title>b</title><a href=\"/b/1\">b1</a>")
                .html(SITE + "a/1", "<title>a1</title><a href=\"/a/1/deep\">deep</a>")
                .html(SITE + "b/1", "<title>b1</title><a href=\"/\">home</a>")
                .html(SITE + "a/1/deep", "<title>deep</title>");
    }

    private static SiteCrawler crawler(FakePageFetcher fetcher, int maxDepth, int maxPages) {
        TextNormalizer normalizer = new TextNormalizer();
        return new SiteCrawler(fetcher, new LinkPriority(new WordCounter(normalizer)), maxDepth, maxPages);
    }

    private static List<String> urls(WebTree tree) {
        return tree.preOrder().stream().map(n -> n.getPage().url()).toList();
    }

    @Test
    void bestFirstFetchesTheMostPromisingLinksFirst() {
        // Home links to 4 pages; with a budget of 3 pages only the 2 best links are fetched.
        FakePageFetcher fetcher = new FakePageFetcher()
                .html(SITE, """
                        <a href="/contact">聯絡我們</a> <a href="/search">搜尋</a>
                        <a href="/news/1">AI 新聞</a> <a href="/ai">AI 代理入門</a>""")
                .html(SITE + "ai", "<title>AI 代理</title>")
                .html(SITE + "news/1", "<title>新聞</title>");
        List<Keyword> keywords = new QueryParser(new TextNormalizer()).parse("AI 代理");
        WebTree tree = crawler(fetcher, 2, 3).crawl(SITE, keywords, ZH);
        // /ai: text "ai 代理入門" -> 2 x (1 + 1) + URL "/ai" 1 = 5;  /news/1: text "ai 新聞" -> 2 x 1 = 2
        assertThat(fetcher.requested()).containsExactly(SITE, SITE + "ai", SITE + "news/1");
        assertThat(urls(tree)).doesNotContain(SITE + "contact", SITE + "search");
    }

    @Test
    void bestFirstGoesDeeperWhenTheDeepLinkIsBetter() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .html(SITE, "<a href=\"/about\">關於</a> <a href=\"/ml\">機器學習</a>")
                .html(SITE + "ml", "<title>ML</title><a href=\"/ml/intro\">機器學習入門</a>")
                .html(SITE + "ml/intro", "<title>intro</title>")
                .html(SITE + "about", "<title>about</title>");
        List<Keyword> keywords = new QueryParser(new TextNormalizer()).parse("机器学习");
        WebTree tree = crawler(fetcher, 2, 3).crawl(SITE, keywords, ZH);
        assertThat(urls(tree)).containsExactly(SITE, SITE + "ml", SITE + "ml/intro");
        assertThat(tree.preOrder()).extracting(WebNode::getDepth).containsExactly(0, 1, 2);
    }

    @Test
    void withoutKeywordHitsTheOrderIsBreadthFirst() {
        FakePageFetcher fetcher = fakeSite();
        WebTree tree = crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, ZH);

        // pre-order: home, a, a/1, b, b/1  (b is a child of home: home found it first)
        assertThat(urls(tree)).containsExactly(SITE, SITE + "a", SITE + "a/1", SITE + "b", SITE + "b/1");
        WebNode home = tree.getRoot();
        assertThat(home.getChildren()).extracting(n -> n.getPage().url()).containsExactly(SITE + "a", SITE + "b");
        assertThat(tree.preOrder()).extracting(WebNode::getDepth).containsExactly(0, 1, 2, 1, 2);
        // breadth first: all of depth 1 is fetched before depth 2
        assertThat(fetcher.requested()).containsExactly(SITE, SITE + "a", SITE + "b", SITE + "a/1", SITE + "b/1");
    }

    @Test
    void neverLeavesTheSiteFetchesPdfsOrRevisitsPages() {
        FakePageFetcher fetcher = fakeSite();
        crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, ZH);
        assertThat(fetcher.requested()).doesNotContain("https://other.test/x", SITE + "file.pdf", SITE + "a/1/deep");
        assertThat(fetcher.requested()).doesNotHaveDuplicates();
    }

    @Test
    void depthLimit() {
        assertThat(urls(crawler(fakeSite(), 1, 20).crawl(SITE, NO_HITS, ZH)))
                .containsExactly(SITE, SITE + "a", SITE + "b");
        assertThat(urls(crawler(fakeSite(), 0, 20).crawl(SITE, NO_HITS, ZH))).containsExactly(SITE);
        assertThat(urls(crawler(fakeSite(), 3, 20).crawl(SITE, NO_HITS, ZH))).contains(SITE + "a/1/deep");
    }

    @Test
    void pageLimit() {
        FakePageFetcher fetcher = fakeSite();
        WebTree tree = crawler(fetcher, 2, 3).crawl(SITE, NO_HITS, ZH);
        assertThat(urls(tree)).containsExactly(SITE, SITE + "a", SITE + "b");
        assertThat(fetcher.requested()).hasSize(3);
    }

    @Test
    void wwwCountsAsTheSameSite() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .html("https://www.site.test/", "<a href=\"https://site.test/c\">c</a>")
                .html("https://site.test/c", "<title>c</title>");
        assertThat(urls(crawler(fetcher, 2, 20).crawl("https://www.site.test/", NO_HITS, ZH)))
                .containsExactly("https://www.site.test/", "https://site.test/c");
    }

    @Test
    void brokenLinksAreLeavesWithAnError() {
        FakePageFetcher fetcher = new FakePageFetcher().html(SITE, "<a href=\"/missing\">x</a>");
        WebTree tree = crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, ZH);
        WebNode missing = tree.getRoot().getChildren().get(0);
        assertThat(missing.getPage().error()).isEqualTo("HTTP 404");
        assertThat(missing.isLeaf()).isTrue();
    }

    @Test
    void failedRootGivesASingleNodeTree() {
        WebTree tree = crawler(new FakePageFetcher(), 2, 20).crawl("https://dead.test/", NO_HITS, ZH);
        assertThat(tree.size()).isEqualTo(1);
        assertThat(tree.getRoot().getPage().isOk()).isFalse();
    }

    @Test
    void invalidRootUrl() {
        WebTree tree = crawler(new FakePageFetcher(), 2, 20).crawl("mailto:a@b.tw", NO_HITS, ZH);
        assertThat(tree.size()).isEqualTo(1);
        assertThat(tree.getRoot().getPage().error()).isEqualTo("unsupported URL");
    }

    @Test
    void chineseSiteWithChinesePathsAndBig5Page() {
        String root = "https://site.tw/課程/";
        String dsUrl = UrlNormalizer.normalize("https://site.tw/課程/資料結構.html");
        FakePageFetcher fetcher = new FakePageFetcher()
                .html(UrlNormalizer.normalize(root), "<title>課程</title><a href=\"資料結構.html\">資料結構</a>")
                .bytes(dsUrl, "<meta charset=\"big5\"><title>資料結構</title><p>演算法與資料結構</p>"
                        .getBytes(Charset.forName("MS950")), "text/html");
        WebTree tree = crawler(fetcher, 2, 20).crawl(root, NO_HITS, ZH);
        assertThat(tree.size()).isEqualTo(2);
        WebNode ds = tree.getRoot().getChildren().get(0);
        assertThat(ds.getPage().url()).isEqualTo(dsUrl);
        assertThat(ds.getPage().title()).isEqualTo("資料結構");
        assertThat(ds.getPage().body()).isEqualTo("演算法與資料結構");
    }

    @Test
    void samePageUnderTwoUrlsIsCountedOnce() {
        // Regression from the real crawl: aws.amazon.com links /events/?nc2=a and /events/?nc2=b,
        // the same page with different tracking parameters. It must not be scored twice.
        FakePageFetcher fetcher = new FakePageFetcher()
                .html(SITE, "<a href=\"/events/?nc2=a\">1</a> <a href=\"/events/?nc2=b\">2</a> <a href=\"/other\">3</a>")
                .html(SITE + "events/?nc2=a", "<title>Events</title><p>AI events</p>")
                .html(SITE + "events/?nc2=b", "<title>Events</title><p>AI events</p>")
                .html(SITE + "other", "<title>Other</title><p>AI events</p>");
        WebTree tree = crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, ZH);
        assertThat(urls(tree)).containsExactly(SITE, SITE + "events/?nc2=a", SITE + "other");
    }

    @Test
    void duplicateOfTheStartPageIsSkipped() {
        FakePageFetcher fetcher = new FakePageFetcher()
                .html(SITE, "<title>Home</title><p>hello</p><a href=\"/index.html\">home</a>")
                .html(SITE + "index.html", "<title>Home</title><p>hello</p><a href=\"/index.html\">home</a>");
        assertThat(urls(crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, ZH))).containsExactly(SITE);
    }

    @Test
    void fetchOptionsArePassedToEveryRequest() {
        FakePageFetcher fetcher = fakeSite();
        FetchOptions en = new FetchOptions(FetchOptions.EN_FIRST, true);
        crawler(fetcher, 2, 20).crawl(SITE, NO_HITS, en);
        assertThat(fetcher.options()).allMatch(en::equals);
    }
}
