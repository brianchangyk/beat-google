package tw.edu.nccu.beatgoogle.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tw.edu.nccu.beatgoogle.model.Keyword;

class QueryParserTest {

    private final QueryParser parser = new QueryParser(new TextNormalizer());

    private List<String> texts(String query) {
        return parser.parse(query).stream().map(Keyword::text).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "AI 代理|ai,代理",
        "ai agent|ai,agent",
        "机器学习，代理|機器學習,代理",          // full-width comma + Simplified input
        "機器學習　代理|機器學習,代理",          // full-width space
        "機器學習、深度學習,AI|機器學習,深度學習,ai",
        "'\"ai agent\" 代理'|ai agent,代理",     // quoted phrase
        "「機器 學習」 代理|機器學習,代理",
        "ＡＩ ai Ai|ai",                         // duplicates removed
        "agent? (ai)|agent,ai",                  // punctuation around words
    })
    void splitsQueries(String query, String expected) {
        assertThat(texts(query)).containsExactly(expected.split(","));
    }

    @Test
    void emptyQueries() {
        assertThat(parser.parse("  ，、 ")).isEmpty();
        assertThat(parser.parse("")).isEmpty();
        assertThat(parser.parse(null)).isEmpty();
    }

    @Test
    void defaultWeightIsOne() {
        assertThat(parser.parse("ai 代理")).containsExactly(new Keyword("ai"), new Keyword("代理"));
    }

    @Test
    void weights() {
        assertThat(parser.parse("ai:2 agent")).containsExactly(new Keyword("ai", 2), new Keyword("agent"));
        assertThat(parser.parse("代理：3")).containsExactly(new Keyword("代理", 3)); // full-width colon
        assertThat(parser.parse("\"ai agent\":1.5")).containsExactly(new Keyword("ai agent", 1.5));
        assertThat(parser.parse("ai:2 ai")).containsExactly(new Keyword("ai", 2)); // first one wins
    }

    @Test
    void keepsTheWordsAsTypedForDisplay() {
        // Regression: 郁 (a surname) was shown as 鬱 because the converter turns 郁 into 鬱.
        List<Keyword> keywords = parser.parse("郁方 政大");
        assertThat(keywords).extracting(Keyword::display).containsExactly("郁方", "政大");
        assertThat(keywords).extracting(Keyword::text).containsExactly("鬱方", "政大"); // matching form
        assertThat(parser.parse("机器学习，AI:2")).extracting(Keyword::display).containsExactly("机器学习", "AI");
        assertThat(parser.parse("「機器 學習」")).extracting(Keyword::display).containsExactly("機器 學習");
    }

    @Test
    void colonWithoutNumberIsPartOfTheKeyword() {
        assertThat(texts("c:abc")).containsExactly("c:abc");
    }

    @Test
    void zeroWeightIsRejected() {
        assertThatThrownBy(() -> parser.parse("ai:0")).isInstanceOf(IllegalArgumentException.class);
    }
}
