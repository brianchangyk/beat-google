package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class KeywordTest {

    @Test
    void defaultWeightIsOne() {
        assertThat(new Keyword("ai").weight()).isEqualTo(1.0);
    }

    @Test
    void chineseKeywordWithWeight() {
        Keyword keyword = new Keyword("機器學習", 2.0);
        assertThat(keyword.text()).isEqualTo("機器學習");
        assertThat(keyword.weight()).isEqualTo(2.0);
    }

    @Test
    void displayIsWhatTheUserTypedAndDefaultsToTheText() {
        assertThat(new Keyword("ai").display()).isEqualTo("ai");
        assertThat(new Keyword("鬱方", 1.0, "郁方").display()).isEqualTo("郁方");
        assertThat(new Keyword("ai", 2.0, null).display()).isEqualTo("ai");
    }

    @Test
    void blankTextIsRejected() {
        assertThatThrownBy(() -> new Keyword("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Keyword(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void weightMustBePositive() {
        assertThatThrownBy(() -> new Keyword("ai", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Keyword("ai", -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
