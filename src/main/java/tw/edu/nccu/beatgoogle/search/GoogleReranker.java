package tw.edu.nccu.beatgoogle.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import tw.edu.nccu.beatgoogle.dsa.MergeSort;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.model.WebTree;
import tw.edu.nccu.beatgoogle.rank.LinkPriority;
import tw.edu.nccu.beatgoogle.rank.PageScorer;
import tw.edu.nccu.beatgoogle.rank.SiteCrawler;
import tw.edu.nccu.beatgoogle.rank.TreeScorer;

/**
 * Stage 3: gets Google's results and ranks them together with the pages they lead to.
 *
 * <ol>
 *   <li>Search (through the cache and the budget) → Google's results.</li>
 *   <li>For each result, a small tree: the result page plus its best few same-site links
 *       (best-first with the heap, one level deep). If a result page cannot be read (blocked,
 *       or no text at all), Google's title and snippet are scored instead.</li>
 *   <li>All pages of all trees go into one list; a page that appears in several trees (e.g.
 *       a site's homepage) is listed once (hash map by normalized URL).</li>
 *   <li>Each page: {@code score = own score × keyword coverage}, so a page with only some of
 *       the keywords cannot win. Google's results are always listed; found pages only if
 *       their score is above 0.</li>
 *   <li>Merge sort: highest score first; ties: Google's results first, in Google's order.</li>
 *   <li>At most {@code maxPerSite} pages per site come first; a site's further pages move
 *       below all other sites' pages (not removed), so one site cannot fill the top.</li>
 * </ol>
 */
public class GoogleReranker {

    private static final int THREADS = 5;
    static final String EMPTY_PAGE = "empty page (JavaScript-only or blocked)";

    private static final Comparator<RerankedResult> ORDER = Comparator
            .comparingDouble(RerankedResult::score).reversed()
            .thenComparing(r -> r.googleRank() == null)                         // Google results first
            .thenComparingInt(r -> r.googleRank() == null ? Integer.MAX_VALUE : r.googleRank())
            .thenComparing(RerankedResult::url);

    /** A page while the list is being built. */
    private static final class Entry {
        final String url;
        String title;
        Map<String, KeywordCount> counts;
        double ownScore;
        Integer googleRank;
        String snippet = "";
        String fetchError;
        final TreeSet<Integer> foundVia = new TreeSet<>();

        Entry(String url) {
            this.url = url;
        }
    }

    private final SearchService search;
    private final SiteCrawler crawler;
    private final TreeScorer scorer;
    private final int maxPerSite;

    /**
     * @param subPages   how many same-site pages are fetched below each Google result
     * @param maxPerSite how many pages of one site may come before other sites' pages (0 = no limit)
     */
    public GoogleReranker(SearchService search, PageFetcher fetcher, LinkPriority linkPriority,
            TreeScorer scorer, int subPages, int maxPerSite) {
        this.search = search;
        this.crawler = new SiteCrawler(fetcher, linkPriority, 1, subPages + 1);
        this.scorer = scorer;
        this.maxPerSite = maxPerSite;
    }

    /**
     * Searches and ranks.
     *
     * @param query   the query as the user typed it (sent to Google unchanged)
     * @param refresh download the pages again instead of using the page cache (the search itself
     *                always comes from the cache when possible, to save the quota)
     */
    public RerankOutcome rerank(List<Keyword> keywords, String query, Purpose purpose, boolean refresh) {
        SearchOutcome outcome = search.search(keywords, query, purpose);
        Map<String, List<SearchHit>> results = groupByUrl(outcome.hits());
        Map<String, WebTree> trees = crawlAll(results, keywords, FetchOptions.forKeywords(keywords, refresh));

        Map<String, Entry> pages = new LinkedHashMap<>();
        // pass 1: Google's results (so a result that is also another result's sub-page keeps its rank)
        for (Map.Entry<String, List<SearchHit>> result : results.entrySet()) {
            SearchHit hit = result.getValue().get(0);
            WebTree tree = trees.get(result.getKey());
            String error = unusable(tree.getRoot().getPage());
            if (error != null) {
                tree = snippetTree(hit);
                trees.put(result.getKey(), tree);
            }
            scorer.scorePages(tree, keywords);
            WebNode root = tree.getRoot();
            Entry entry = pages.computeIfAbsent(result.getKey(), Entry::new);
            entry.title = error != null || root.getPage().title().isBlank() ? hit.title() : root.getPage().title();
            entry.counts = root.getCounts();
            entry.ownScore = root.getOwnScore();
            entry.googleRank = hit.rank();
            entry.snippet = hit.snippet();
            entry.fetchError = error;
            result.getValue().forEach(h -> entry.foundVia.add(h.rank()));
        }
        // pass 2: the pages found through them
        for (Map.Entry<String, List<SearchHit>> result : results.entrySet()) {
            int via = result.getValue().get(0).rank();
            for (WebNode node : trees.get(result.getKey()).preOrder()) {
                String url = UrlNormalizer.normalize(node.getPage().url());
                if (node.getDepth() == 0 || url == null || unusable(node.getPage()) != null) {
                    continue;
                }
                Entry entry = pages.computeIfAbsent(url, Entry::new);
                entry.foundVia.add(via);
                if (entry.counts == null) {
                    entry.title = node.getPage().title();
                    entry.counts = node.getCounts();
                    entry.ownScore = node.getOwnScore();
                }
            }
        }

        List<RerankedResult> unsorted = new ArrayList<>();
        for (Entry e : pages.values()) {
            double coverage = PageScorer.coverage(e.counts, keywords);
            double score = e.ownScore * coverage;
            if (e.googleRank != null || score > 0) {
                unsorted.add(new RerankedResult(0, e.url, e.title, score, e.ownScore, coverage, e.counts,
                        e.googleRank, List.copyOf(e.foundVia), e.snippet, e.fetchError));
            }
        }
        List<RerankedResult> sorted = limitPerSite(MergeSort.sort(unsorted, ORDER));
        List<RerankedResult> ranked = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            RerankedResult r = sorted.get(i);
            ranked.add(new RerankedResult(i + 1, r.url(), r.title(), r.score(), r.ownScore(), r.coverage(),
                    r.counts(), r.googleRank(), r.foundVia(), r.snippet(), r.fetchError()));
        }
        return new RerankOutcome(outcome, results.size(), ranked);
    }

    /**
     * Keeps the score order, but each site's pages after the first {@code maxPerSite} move to
     * the end (still in score order). Sites are counted by host without {@code www.}.
     */
    private List<RerankedResult> limitPerSite(List<RerankedResult> sorted) {
        if (maxPerSite <= 0) {
            return sorted;
        }
        Map<String, Integer> perSite = new HashMap<>();
        List<RerankedResult> first = new ArrayList<>();
        List<RerankedResult> later = new ArrayList<>();
        for (RerankedResult result : sorted) {
            String site = site(result.url());
            int count = perSite.merge(site, 1, Integer::sum);
            (count <= maxPerSite ? first : later).add(result);
        }
        first.addAll(later);
        return first;
    }

    private static String site(String url) {
        String host = UrlNormalizer.host(url);
        if (host == null) {
            return url;
        }
        return host.startsWith("www.") ? host.substring(4) : host;
    }

    /** Google's hits grouped by normalized URL (Google sometimes lists a page twice); Google's order. */
    private static Map<String, List<SearchHit>> groupByUrl(List<SearchHit> hits) {
        Map<String, List<SearchHit>> groups = new LinkedHashMap<>();
        for (SearchHit hit : hits) {
            String url = UrlNormalizer.normalize(hit.url());
            if (url != null) {
                groups.computeIfAbsent(url, k -> new ArrayList<>()).add(hit);
            }
        }
        return groups;
    }

    /** Why a page cannot be scored (failed, or no text at all), or {@code null} if it can. */
    private static String unusable(WebPage page) {
        if (page.error() != null) {
            return page.error();
        }
        if (page.title().isBlank() && page.body().isBlank()) {
            return EMPTY_PAGE;
        }
        return null;
    }

    /** A one-node tree holding Google's title and snippet in place of the page. */
    private static WebTree snippetTree(SearchHit hit) {
        return new WebTree(new WebNode(new WebPage(hit.url(), hit.url(), 0, hit.title(), hit.snippet(), List.of(), null), 0));
    }

    private Map<String, WebTree> crawlAll(Map<String, List<SearchHit>> results, List<Keyword> keywords,
            FetchOptions options) {
        Map<String, Future<WebTree>> futures = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (String url : results.keySet()) {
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
