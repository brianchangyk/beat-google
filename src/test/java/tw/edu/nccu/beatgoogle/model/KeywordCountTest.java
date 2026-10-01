package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class KeywordCountTest {

    @Test
    void totalAddsTitleAndBody() {
        assertThat(new KeywordCount(2, 5).total()).isEqualTo(7);
        assertThat(KeywordCount.ZERO.total()).isZero();
    }
}
