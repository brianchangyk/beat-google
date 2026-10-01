package tw.edu.nccu.beatgoogle.rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.dsa.MergeSort;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.RankedPage;
import tw.edu.nccu.beatgoogle.model.WebPage;

/**
 * Stage 1: fetches each URL, counts the keywords, scores the page and sorts the pages with
 * merge sort (highest score first, ties by URL, failed pages last).
 */
@Component
public class PageRanker {

    private static final int THREADS = 5;
    private static final String UNSUPPORTED = "unsupported URL";

    /** Highest score first; equal scores by URL; pages with an error last. */
    static final Comparator<RankedPage> ORDER = Comparator
            .comparing((RankedPage p) -> p.error() != null)
            .thenComparing(RankedPage::score, Comparator.reverseOrder())
            .thenComparing(RankedPage::url);

    private final PageFetcher fetcher;
    private final WordCounter counter;
    private final PageScorer scorer;

    public PageRanker(PageFetcher fetcher, WordCounter counter, PageScorer scorer) {
        this.fetcher = fetcher;
        this.counter = counter;
        this.scorer = scorer;
    }

    /**
     * Ranks {@code urls} for {@code keywords}. URLs that are the same page (after
     * normalization) are ranked once, under the first spelling.
     */
    public List<RankedPage> rank(List<Keyword> keywords, List<String> urls, boolean refresh) {
        FetchOptions options = FetchOptions.forKeywords(keywords, refresh);
        Map<String, String> unique = new LinkedHashMap<>(); // normalized -> as given
        for (String url : urls) {
            String normalized = UrlNormalizer.normalize(url);
            unique.putIfAbsent(normalized != null ? normalized : "invalid:" + url, url.strip());
        }

        List<RankedPage> unsorted = new ArrayList<>();
        Map<String, WebPage> pages = fetchAll(unique.keySet(), options);
        for (Map.Entry<String, String> entry : unique.entrySet()) {
            WebPage page = pages.get(entry.getKey());
            Map<String, KeywordCount> counts = counter.count(page, keywords);
            double score = page.isOk() ? scorer.score(counts, keywords) : 0.0;
            unsorted.add(new RankedPage(0, entry.getValue(), page.title(), score, counts, page.error(), null));
        }

        List<RankedPage> sorted = MergeSort.sort(unsorted, ORDER);
        List<RankedPage> ranked = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            RankedPage p = sorted.get(i);
            ranked.add(new RankedPage(i + 1, p.url(), p.title(), p.score(), p.counts(), p.error(), null));
        }
        return ranked;
    }

    /** Fetches pages in parallel (different hosts at the same time; the fetcher spaces same-host requests). */
    private Map<String, WebPage> fetchAll(Iterable<String> keys, FetchOptions options) {
        Map<String, Future<WebPage>> futures = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (String key : keys) {
                futures.put(key, key.startsWith("invalid:")
                        ? java.util.concurrent.CompletableFuture.completedFuture(
                                WebPage.failed(key.substring("invalid:".length()), UNSUPPORTED))
                        : pool.submit(() -> fetcher.fetch(key, options)));
            }
            Map<String, WebPage> pages = new LinkedHashMap<>();
            for (Map.Entry<String, Future<WebPage>> entry : futures.entrySet()) {
                pages.put(entry.getKey(), entry.getValue().get());
            }
            return pages;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while fetching pages", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("page fetch failed unexpectedly", e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }
}
