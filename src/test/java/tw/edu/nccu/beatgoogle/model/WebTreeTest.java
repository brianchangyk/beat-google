package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WebTreeTest {

    private static WebNode node(String url, int depth, double ownScore, int ai, int dai) {
        WebNode node = new WebNode(new WebPage(url, url, 200, "", "", List.of(), null), depth);
        Map<String, KeywordCount> counts = new LinkedHashMap<>();
        counts.put("ai", new KeywordCount(0, ai));
        counts.put("代理", new KeywordCount(0, dai));
        node.setCounts(counts);
        node.setOwnScore(ownScore);
        return node;
    }

    /**
     * <pre>
     * root (own 2)
     * ├── a (own 3)
     * │   └── a1 (own 1)
     * └── b (own 0)
     * </pre>
     */
    private final WebNode root = node("https://a.tw/", 0, 2, 2, 0);
    private final WebNode a = node("https://a.tw/a", 1, 3, 3, 0);
    private final WebNode a1 = node("https://a.tw/a/1", 2, 1, 1, 0);
    private final WebNode b = node("https://a.tw/b", 1, 0, 0, 0);
    private final WebTree tree = tree();

    private WebTree tree() {
        root.addChild(a);
        a.addChild(a1);
        root.addChild(b);
        return new WebTree(root);
    }

    @Test
    void preOrderVisitsParentBeforeChildren() {
        assertThat(tree.preOrder()).containsExactly(root, a, a1, b);
    }

    @Test
    void postOrderVisitsChildrenBeforeParent() {
        assertThat(tree.postOrder()).containsExactly(a1, a, b, root);
    }

    @Test
    void computeScoresAddsChildrenScoresBottomUp() {
        double total = tree.computeScores();
        assertThat(a1.getNodeScore()).isEqualTo(1.0);
        assertThat(a.getNodeScore()).isEqualTo(4.0);   // 3 + 1
        assertThat(b.getNodeScore()).isEqualTo(0.0);
        assertThat(root.getNodeScore()).isEqualTo(6.0); // 2 + 4 + 0
        assertThat(total).isEqualTo(6.0);
    }

    @Test
    void computeScoresAlsoFindsTheBestPageInEachSubtree() {
        tree.computeScores();
        assertThat(a1.getBestScore()).isEqualTo(1.0);
        assertThat(a.getBestScore()).isEqualTo(3.0);   // max(3, 1)
        assertThat(b.getBestScore()).isEqualTo(0.0);
        assertThat(root.getBestScore()).isEqualTo(3.0); // max(2, 3, 0)
    }

    @Test
    void siteScoreModes() {
        tree.computeScores();
        assertThat(tree.siteScore(SiteScoreMode.SUM, 0.1)).isEqualTo(6.0);
        // best page 3 + 0.1 x (all pages 6 - best 3)
        assertThat(tree.siteScore(SiteScoreMode.BEST, 0.1)).isCloseTo(3.3, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void sizeCountsAllNodes() {
        assertThat(tree.size()).isEqualTo(4);
        assertThat(new WebTree(node("https://x.tw/", 0, 0, 0, 0)).size()).isEqualTo(1);
    }

    @Test
    void printShowsThePreOrderTreeWithCountsAndScores() {
        tree.computeScores();
        assertThat(tree.print()).isEqualTo(String.join("\n",
                "https://a.tw/  ai:2 代理:0  (own 2.0, total 6.0)",
                "  /a  ai:3 代理:0  (own 3.0, total 4.0)",
                "    /a/1  ai:1 代理:0  (own 1.0, total 1.0)",
                "  /b  ai:0 代理:0  (own 0.0, total 0.0)"));
    }

    @Test
    void printShowsErrorsAndQueryStrings() {
        WebNode top = node("https://a.tw/", 0, 0, 0, 0);
        WebNode broken = new WebNode(WebPage.failed("https://a.tw/x?id=1", "HTTP 404"), 1);
        top.addChild(broken);
        WebTree small = new WebTree(top);
        small.computeScores();
        assertThat(small.print()).endsWith("  /x?id=1  [HTTP 404]");
    }
}
