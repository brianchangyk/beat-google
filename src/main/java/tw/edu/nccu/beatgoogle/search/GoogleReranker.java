package tw.edu.nccu.beatgoogle.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import tw.edu.nccu.beatgoogle.dsa.MergeSort;
import tw.edu.nccu.beatgoogle.expand.KeywordExpander;
import tw.edu.nccu.beatgoogle.expand.RelatedTerm;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.model.WebTree;
import tw.edu.nccu.beatgoogle.rank.LinkPriority;
import tw.edu.nccu.beatgoogle.rank.PageScorer;
import tw.edu.nccu.beatgoogle.rank.SiteCrawler;
import tw.edu.nccu.beatgoogle.rank.TreeScorer;
import tw.edu.nccu.beatgoogle.rank.TreeScorer.PageScore;
import tw.edu.nccu.beatgoogle.rank.WordCounter;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * Stage 3 (+ Stage 4): gets Google's results and ranks them together with the pages they lead to.
 *
 * <ol>
 *   <li>Search (through the cache and the budget) → Google's results.</li>
 *   <li>For each result, a small tree: the result page plus its best few same-site links
 *       (best-first with the heap, one level deep). If a result page cannot be read (blocked,
 *       no text at all, or not loaded within the time limit), Google's title and snippet are
 *       scored instead.</li>
 *   <li>All pages of all trees go into one list; a page that appears in several trees (e.g.
 *       a site's homepage) is listed once (hash map by normalized URL).</li>
 *   <li>Each page: {@code score = own score × keyword coverage}, so a page with only some of
 *       the keywords cannot win. Search results are always listed; found pages only if their
 *       score is above 0.</li>
 *   <li>Merge sort: highest score first; ties: Google's results first, in Google's order.</li>
 *   <li>At most {@code maxPerSite} pages per site come first, and a site's Google result is
 *       always one of them; a site's further pages move below all other sites' pages (not
 *       removed), so one site cannot fill the top.</li>
 *   <li>Stage 4 ({@code expand}): learn related terms from the top 5 readable pages, one per
 *       site ({@link KeywordExpander}), score again with them at weight 0.5 (coverage still counts
 *       only the typed keywords), and sort again. With {@code extraSearch}, Google is asked once
 *       more with the typed query + the top 2 related terms; its new pages join the list.</li>
 * </ol>
 */
public class GoogleReranker {

    private static final int THREADS = 5;
    private static final int EXPANSION_PAGES = 5;
    private static final int RELATED_TERMS = 5;
    private static final int EXTRA_SEARCH_TERMS = 2;
    static final String EMPTY_PAGE = "empty page (JavaScript-only or blocked)";
    static final String TOO_SLOW = "too slow (search time limit)";

    private static final Comparator<RerankedResult> ORDER = Comparator
            .comparing(RerankedResult::jobMatch, Comparator.reverseOrder())     // company job pages first
            .thenComparingInt(GoogleReranker::googleOrderInJobGroup)            // there: Google's results in its order
            .thenComparing(Comparator.comparingDouble(RerankedResult::score).reversed())
            .thenComparing(r -> r.googleRank() == null)                         // Google results first
            .thenComparingInt(r -> r.googleRank() == null ? Integer.MAX_VALUE : r.googleRank())
            .thenComparingInt(r -> r.extraRank() == null ? Integer.MAX_VALUE : r.extraRank())
            .thenComparing(RerankedResult::url);

    /** A page while the list is being built. */
    private static final class Entry {
        final String url;
        WebPage page;        // what is scored: the fetched page, or Google's title + snippet
        String title;
        Integer googleRank;
        Integer extraRank;
        String snippet = "";
        String fetchError;
        final TreeSet<Integer> foundVia = new TreeSet<>();

        Entry(String url) {
            this.url = url;
        }
    }

    private final SearchService search;
    private final PageFetcher fetcher;
    private final SiteCrawler crawler;
    private final TreeScorer scorer;
    private final KeywordExpander expander;
    private final JobPageDetector jobDetector;
    private final int maxPerSite;
    private final java.time.Duration timeLimit;

    /**
     * @param subPages   how many same-site pages are fetched below each Google result
     * @param maxPerSite how many pages of one site may come before other sites' pages (0 = no limit)
     * @param timeLimit  how long the page downloads of one search may take; pages not loaded by
     *                   then are scored from Google's title + snippet
     */
    public GoogleReranker(SearchService search, PageFetcher fetcher, LinkPriority linkPriority,
            TreeScorer scorer, KeywordExpander expander, int subPages, int maxPerSite, java.time.Duration timeLimit) {
        this(search, fetcher, linkPriority, scorer, expander, defaultJobDetector(), subPages, maxPerSite, timeLimit);
    }

    /**
     * Full constructor with an explicit {@link JobPageDetector} for pinning company job pages.
     */
    public GoogleReranker(SearchService search, PageFetcher fetcher, LinkPriority linkPriority,
            TreeScorer scorer, KeywordExpander expander, JobPageDetector jobDetector, int subPages, int maxPerSite,
            java.time.Duration timeLimit) {
        this.search = search;
        this.fetcher = fetcher;
        this.crawler = new SiteCrawler(fetcher, linkPriority, 1, subPages + 1);
        this.scorer = scorer;
        this.expander = expander;
        this.jobDetector = jobDetector;
        this.maxPerSite = maxPerSite;
        this.timeLimit = timeLimit;
    }

    private static JobPageDetector defaultJobDetector() {
        TextNormalizer normalizer = new TextNormalizer();
        return new JobPageDetector(new WordCounter(normalizer), normalizer);
    }

    /** Stage 3: search and rank, without expansion. */
    public RerankOutcome rerank(List<Keyword> keywords, String query, Purpose purpose, boolean refresh) {
        return rerank(keywords, query, purpose, refresh, false, false, null);
    }

    /**
     * Searches and ranks (without specifying a site topic to exclude from company detection).
     */
    public RerankOutcome rerank(List<Keyword> keywords, String query, Purpose purpose, boolean refresh,
            boolean expand, boolean extraSearch) {
        return rerank(keywords, query, purpose, refresh, expand, extraSearch, null);
    }

    /**
     * Searches and ranks.
     *
     * @param query       the query as the user typed it (sent to Google unchanged)
     * @param refresh     download the pages again instead of using the page cache (searches
     *                    always come from the cache when possible, to save the quota)
     * @param expand      Stage 4: learn related terms and rank again with them
     * @param extraSearch Stage 4: also search once more with the top related terms (implies {@code expand})
     * @param topic       the site's topic keyword (excluded when checking company-name job priority), or {@code null}
     */
    public RerankOutcome rerank(List<Keyword> keywords, String query, Purpose purpose, boolean refresh,
            boolean expand, boolean extraSearch, Keyword topic) {
        FetchOptions options = FetchOptions.forKeywords(keywords, refresh);
        SearchOutcome outcome = search.search(keywords, query, purpose);
        Map<String, List<SearchHit>> results = groupByUrl(outcome.hits());
        long deadline = System.nanoTime() + timeLimit.toNanos();
        List<Keyword> crawlKeywords = typedKeywords(keywords, topic);
        Map<String, Entry> pages = collectPages(results, crawlAll(results, crawlKeywords, options, deadline));

        List<RerankedResult> before = rank(pages, keywords, keywords, Map.of(), topic);
        if (!expand && !extraSearch) {
            return new RerankOutcome(outcome, results.size(), before, List.of(), null);
        }

        // the best readable pages, one per site: a site's repeated menus must not count as "several pages"
        List<WebPage> topPages = new ArrayList<>();
        java.util.Set<String> sites = new java.util.HashSet<>();
        for (RerankedResult r : before) {
            if (topPages.size() < EXPANSION_PAGES && r.fetchError() == null && sites.add(site(r.url()))) {
                topPages.add(pages.get(UrlNormalizer.normalize(r.url())).page);
            }
        }
        List<RelatedTerm> related = expander.expandPages(topPages, keywords, RELATED_TERMS);
        String extraQuery = null;
        if (extraSearch && !related.isEmpty()) {
            extraQuery = addExtraSearch(pages, keywords, query, related, purpose, options, deadline);
        }

        Map<String, Integer> rankBefore = new HashMap<>();
        before.forEach(r -> rankBefore.put(r.url(), r.rank()));
        List<RerankedResult> after = rank(pages, KeywordExpander.withRelated(keywords, related), keywords, rankBefore, topic);
        return new RerankOutcome(outcome, results.size(), after, related, extraQuery);
    }

    /** All pages of all trees, each once: Google's results first, then the pages found through them. */
    private Map<String, Entry> collectPages(Map<String, List<SearchHit>> results, Map<String, WebTree> trees) {
        Map<String, Entry> pages = new LinkedHashMap<>();
        // pass 1: Google's results (so a result that is also another result's sub-page keeps its rank)
        for (Map.Entry<String, List<SearchHit>> result : results.entrySet()) {
            SearchHit hit = result.getValue().get(0);
            WebTree tree = trees.get(result.getKey());
            if (tree == null) { // not loaded within the time limit
                tree = new WebTree(new WebNode(WebPage.failed(result.getKey(), TOO_SLOW), 0));
                trees.put(result.getKey(), tree);
            }
            WebPage page = tree.getRoot().getPage();
            Entry entry = pages.computeIfAbsent(result.getKey(), Entry::new);
            entry.fetchError = unusable(page);
            entry.page = entry.fetchError != null ? snippetPage(hit) : page;
            entry.title = entry.fetchError != null || page.title().isBlank() ? hit.title() : page.title();
            entry.googleRank = hit.rank();
            entry.snippet = hit.snippet();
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
                if (entry.page == null) {
                    entry.page = node.getPage();
                    entry.title = node.getPage().title();
                }
            }
        }
        return pages;
    }

    /** Stage 4 extra search: adds its results to {@code pages}; returns the query that was sent. */
    private String addExtraSearch(Map<String, Entry> pages, List<Keyword> keywords, String query,
            List<RelatedTerm> related, Purpose purpose, FetchOptions options, long deadline) {
        List<Keyword> extraKeywords = new ArrayList<>(keywords);
        StringBuilder extraQuery = new StringBuilder(query == null ? "" : query.strip());
        for (RelatedTerm term : related.subList(0, Math.min(EXTRA_SEARCH_TERMS, related.size()))) {
            extraKeywords.add(new Keyword(term.term()));
            extraQuery.append(' ').append(term.term());
        }
        SearchOutcome extra = search.search(extraKeywords, extraQuery.toString(), purpose);
        Map<String, List<SearchHit>> hits = groupByUrl(extra.hits());
        Map<String, Callable<WebPage>> toFetch = new LinkedHashMap<>();
        for (String url : hits.keySet()) {
            if (!pages.containsKey(url)) {
                toFetch.put(url, () -> fetcher.fetch(url, options)); // new pages only, no sub-pages
            }
        }
        Map<String, WebPage> fetched = runAll(toFetch, deadline + timeLimit.toNanos() / 2);
        for (Map.Entry<String, List<SearchHit>> result : hits.entrySet()) {
            SearchHit hit = result.getValue().get(0);
            Entry entry = pages.get(result.getKey());
            if (entry == null) {
                WebPage page = fetched.get(result.getKey());
                if (page == null) {
                    page = WebPage.failed(result.getKey(), TOO_SLOW);
                }
                entry = new Entry(result.getKey());
                entry.fetchError = unusable(page);
                entry.page = entry.fetchError != null ? snippetPage(hit) : page;
                entry.title = entry.fetchError != null || page.title().isBlank() ? hit.title() : page.title();
                entry.snippet = hit.snippet();
                pages.put(result.getKey(), entry);
            }
            if (entry.extraRank == null) {
                entry.extraRank = hit.rank();
            }
        }
        return extraQuery.toString();
    }

    /**
     * Scores every page with {@code scoring} (coverage only with the typed {@code keywords}),
     * sorts with merge sort (company job pages first, then score) and the per-site rule within
     * each tier, and numbers the list.
     */
    private List<RerankedResult> rank(Map<String, Entry> pages, List<Keyword> scoring, List<Keyword> keywords,
            Map<String, Integer> rankBefore, Keyword topic) {
        List<Keyword> typed = typedKeywords(keywords, topic);
        List<RerankedResult> unsorted = new ArrayList<>();
        for (Entry e : pages.values()) {
            PageScore page = scorer.scorePage(e.page, scoring);
            double coverage = PageScorer.coverage(page.counts(), keywords);
            // The auto-added site topic (e.g. 職涯) alone must never score above 0 without any typed keyword.
            double typedCoverage = PageScorer.coverage(page.counts(), typed);
            double score = typedCoverage == 0 ? 0.0 : page.ownScore() * coverage;
            boolean jobMatch = jobDetector.matches(e.url, e.title, e.page, e.fetchError != null, keywords, topic);
            if (e.googleRank != null || e.extraRank != null || score > 0 || jobMatch) {
                unsorted.add(new RerankedResult(0, e.url, e.title, score, page.ownScore(), coverage, page.counts(),
                        e.googleRank, List.copyOf(e.foundVia), e.snippet, e.fetchError, null, e.extraRank, jobMatch));
            }
        }
        List<RerankedResult> sorted = limitPerSiteByTier(MergeSort.sort(unsorted, ORDER));
        List<RerankedResult> ranked = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            RerankedResult r = sorted.get(i);
            ranked.add(new RerankedResult(i + 1, r.url(), r.title(), r.score(), r.ownScore(), r.coverage(),
                    r.counts(), r.googleRank(), r.foundVia(), r.snippet(), r.fetchError(),
                    rankBefore.get(r.url()), r.extraRank(), r.jobMatch()));
        }
        return ranked;
    }

    /**
     * Inside the job group, Google's own results keep Google's order (Google finds a company's own
     * recruiting site well, while keyword counts favour job boards that repeat the name); other pages
     * get {@link Integer#MAX_VALUE} and are then ordered by score.
     */
    private static int googleOrderInJobGroup(RerankedResult r) {
        return r.jobMatch() && r.googleRank() != null ? r.googleRank() : Integer.MAX_VALUE;
    }

    /** Returns the user's typed keywords (without the auto-added topic); falls back to {@code keywords} if empty. */
    private static List<Keyword> typedKeywords(List<Keyword> keywords, Keyword topic) {
        if (topic == null) {
            return keywords;
        }
        List<Keyword> typed = new ArrayList<>();
        for (Keyword k : keywords) {
            if (!k.text().equals(topic.text())) {
                typed.add(k);
            }
        }
        return typed.isEmpty() ? keywords : typed;
    }

    /**
     * Applies {@link #limitPerSite} inside the job-match tier and the regular tier separately, so
     * all matched job pages stay above non-job pages while each tier still limits one site's share.
     */
    private List<RerankedResult> limitPerSiteByTier(List<RerankedResult> sorted) {
        if (maxPerSite <= 0) {
            return sorted;
        }
        List<RerankedResult> jobs = new ArrayList<>();
        List<RerankedResult> others = new ArrayList<>();
        for (RerankedResult r : sorted) {
            (r.jobMatch() ? jobs : others).add(r);
        }
        if (jobs.isEmpty()) {
            return limitPerSite(others);
        }
        List<RerankedResult> combined = new ArrayList<>(limitPerSite(jobs));
        combined.addAll(limitPerSite(others));
        return combined;
    }

    /**
     * Keeps the score order, but each site may have only {@code maxPerSite} pages before the
     * other sites' pages; its further pages move to the end (still in score order). Which pages
     * keep a site's places: its best search result (a page Google returned), if it has one, and
     * then its best other pages. So a site's found sub-pages can never push down the page Google
     * actually listed. Sites are counted by host without {@code www.}.
     */
    private List<RerankedResult> limitPerSite(List<RerankedResult> sorted) {
        if (maxPerSite <= 0) {
            return sorted;
        }
        Map<String, List<RerankedResult>> bySite = new LinkedHashMap<>();
        for (RerankedResult result : sorted) {
            bySite.computeIfAbsent(site(result.url()), k -> new ArrayList<>()).add(result); // each in score order
        }
        java.util.Set<RerankedResult> keep = new java.util.HashSet<>();
        for (List<RerankedResult> pagesOfSite : bySite.values()) {
            pagesOfSite.stream().filter(GoogleReranker::isSearchResult).findFirst().ifPresent(keep::add);
            for (RerankedResult result : pagesOfSite) {
                if (keep.stream().filter(k -> site(k.url()).equals(site(result.url()))).count() >= maxPerSite) {
                    break;
                }
                keep.add(result);
            }
        }
        List<RerankedResult> first = new ArrayList<>();
        List<RerankedResult> later = new ArrayList<>();
        for (RerankedResult result : sorted) {
            (keep.contains(result) ? first : later).add(result);
        }
        first.addAll(later);
        return first;
    }

    /** A page the search engine returned (Google's results, or the extra search's). */
    private static boolean isSearchResult(RerankedResult result) {
        return result.googleRank() != null || result.extraRank() != null;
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

    /** Google's title and snippet in place of a page we could not read. */
    private static WebPage snippetPage(SearchHit hit) {
        return new WebPage(hit.url(), hit.url(), 0, hit.title(), hit.snippet(), List.of(), null);
    }

    private Map<String, WebTree> crawlAll(Map<String, List<SearchHit>> results, List<Keyword> keywords,
            FetchOptions options, long deadline) {
        Map<String, Callable<WebTree>> tasks = new LinkedHashMap<>();
        for (String url : results.keySet()) {
            tasks.put(url, () -> crawler.crawl(url, keywords, options));
        }
        return runAll(tasks, deadline);
    }

    /**
     * Runs the tasks on {@value #THREADS} threads and returns their results by key, in order.
     * A task not finished by {@code deadline} ({@link System#nanoTime()}) is left out (and stopped).
     */
    private static <T> Map<String, T> runAll(Map<String, Callable<T>> tasks, long deadline) {
        Map<String, Future<T>> futures = new LinkedHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            tasks.forEach((key, task) -> futures.put(key, pool.submit(task)));
            Map<String, T> done = new LinkedHashMap<>();
            for (Map.Entry<String, Future<T>> entry : futures.entrySet()) {
                try {
                    long wait = Math.max(0, deadline - System.nanoTime());
                    done.put(entry.getKey(), entry.getValue().get(wait, java.util.concurrent.TimeUnit.NANOSECONDS));
                } catch (java.util.concurrent.TimeoutException tooSlow) {
                    entry.getValue().cancel(true);
                }
            }
            return done;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while fetching", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("fetch failed unexpectedly", e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }
}
