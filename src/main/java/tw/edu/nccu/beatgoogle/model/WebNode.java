package tw.edu.nccu.beatgoogle.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A node of a site tree: one page, its keyword counts, its scores and its child pages. */
public class WebNode {

    private final WebPage page;
    private final int depth;
    private final List<WebNode> children = new ArrayList<>();
    private Map<String, KeywordCount> counts = Map.of();
    private double ownScore;
    private double nodeScore;
    private double bestScore;

    /** Creates a node for {@code page} at {@code depth} (the root has depth 0). */
    public WebNode(WebPage page, int depth) {
        this.page = page;
        this.depth = depth;
    }

    /** Adds a child page; children keep the order in which they were added. */
    public void addChild(WebNode child) {
        children.add(child);
    }

    public WebPage getPage() {
        return page;
    }

    public int getDepth() {
        return depth;
    }

    /** The children, as a read-only list. */
    public List<WebNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public boolean isLeaf() {
        return children.isEmpty();
    }

    /** Keyword counts of this page only. */
    public Map<String, KeywordCount> getCounts() {
        return counts;
    }

    /** Sets the counts; the keyword order is kept (for printing). */
    public void setCounts(Map<String, KeywordCount> counts) {
        this.counts = Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }

    /** Score of this page alone. */
    public double getOwnScore() {
        return ownScore;
    }

    public void setOwnScore(double ownScore) {
        this.ownScore = ownScore;
    }

    /** Score of this page plus all pages below it (computed by a post-order traversal). */
    public double getNodeScore() {
        return nodeScore;
    }

    public void setNodeScore(double nodeScore) {
        this.nodeScore = nodeScore;
    }

    /** Highest own score of any page in this subtree (computed by a post-order traversal). */
    public double getBestScore() {
        return bestScore;
    }

    public void setBestScore(double bestScore) {
        this.bestScore = bestScore;
    }
}
