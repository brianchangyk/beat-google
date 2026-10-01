package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class WebNodeTest {

    private static WebPage page(String url) {
        return new WebPage(url, url, 200, "", "", List.of(), null);
    }

    @Test
    void childrenKeepInsertionOrder() {
        WebNode root = new WebNode(page("https://a.tw/"), 0);
        WebNode first = new WebNode(page("https://a.tw/1"), 1);
        WebNode second = new WebNode(page("https://a.tw/2"), 1);
        root.addChild(first);
        root.addChild(second);
        assertThat(root.getChildren()).containsExactly(first, second);
        assertThat(root.isLeaf()).isFalse();
        assertThat(first.isLeaf()).isTrue();
    }

    @Test
    void childrenViewIsReadOnly() {
        WebNode root = new WebNode(page("https://a.tw/"), 0);
        assertThatThrownBy(() -> root.getChildren().add(root))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void countsDefaultToEmptyAndScoresToZero() {
        WebNode node = new WebNode(page("https://a.tw/"), 0);
        assertThat(node.getCounts()).isEmpty();
        assertThat(node.getOwnScore()).isZero();
        assertThat(node.getNodeScore()).isZero();
    }

    @Test
    void treeHasRoot() {
        WebNode root = new WebNode(page("https://a.tw/"), 0);
        assertThat(new WebTree(root).getRoot()).isSameAs(root);
    }
}
