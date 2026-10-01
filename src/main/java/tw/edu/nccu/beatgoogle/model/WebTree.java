package tw.edu.nccu.beatgoogle.model;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * A site as a tree of pages. The root is the site's start page; a page's children are the
 * pages it was the first to link to (see {@code rank.SiteCrawler}).
 *
 * <ul>
 *   <li>{@link #computeScores()} uses a <b>post-order</b> traversal: a node's total is its own
 *       score plus its children's totals, and its best is the highest own score below it, so
 *       children must be finished first.</li>
 *   <li>{@link #print()} uses a <b>pre-order</b> traversal: a page is printed before the pages
 *       below it, indented by depth.</li>
 * </ul>
 */
public class WebTree {

    private final WebNode root;

    /** Creates a tree with the site's start page as its root. */
    public WebTree(WebNode root) {
        this.root = Objects.requireNonNull(root, "root");
    }

    public WebNode getRoot() {
        return root;
    }

    /**
     * Post-order traversal: {@code nodeScore = ownScore + Σ children's nodeScore} and
     * {@code bestScore = max(ownScore, children's bestScore)}.
     *
     * @return the root's node score (all pages added up)
     */
    public double computeScores() {
        computeScores(root);
        return root.getNodeScore();
    }

    private static void computeScores(WebNode node) {
        double total = node.getOwnScore();
        double best = node.getOwnScore();
        for (WebNode child : node.getChildren()) {
            computeScores(child);                        // children first
            total += child.getNodeScore();
            best = Math.max(best, child.getBestScore());
        }
        node.setNodeScore(total);                        // then the node itself
        node.setBestScore(best);
    }

    /**
     * The site score, after {@link #computeScores()}.
     * <ul>
     *   <li>{@code SUM}: all pages added up.</li>
     *   <li>{@code BEST}: {@code best page + otherPagesWeight × (all pages − best page)}, so one
     *       excellent page beats many so-so pages, and the other pages break ties.</li>
     * </ul>
     */
    public double siteScore(SiteScoreMode mode, double otherPagesWeight) {
        double all = root.getNodeScore();
        double best = root.getBestScore();
        return mode == SiteScoreMode.SUM ? all : best + otherPagesWeight * (all - best);
    }

    /** All nodes, each parent before its children (root, first subtree, second subtree, ...). */
    public List<WebNode> preOrder() {
        List<WebNode> out = new ArrayList<>();
        preOrder(root, out);
        return out;
    }

    private static void preOrder(WebNode node, List<WebNode> out) {
        out.add(node);
        for (WebNode child : node.getChildren()) {
            preOrder(child, out);
        }
    }

    /** All nodes, each parent after its children (the order {@link #computeScores()} finishes them). */
    public List<WebNode> postOrder() {
        List<WebNode> out = new ArrayList<>();
        postOrder(root, out);
        return out;
    }

    private static void postOrder(WebNode node, List<WebNode> out) {
        for (WebNode child : node.getChildren()) {
            postOrder(child, out);
        }
        out.add(node);
    }

    /** Number of pages in the tree. */
    public int size() {
        return preOrder().size();
    }

    /**
     * The tree as text (pre-order), two spaces of indent per level:
     * <pre>
     * https://a.tw/  ai:2 代理:0  (own 2.0, total 6.0)
     *   /a  ai:3 代理:0  (own 3.0, total 4.0)
     * </pre>
     */
    public String print() {
        List<String> lines = new ArrayList<>();
        for (WebNode node : preOrder()) {
            lines.add("  ".repeat(node.getDepth()) + label(node) + "  " + details(node));
        }
        return String.join("\n", lines);
    }

    private String label(WebNode node) {
        String url = node.getPage().url();
        if (node == root) {
            return url;
        }
        try {
            URI uri = URI.create(url);
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    private static String details(WebNode node) {
        if (!node.getPage().isOk()) {
            return "[" + node.getPage().error() + "]";
        }
        List<String> counts = new ArrayList<>();
        for (Map.Entry<String, KeywordCount> entry : node.getCounts().entrySet()) {
            counts.add(entry.getKey() + ":" + entry.getValue().total());
        }
        return String.join(" ", counts) + String.format(Locale.ROOT, "  (own %.1f, total %.1f)",
                node.getOwnScore(), node.getNodeScore());
    }
}
