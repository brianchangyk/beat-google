package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tw.edu.nccu.beatgoogle.model.Link;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;

class CachedPageFetcherTest {

    private static final String URL = "https://example.tw/";
    private static final FetchOptions ZH = new FetchOptions(FetchOptions.ZH_TW_FIRST, false);
    private static final FetchOptions EN = new FetchOptions(FetchOptions.EN_FIRST, false);

    @TempDir
    Path dir;

    private final WebPage page = new WebPage(URL, URL, 200, "機器學習", "AI 代理 內文",
            List.of(new Link("https://example.tw/a", "連結")), null);

    @Test
    void secondFetchComesFromTheCacheEvenInANewInstance() {
        FakePageFetcher delegate = new FakePageFetcher().page(page);
        WebPage first = new CachedPageFetcher(delegate, dir).fetch(URL, ZH);
        WebPage second = new CachedPageFetcher(delegate, dir).fetch(URL, ZH);
        assertThat(first).isEqualTo(page);
        assertThat(second).isEqualTo(page);
        assertThat(delegate.requested()).containsExactly(URL);
    }

    @Test
    void refreshFetchesAgain() {
        FakePageFetcher delegate = new FakePageFetcher().page(page);
        CachedPageFetcher cached = new CachedPageFetcher(delegate, dir);
        cached.fetch(URL, ZH);
        cached.fetch(URL, new FetchOptions(FetchOptions.ZH_TW_FIRST, true));
        assertThat(delegate.requested()).hasSize(2);
    }

    @Test
    void eachLanguageIsCachedSeparately() {
        FakePageFetcher delegate = new FakePageFetcher().page(page);
        CachedPageFetcher cached = new CachedPageFetcher(delegate, dir);
        cached.fetch(URL, ZH);
        cached.fetch(URL, EN);
        cached.fetch(URL, EN);
        assertThat(delegate.requested()).hasSize(2);
    }

    @Test
    void failuresAreCachedToo() {
        FakePageFetcher delegate = new FakePageFetcher();
        CachedPageFetcher cached = new CachedPageFetcher(delegate, dir);
        assertThat(cached.fetch("https://dead.example/", ZH).error()).isEqualTo("HTTP 404");
        assertThat(cached.fetch("https://dead.example/", ZH).error()).isEqualTo("HTTP 404");
        assertThat(delegate.requested()).hasSize(1);
    }

    @Test
    void networkErrorsAreNotCachedSoTheNextRequestTriesAgain() {
        // Regression: a temporary timeout on www.nccu.edu.tw was cached and stuck.
        FakePageFetcher delegate = new FakePageFetcher()
                .page(WebPage.failed(URL, "HttpConnectTimeoutException: HTTP connect timed out"));
        CachedPageFetcher cached = new CachedPageFetcher(delegate, dir);
        cached.fetch(URL, ZH);
        cached.fetch(URL, ZH);
        assertThat(delegate.requested()).hasSize(2);
    }

    @Test
    void robotsBlockIsCached() {
        FakePageFetcher delegate = new FakePageFetcher()
                .page(WebPage.failed(URL, JsoupPageFetcher.BLOCKED));
        CachedPageFetcher cached = new CachedPageFetcher(delegate, dir);
        cached.fetch(URL, ZH);
        cached.fetch(URL, ZH);
        assertThat(delegate.requested()).hasSize(1);
    }

    @Test
    void damagedCacheFileIsTreatedAsAMiss() throws IOException {
        FakePageFetcher delegate = new FakePageFetcher().page(page);
        new CachedPageFetcher(delegate, dir).fetch(URL, ZH);
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                Files.writeString(file, "{not json");
            }
        }
        assertThat(new CachedPageFetcher(delegate, dir).fetch(URL, ZH)).isEqualTo(page);
        assertThat(delegate.requested()).hasSize(2);
    }

    @Test
    void cacheFilesAreReadableUtf8Json() throws IOException {
        new CachedPageFetcher(new FakePageFetcher().page(page), dir).fetch(URL, ZH);
        try (Stream<Path> files = Files.list(dir)) {
            String json = Files.readString(files.findFirst().orElseThrow());
            assertThat(json).contains("機器學習");
        }
    }
}
