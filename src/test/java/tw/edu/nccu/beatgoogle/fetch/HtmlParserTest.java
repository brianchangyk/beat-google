package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Link;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.support.Fixtures;

class HtmlParserTest {

    private final HtmlParser parser = new HtmlParser();

    private WebPage parse(String fixture, String url) {
        return parser.parse(url, url, 200, Fixtures.bytes(fixture), "text/html");
    }

    @Test
    void englishPage() {
        WebPage page = parse("en_normal.html", "https://example.com/page");
        assertThat(page.title()).isEqualTo("AI Agents: A Practical Guide");
        assertThat(page.body()).startsWith("What is an AI agent?");
        assertThat(page.body()).contains("An AI agent is a program");
        assertThat(page.body()).doesNotContain("console.log", "Home", "weekly", "Practical Guide");
        assertThat(page.isOk()).isTrue();
        assertThat(page.status()).isEqualTo(200);
    }

    @Test
    void linksIncludeNavigationLinks() {
        WebPage page = parse("en_normal.html", "https://example.com/page");
        assertThat(page.links()).containsExactly(
                new Link("https://example.com/", "Home"), new Link("https://example.com/blog", "AI agent blog"));
    }

    @Test
    void traditionalChinesePage() {
        WebPage page = parse("zh_hant_utf8.html", "https://example.tw/");
        assertThat(page.title()).isEqualTo("機器學習入門｜人工智慧教室");
        assertThat(page.body()).contains("機器學習可以找出規律"); // <b>機器</b>學習 stays one word
        assertThat(page.body()).doesNotContain("首頁", "版權所有", "var s");
    }

    @Test
    void big5FromMetaCharset() {
        WebPage page = parse("zh_big5.html", "https://example.tw/");
        assertThat(page.title()).isEqualTo("台灣大學資訊系");
        assertThat(page.body()).contains("歡迎大學生選修");
    }

    @Test
    void big5FromHttpHeader() {
        byte[] body = "<p>資料結構</p>".getBytes(Charset.forName("MS950"));
        WebPage page = parser.parse("https://a.tw/", "https://a.tw/", 200, body, "text/html; charset=Big5");
        assertThat(page.body()).isEqualTo("資料結構");
    }

    @Test
    void gbkDeclaredAsGb2312() {
        WebPage page = parse("zh_gbk.html", "https://example.cn/");
        assertThat(page.title()).isEqualTo("人工智能代理");
        assertThat(page.body()).contains("智能代理简介");
    }

    @Test
    void linksWithChinesePathsAreAbsoluteAndNormalized() {
        WebPage page = parse("zh_links.html", "https://example.tw/課程/index.html");
        assertThat(page.links()).containsExactly(
                new Link(UrlNormalizer.normalize("https://example.tw/關於我們"), "關於"),
                new Link(UrlNormalizer.normalize("https://example.tw/課程/資料結構.html"), "資料結構"),
                new Link("https://zh.wikipedia.org/wiki/%E6%A9%9F%E5%99%A8%E5%AD%B8%E7%BF%92", "維基"));
        // mailto, javascript, the page itself (#top) and the duplicate (#part2) are removed;
        // the duplicate keeps the first link's text
    }

    @Test
    void finalUrlIsTheBaseForLinks() {
        WebPage page = parser.parse("https://old.example.com/", "https://new.example.com/dir/", 200,
                "<a href=\"next.html\">n</a>".getBytes(), "text/html");
        assertThat(page.links()).extracting(Link::url).containsExactly("https://new.example.com/dir/next.html");
    }

    @Test
    void emptyLinkTextIsFilledFromALaterLinkToTheSameUrl() {
        WebPage page = parser.parse("https://a.tw/", "https://a.tw/", 200,
                "<a href=\"/ai\"><img src=\"x.png\"></a> <a href=\"/ai\">AI 代理</a>".getBytes(), "text/html");
        assertThat(page.links()).containsExactly(new Link("https://a.tw/ai", "AI 代理"));
    }

    @Test
    void emptyPage() {
        WebPage page = parse("empty.html", "https://example.com/");
        assertThat(page.title()).isEmpty();
        assertThat(page.body()).isEmpty();
        assertThat(page.isOk()).isTrue();
    }
}
