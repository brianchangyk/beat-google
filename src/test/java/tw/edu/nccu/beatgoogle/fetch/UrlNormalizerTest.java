package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UrlNormalizerTest {

    @ParameterizedTest
    @CsvSource({
        "HTTP://Example.COM, http://example.com/",
        "https://example.com:443/a, https://example.com/a",
        "http://example.com:80/a, http://example.com/a",
        "http://example.com:8080/a, http://example.com:8080/a",
        "https://example.com/a#section, https://example.com/a",
        "'  https://example.com/a  ', https://example.com/a",
        "https://example.com/blog/, https://example.com/blog/",
        "https://example.com/a%2fb, https://example.com/a%2Fb",
        "https://example.com/a b, https://example.com/a%20b",
        "https://example.com/p?b=2&a=1, https://example.com/p?b=2&a=1",
    })
    void normalizes(String input, String expected) {
        assertThat(UrlNormalizer.normalize(input)).isEqualTo(expected);
    }

    @Test
    void commonTrackingParametersAreDropped() {
        assertThat(UrlNormalizer.normalize("https://example.com/p?b=2&utm_source=x&a=1&fbclid=abc&UTM_Medium=y&gclid=z"))
                .isEqualTo("https://example.com/p?b=2&a=1");
        assertThat(UrlNormalizer.normalize("https://example.com/?utm_source=x")).isEqualTo("https://example.com/");
    }

    @Test
    void chinesePathEncodedAndDecodedFormsAreEqual() {
        String expected = "https://zh.wikipedia.org/wiki/%E6%A9%9F%E5%99%A8%E5%AD%B8%E7%BF%92";
        assertThat(UrlNormalizer.normalize("https://zh.wikipedia.org/wiki/機器學習")).isEqualTo(expected);
        assertThat(UrlNormalizer.normalize(
                "https://zh.wikipedia.org/wiki/%e6%a9%9f%e5%99%a8%e5%ad%b8%e7%bf%92")).isEqualTo(expected);
    }

    @Test
    void chineseQueryAndDomain() {
        assertThat(UrlNormalizer.normalize("https://example.com/search?q=代理"))
                .isEqualTo("https://example.com/search?q=%E4%BB%A3%E7%90%86");
        assertThat(UrlNormalizer.normalize("https://中文.tw/")).isEqualTo("https://xn--fiq228c.tw/");
    }

    @Test
    void isIdempotent() {
        String once = UrlNormalizer.normalize("https://Example.com:443/wiki/機器學習?q=代理#top");
        assertThat(UrlNormalizer.normalize(once)).isEqualTo(once);
    }

    @Test
    void nonWebUrlsGiveNull() {
        assertThat(UrlNormalizer.normalize("mailto:a@b.com")).isNull();
        assertThat(UrlNormalizer.normalize("javascript:void(0)")).isNull();
        assertThat(UrlNormalizer.normalize("ftp://example.com/x")).isNull();
        assertThat(UrlNormalizer.normalize("not a url")).isNull();
        assertThat(UrlNormalizer.normalize(null)).isNull();
    }

    @Test
    void hostOf() {
        assertThat(UrlNormalizer.host("https://www.Example.com/a")).isEqualTo("www.example.com");
        assertThat(UrlNormalizer.host("mailto:a@b.com")).isNull();
    }
}
