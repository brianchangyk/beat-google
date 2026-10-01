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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.dsa.MergeSort;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.RankedSite;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebTree;

/**
 * Stage 2: crawls each site into a tree, scores every page with the Stage 1 scorer, combines
 * the scores with a post-order traversal ({@link SiteScoreMode}: best page + a share of the
 * rest, or the sum), and sorts the sites with merge sort (highest first, ties by URL, sites
 * whose start page failed last).
 */
@Component
public class SiteRanker {

    private static final int THREADS = 5;

    static final Comparator<RankedSite> ORDER = Comparator
            .comparing((RankedSite s) -> !s.tree().getRoot().getPage().isOk())
            .thenComparing(RankedSite::score, Comparator.reverseOrder())
            .thenComparing(RankedSite::rootUrl);

    private final SiteCrawler crawler;
    private final WordCounter counter;
    private final PageScorer scorer;
    private final SiteScoreMode defaultMode;
    private final double otherPagesWeight;

    @Autowired
    public SiteRanker(SiteCrawler crawler, WordCounter counter, PageScorer scorer, BeatGoogleProperties properties) {
        this(crawler, counter, scorer, properties.score().siteMode(), properties.score().otherPagesWeight());
    }

    public SiteRanker(SiteCrawler crawler, WordCounter counter, PageScorer scorer,
            SiteScoreMode defaultMode, double otherPagesWeight) {
        this.crawler = crawler;
        this.counter = counter;
        this.scorer = scorer;
        this.defaultMode = defaultMode;
        this.otherPagesWeight = otherPagesWeight;
    }

    /** The site score mode used when none is given. */
    public SiteScoreMode defaultMode() {
        return defaultMode;
    }

    /** Ranks sites with the default site score mode. */
    public List<RankedSite> rank(List<Keyword> keywords, List<String> startUrls, boolean refresh) {
        return rank(keywords, startUrls, refresh, defaultMode);
    }

    /** Ranks the sites starting at {@code startUrls}; the same site given twice is ranked once. */
    public List<RankedSite> rank(List<Keyword> keywords, List<String> startUrls, boolean refresh,
            SiteScoreMode mode) {
        FetchOptions options = FetchOptions.forKeywords(keywords, refresh);
        Map<String, String> unique = new LinkedHashMap<>(); // normalized -> as given
        for (String url : startUrls) {
            String normalized = UrlNormalizer.normalize(url);
            unique.putIfAbsent(normalized != null ? normalized : url, url.strip());
        }

        List<RankedSite> unsorted = new ArrayList<>();
        Map<String, WebTree> trees = crawlAll(unique.keySet(), keywords, options);
        for (Map.Entry<String, String> entry : unique.entrySet()) {
            WebTree tree = trees.get(entry.getKey());
            score(tree, keywords);
            double score = tree.siteScore(mode, otherPagesWeight);
            unsorted.add(new RankedSite(0, entry.getValue(), score, tree.size(), tree, null));
        }

        List<RankedSite> sorted = MergeSort.sort(unsorted, ORDER);
        List<RankedSite> ranked = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            RankedSite s = sorted.get(i);
            ranked.add(new RankedSite(i + 1, s.rootUrl(), s.score(), s.pages(), s.tree(), null));
        }
        return ranked;
    }

    /** Counts and scores every page, then combines the scores up the tree (post-order). */
    private void score(WebTree tree, List<Keyword> keywords) {
        for (WebNode node : tree.preOrder()) {
            Map<String, KeywordCount> counts = counter.count(node.getPage(), keywords);
            node.setCounts(counts);
            node.setOwnScore(node.getPage().isOk() ? scorer.score(counts, keywords) : 0.0);
        }
        tree.computeScores();
    }

    /** Crawls several sites at the same time (pages of one site are still fetched one by one). */
    private Map<String, WebTree> crawlAll(Iterable<String> urls, List<Keyword> keywords, FetchOptions options) {
        Map<String, Future<WebTree>> futures = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (String url : urls) {
                futures.put(url, pool.submit(() -> crawler.crawl(url, keywords, options)));
            }
            Map<String, WebTree> trees = new LinkedHashMap<>();
            for (Map.Entry<String, Future<WebTree>> entry : futures.entrySet()) {
                trees.put(entry.getKey(), entry.getValue().get());
            }
            return trees;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while crawling", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("crawl failed unexpectedly", e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }
}
