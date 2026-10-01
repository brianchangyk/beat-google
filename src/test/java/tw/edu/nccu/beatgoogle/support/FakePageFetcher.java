package tw.edu.nccu.beatgoogle.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.model.WebPage;

/** A {@link PageFetcher} that serves prepared pages; unknown URLs fail with HTTP 404. */
public class FakePageFetcher implements PageFetcher {

    private final Map<String, WebPage> pages = new HashMap<>();
    private final List<String> requested = new ArrayList<>();
    private final List<FetchOptions> options = new ArrayList<>();

    /** Serves the fixture file {@code name} at {@code url}. */
    public FakePageFetcher fixture(String url, String name) {
        pages.put(url, Fixtures.page(name, url));
        return this;
    }

    /** Serves {@code html} at {@code url}, parsed like a real page (relative links resolved). */
    public FakePageFetcher html(String url, String html) {
        pages.put(url, new tw.edu.nccu.beatgoogle.fetch.HtmlParser()
                .parse(url, url, 200, html.getBytes(java.nio.charset.StandardCharsets.UTF_8), "text/html"));
        return this;
    }

    /** Serves raw bytes (e.g. a Big5 page) at {@code url}. */
    public FakePageFetcher bytes(String url, byte[] body, String contentType) {
        pages.put(url, new tw.edu.nccu.beatgoogle.fetch.HtmlParser().parse(url, url, 200, body, contentType));
        return this;
    }

    public FakePageFetcher page(WebPage page) {
        pages.put(page.url(), page);
        return this;
    }

    @Override
    public synchronized WebPage fetch(String url, FetchOptions fetchOptions) {
        requested.add(url);
        options.add(fetchOptions);
        WebPage page = pages.get(url);
        return page != null ? page : new WebPage(url, url, 404, "", "", List.of(), "HTTP 404");
    }

    public synchronized List<String> requested() {
        return List.copyOf(requested);
    }

    public synchronized List<FetchOptions> options() {
        return List.copyOf(options);
    }
}
