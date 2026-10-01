package tw.edu.nccu.beatgoogle.fetch;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties.Crawl;
import tw.edu.nccu.beatgoogle.model.WebPage;

/**
 * Downloads pages politely with jsoup: obeys robots.txt, waits between requests to the
 * same host, sends a clear User-Agent, uses a timeout and caps the page size. Only HTML is
 * kept. Requests to different hosts can run at the same time from different threads.
 */
public class JsoupPageFetcher implements PageFetcher {

    /** Waits; replaced by a fake in tests. */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    /** The robots.txt rules of a host, or the network error that kept us from reading them. */
    private record Robots(RobotsRules rules, String error) {
    }

    static final String ROBOTS_AGENT = "BeatGoogleBot";
    /** The error of a page that robots.txt does not allow us to fetch. */
    public static final String BLOCKED = "blocked by robots.txt";
    static final String UNSUPPORTED = "unsupported URL";

    private static final Logger log = LoggerFactory.getLogger(JsoupPageFetcher.class);

    private final Crawl crawl;
    private final HtmlParser parser;
    private final LongSupplier clock;
    private final Sleeper sleeper;
    private final Map<String, Object> hostLocks = new ConcurrentHashMap<>();
    private final Map<String, Long> nextAllowed = new ConcurrentHashMap<>();
    private final Map<String, Robots> robots = new ConcurrentHashMap<>();

    /** A fetcher using the real clock. */
    public JsoupPageFetcher(Crawl crawl, HtmlParser parser) {
        this(crawl, parser, System::currentTimeMillis, Thread::sleep);
    }

    /** A fetcher with a replaceable clock and sleep (for tests). */
    public JsoupPageFetcher(Crawl crawl, HtmlParser parser, LongSupplier clock, Sleeper sleeper) {
        this.crawl = crawl;
        this.parser = parser;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    @Override
    public WebPage fetch(String url, FetchOptions options) {
        String normalized = UrlNormalizer.normalize(url);
        if (normalized == null) {
            return WebPage.failed(url, UNSUPPORTED);
        }
        URI uri = URI.create(normalized);
        String origin = uri.getScheme() + "://" + uri.getRawAuthority();
        if (crawl.respectRobots()) {
            Robots rules = robotsFor(origin, options);
            if (rules.error() != null) {
                return WebPage.failed(normalized, rules.error());
            }
            String pathAndQuery = uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            if (!rules.rules().isAllowed(pathAndQuery)) {
                return WebPage.failed(normalized, BLOCKED);
            }
        }
        return download(normalized, options);
    }

    private WebPage download(String url, FetchOptions options) {
        try {
            Connection.Response response = request(url, options);
            int status = response.statusCode();
            String finalUrl = response.url().toString();
            if (status >= 400) {
                return new WebPage(url, finalUrl, status, "", "", List.of(), "HTTP " + status);
            }
            String contentType = response.contentType();
            String mime = contentType == null ? "" : contentType.split(";")[0].strip().toLowerCase(Locale.ROOT);
            if (!mime.isEmpty() && !mime.equals("text/html") && !mime.equals("application/xhtml+xml")) {
                return new WebPage(url, finalUrl, status, "", "", List.of(), "non-HTML content: " + mime);
            }
            return parser.parse(url, finalUrl, status, response.bodyAsBytes(), contentType);
        } catch (IOException e) {
            return WebPage.failed(url, describe(e));
        }
    }

    /**
     * Reads robots.txt once per host (RFC 9309): 2xx → its rules, 4xx (missing) →
     * everything allowed, 5xx → nothing allowed, no answer → report the network error
     * (and try again on the next fetch, because network errors are often temporary).
     */
    private Robots robotsFor(String origin, FetchOptions options) {
        synchronized (lockFor(origin)) {
            Robots cached = robots.get(origin);
            if (cached != null) {
                return cached;
            }
            Robots result;
            try {
                Connection.Response response = request(origin + "/robots.txt", options);
                int status = response.statusCode();
                if (status >= 200 && status < 300) {
                    result = new Robots(RobotsRules.parse(response.body(), ROBOTS_AGENT), null);
                } else if (status >= 400 && status < 500) {
                    result = new Robots(RobotsRules.allowAll(), null);
                } else {
                    result = new Robots(RobotsRules.disallowAll(), null);
                }
            } catch (IOException e) {
                return new Robots(null, describe(e)); // not remembered: try again next time
            }
            robots.put(origin, result);
            return result;
        }
    }

    /** One HTTP GET, after waiting for this host's turn. */
    private Connection.Response request(String url, FetchOptions options) throws IOException {
        URI uri = URI.create(url);
        String origin = uri.getScheme() + "://" + uri.getRawAuthority();
        synchronized (lockFor(origin)) {
            waitForTurn(origin);
            try {
                log.info("GET {}", url);
                return Jsoup.connect(url)
                        .userAgent(crawl.userAgent())
                        .header("Accept-Language", options.acceptLanguage())
                        .timeout(crawl.timeoutMillis())
                        .maxBodySize(crawl.maxBytes())
                        .followRedirects(true)
                        .ignoreHttpErrors(true)
                        .ignoreContentType(true)
                        .execute();
            } finally {
                nextAllowed.put(origin, clock.getAsLong() + crawl.delayMillis());
            }
        }
    }

    private void waitForTurn(String origin) throws IOException {
        long wait = nextAllowed.getOrDefault(origin, 0L) - clock.getAsLong();
        if (wait > 0) {
            try {
                sleeper.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while waiting for " + origin, e);
            }
        }
    }

    private Object lockFor(String origin) {
        return hostLocks.computeIfAbsent(origin, k -> new Object());
    }

    private static String describe(IOException e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
    }
}
