package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Keyword;

class FetchOptionsTest {

    @Test
    void englishQueryAsksForEnglishFirst() {
        FetchOptions options = FetchOptions.forKeywords(List.of(new Keyword("ai"), new Keyword("agent")), false);
        assertThat(options.acceptLanguage()).startsWith("en,");
        assertThat(options.refresh()).isFalse();
    }

    @Test
    void chineseOrMixedQueryAsksForTraditionalChineseFirst() {
        assertThat(FetchOptions.forKeywords(List.of(new Keyword("ai"), new Keyword("代理")), true)
                .acceptLanguage()).startsWith("zh-TW,");
        assertThat(FetchOptions.forKeywords(List.of(), false).acceptLanguage()).startsWith("zh-TW,");
    }
}
