package tw.edu.nccu.beatgoogle.rank;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.dsa.MinHeap;
import tw.edu.nccu.beatgoogle.fetch.FetchOptions;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.Link;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.model.WebTree;

/**
 * Stage 2: crawls one site with <b>best-first search</b> and builds its {@link WebTree}.
 *
 * <p>The links between pages form a graph that can have cycles (pages link back to the home
 * page). Discovered links wait in a <b>priority queue</b> (our {@link MinHeap}, ordered so the
 * most promising link comes out first; see {@link LinkPriority}). A {@code visited} hash set
 * makes sure every page is queued once, and the page that first linked to it becomes its
 * parent, which turns the graph into a tree. Links with the same priority come out in the
 * order they were found, so with no keyword hits the crawl is an ordinary breadth-first search.
 *
 * <p>Only pages on the same site are followed, at most {@code maxDepth} levels below the
 * start page and at most {@code maxPages} pages fetched. A second hash set holds the content
 * (title + text) of every page in the tree: the same page under another URL (e.g. another
 * tracking parameter) is skipped, so it is not scored twice.
 */
@Component
public class SiteCrawler {

    private static final String[] NOT_HTML = {
        ".pdf", ".jpg", ".jpeg", ".png", ".gif", ".svg", ".webp", ".ico", ".zip", ".rar", ".7z",
        ".gz", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".mp3", ".mp4", ".avi", ".mov",
        ".exe", ".dmg", ".iso", ".css", ".js", ".xml", ".json", ".rss",
    };

    /** A link waiting to be fetched. {@code order} breaks ties: first found, first fetched. */
    private record Candidate(String url, WebNode parent, double priority, long order) {
    }

    /** Highest priority first, then the order in which the links were found. */
    private static final Comparator<Candidate> MOST_PROMISING_FIRST = Comparator
            .comparingDouble(Candidate::priority).reversed()
            .thenComparingLong(Candidate::order);

    private final PageFetcher fetcher;
    private final LinkPriority linkPriority;
    private final int maxDepth;
    private final int maxPages;

    @Autowired
    public SiteCrawler(PageFetcher fetcher, LinkPriority linkPriority, BeatGoogleProperties properties) {
        this(fetcher, linkPriority, properties.crawl().maxDepth(), properties.crawl().maxPages());
    }

    public SiteCrawler(PageFetcher fetcher, LinkPriority linkPriority, int maxDepth, int maxPages) {
        this.fetcher = fetcher;
        this.linkPriority = linkPriority;
        this.maxDepth = maxDepth;
        this.maxPages = maxPages;
    }

    /** Crawls the site that starts at {@code startUrl}. A failed start page gives a one-node tree. */
    public WebTree crawl(String startUrl, List<Keyword> keywords, FetchOptions options) {
        String start = UrlNormalizer.normalize(startUrl);
        if (start == null) {
            return new WebTree(new WebNode(WebPage.failed(startUrl, "unsupported URL"), 0));
        }
        Crawl crawl = new Crawl(keywords);
        WebNode root = new WebNode(fetcher.fetch(start, options), 0);
        crawl.visit(root.getPage(), start, true);
        crawl.contents.add(content(root.getPage()));
        crawl.queueLinks(root);

        int fetched = 1;
        while (!crawl.frontier.isEmpty() && fetched < maxPages) {
            Candidate next = crawl.frontier.poll(); // the most promising link
            WebPage page = fetcher.fetch(next.url(), options);
            fetched++;
            crawl.visit(page, next.url(), false);
            if (page.isOk() && !crawl.contents.add(content(page))) {
                continue; // same content as a page already in the tree
            }
            WebNode child = new WebNode(page, next.parent().getDepth() + 1);
            next.parent().addChild(child);
            crawl.queueLinks(child);
        }
        return new WebTree(root);
    }

    /** The state of one crawl: frontier (heap), visited URLs, site hosts and page contents. */
    private final class Crawl {
        final List<Keyword> keywords;
        final MinHeap<Candidate> frontier = new MinHeap<>(MOST_PROMISING_FIRST);
        final Set<String> visited = new HashSet<>();
        final Set<String> siteHosts = new HashSet<>();
        final Set<String> contents = new HashSet<>();
        long order;

        Crawl(List<Keyword> keywords) {
            this.keywords = keywords;
        }

        /** Remembers the URL and, after a redirect, the final URL; the start page also defines the site. */
        void visit(WebPage page, String url, boolean isStart) {
            visited.add(url);
            String finalUrl = UrlNormalizer.normalize(page.finalUrl());
            if (finalUrl != null) {
                visited.add(finalUrl);
            }
            if (isStart) {
                siteHosts.add(siteHost(url));
                if (finalUrl != null) {
                    siteHosts.add(siteHost(finalUrl)); // e.g. example.com redirected to www.example.org
                }
            }
        }

        /** Puts the new same-site HTML links of {@code node} into the frontier, unless it is at the depth limit. */
        void queueLinks(WebNode node) {
            if (node.getDepth() >= maxDepth || !node.getPage().isOk()) {
                return;
            }
            for (Link link : node.getPage().links()) {
                String url = UrlNormalizer.normalize(link.url());
                if (url == null || visited.contains(url) || !siteHosts.contains(siteHost(url)) || !isHtml(url)) {
                    continue;
                }
                visited.add(url); // queued once, under the first page that links to it
                frontier.add(new Candidate(url, node, linkPriority.of(link, keywords), order++));
            }
        }
    }

    /** What makes two pages "the same page": their title and text. */
    private static String content(WebPage page) {
        return page.title() + "\n" + page.body();
    }

    /** The host without a leading {@code www.}, so www.a.tw and a.tw are the same site. */
    private static String siteHost(String url) {
        String host = UrlNormalizer.host(url);
        return host != null && host.startsWith("www.") ? host.substring(4) : host;
    }

    private static boolean isHtml(String url) {
        String path = url.replaceFirst("\\?.*$", "").toLowerCase(Locale.ROOT);
        for (String extension : NOT_HTML) {
            if (path.endsWith(extension)) {
                return false;
            }
        }
        return true;
    }
}
