package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RankedResultTest {

    @Test
    void rankChangeIsPositiveWhenMovedUp() {
        RankedPage page = new RankedPage(2, "u", "t", 1.0, Map.of(), null, 5);
        assertThat(page.rankChange()).isEqualTo(3);
    }

    @Test
    void rankChangeIsNullWithoutOriginalRank() {
        RankedPage page = new RankedPage(1, "u", "t", 1.0, Map.of(), null, null);
        assertThat(page.rankChange()).isNull();
    }

    @Test
    void siteRankChange() {
        WebNode root = new WebNode(new WebPage("u", "u", 200, "", "", List.of(), null), 0);
        RankedSite site = new RankedSite(4, "u", 0.0, 1, new WebTree(root), 1);
        assertThat(site.rankChange()).isEqualTo(-3);
    }
}
