package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties.Crawl;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.support.TestServer;
import tw.edu.nccu.beatgoogle.support.TestServer.Route;

class JsoupPageFetcherTest {

    private static final FetchOptions ZH = new FetchOptions(FetchOptions.ZH_TW_FIRST, false);

    private TestServer server;
    private long now;
    private final List<Long> sleeps = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = new TestServer();
        now = 0;
        sleeps.clear();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private JsoupPageFetcher fetcher(int timeoutMillis, int maxBytes, boolean respectRobots) {
        Crawl crawl = new Crawl("BeatGoogleBot/0.1 (test)", timeoutMillis, maxBytes, 1000, respectRobots, 2, 20);
        return new JsoupPageFetcher(crawl, new HtmlParser(), () -> now, millis -> {
            sleeps.add(millis);
            now += millis;
        });
    }

    private JsoupPageFetcher fetcher() {
        return fetcher(2000, 2_000_000, true);
    }

    @Test
    void fetchesHtmlAndSendsHeaders() {
        server.html("/page", "<title>機器學習</title><p>AI 代理</p>");
        WebPage page = fetcher().fetch(server.url("/page"), ZH);
        assertThat(page.isOk()).isTrue();
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.title()).isEqualTo("機器學習");
        assertThat(page.body()).isEqualTo("AI 代理");
        Map<String, List<String>> headers = server.requestHeaders().get(server.requestHeaders().size() - 1);
        assertThat(headers.get("User-agent")).containsExactly("BeatGoogleBot/0.1 (test)");
        assertThat(headers.get("Accept-language").get(0)).startsWith("zh-TW");
    }

    @Test
    void notFoundIsAnError() {
        WebPage page = fetcher().fetch(server.url("/missing"), ZH);
        assertThat(page.error()).isEqualTo("HTTP 404");
        assertThat(page.status()).isEqualTo(404);
    }

    @Test
    void pdfIsSkipped() {
        server.route("/a.pdf", new Route(200, "application/pdf", "%PDF".getBytes(), Map.of(), 0));
        assertThat(fetcher().fetch(server.url("/a.pdf"), ZH).error())
                .isEqualTo("non-HTML content: application/pdf");
    }

    @Test
    void redirectIsFollowed() {
        server.redirect("/old", server.url("/new")).html("/new", "<p>new</p>");
        WebPage page = fetcher().fetch(server.url("/old"), ZH);
        assertThat(page.isOk()).isTrue();
        assertThat(page.finalUrl()).isEqualTo(server.url("/new"));
        assertThat(page.body()).isEqualTo("new");
    }

    @Test
    void redirectLoopIsAnError() {
        server.redirect("/a", server.url("/b")).redirect("/b", server.url("/a"));
        WebPage page = fetcher().fetch(server.url("/a"), ZH);
        assertThat(page.isOk()).isFalse();
        assertThat(page.error()).containsIgnoringCase("redirect");
    }

    @Test
    void bodyIsCapped() {
        server.html("/big", "<p>" + "x".repeat(5000) + "</p>");
        WebPage page = fetcher(2000, 1000, true).fetch(server.url("/big"), ZH);
        assertThat(page.isOk()).isTrue();
        assertThat(page.body().length()).isLessThanOrEqualTo(1000);
    }

    @Test
    void slowServerTimesOut() {
        server.route("/slow", new Route(200, "text/html", "<p>late</p>".getBytes(), Map.of(), 1500));
        WebPage page = fetcher(300, 2_000_000, false).fetch(server.url("/slow"), ZH);
        assertThat(page.isOk()).isFalse();
        assertThat(page.error()).containsIgnoringCase("timeout");
    }

    @Test
    void robotsTxtIsObeyedAndReadOncePerHost() {
        server.route("/robots.txt", new Route(200, "text/plain",
                "User-agent: *\nDisallow: /private\n".getBytes(), Map.of(), 0));
        server.html("/page", "<p>ok</p>").html("/private/x", "<p>secret</p>");
        JsoupPageFetcher fetcher = fetcher();
        WebPage blocked = fetcher.fetch(server.url("/private/x"), ZH);
        WebPage allowed = fetcher.fetch(server.url("/page"), ZH);
        assertThat(blocked.error()).isEqualTo("blocked by robots.txt");
        assertThat(allowed.isOk()).isTrue();
        assertThat(server.count("/private/x")).isZero();
        assertThat(server.count("/robots.txt")).isEqualTo(1);
    }

    @Test
    void missingRobotsTxtAllowsEverything() {
        server.html("/page", "<p>ok</p>");
        assertThat(fetcher().fetch(server.url("/page"), ZH).isOk()).isTrue();
    }

    @Test
    void robotsTxtServerErrorBlocks() {
        server.route("/robots.txt", new Route(500, "text/plain", "oops".getBytes(), Map.of(), 0));
        server.html("/page", "<p>ok</p>");
        assertThat(fetcher().fetch(server.url("/page"), ZH).error()).isEqualTo("blocked by robots.txt");
        assertThat(server.count("/page")).isZero();
    }

    @Test
    void robotsTxtCanBeIgnored() {
        server.route("/robots.txt", new Route(200, "text/plain",
                "User-agent: *\nDisallow: /\n".getBytes(), Map.of(), 0));
        server.html("/page", "<p>ok</p>");
        assertThat(fetcher(2000, 2_000_000, false).fetch(server.url("/page"), ZH).isOk()).isTrue();
        assertThat(server.count("/robots.txt")).isZero();
    }

    @Test
    void unreachableHostReportsTheNetworkErrorNotRobots() {
        String deadUrl = server.url("/page");
        server.close(); // nothing listens on this port any more
        WebPage page = fetcher().fetch(deadUrl, ZH);
        assertThat(page.isOk()).isFalse();
        assertThat(page.error()).doesNotContain("robots");
        assertThat(page.error()).containsIgnoringCase("connect");
    }

    @Test
    void robotsTxtNetworkErrorIsRetriedOnTheNextFetch() {
        // Regression: a temporary robots.txt timeout must not block the host for good.
        server.route("/robots.txt", new Route(200, "text/plain", "".getBytes(), Map.of(), 1500));
        server.html("/page", "<p>ok</p>");
        JsoupPageFetcher fetcher = fetcher(300, 2_000_000, true);
        assertThat(fetcher.fetch(server.url("/page"), ZH).isOk()).isFalse(); // robots.txt timed out
        server.route("/robots.txt", new Route(404, "text/plain", "".getBytes(), Map.of(), 0));
        assertThat(fetcher.fetch(server.url("/page"), ZH).isOk()).isTrue();
        assertThat(server.count("/robots.txt")).isEqualTo(2);
    }

    @Test
    void waitsBetweenRequestsToTheSameHost() {
        server.html("/a", "<p>a</p>").html("/b", "<p>b</p>");
        JsoupPageFetcher fetcher = fetcher();
        fetcher.fetch(server.url("/a"), ZH); // robots.txt, then /a after a 1 s wait
        fetcher.fetch(server.url("/b"), ZH); // another 1 s wait
        assertThat(sleeps).containsExactly(1000L, 1000L);
    }

    @Test
    void big5PageFromServer() {
        byte[] body = "<title>台灣大學</title><p>資料結構</p>".getBytes(Charset.forName("MS950"));
        server.route("/big5", new Route(200, "text/html; charset=big5", body, Map.of(), 0));
        WebPage page = fetcher().fetch(server.url("/big5"), ZH);
        assertThat(page.title()).isEqualTo("台灣大學");
        assertThat(page.body()).isEqualTo("資料結構");
    }

    @Test
    void chinesePathIsRequestedPercentEncoded() {
        server.route("/%E8%AA%B2%E7%A8%8B", new Route(200, "text/html; charset=utf-8",
                "<p>課程</p>".getBytes(StandardCharsets.UTF_8), Map.of(), 0));
        WebPage page = fetcher().fetch(server.url("/課程"), ZH);
        assertThat(page.isOk()).isTrue();
        assertThat(server.count("/%E8%AA%B2%E7%A8%8B")).isEqualTo(1);
    }

    @Test
    void unsupportedSchemeIsAnError() {
        assertThat(fetcher().fetch("ftp://example.com/x", ZH).error()).isEqualTo("unsupported URL");
    }
}
