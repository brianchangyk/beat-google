package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.support.Fixtures;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class WordCounterTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final WordCounter counter = new WordCounter(normalizer);
    private final QueryParser parser = new QueryParser(normalizer);

    private static WebPage body(String text) {
        return new WebPage("u", "u", 200, "", text, List.of(), null);
    }

    private Map<String, KeywordCount> count(String fixture, String query) {
        return counter.count(Fixtures.page(fixture, "https://example.com/"), parser.parse(query));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Said the trainer by email|ai|0",          // no match inside English words
        "AI代理 and ai-agent, (AI)|ai|3",           // Chinese next to an English word is a boundary
        "said ai|ai|1",                            // first hit fails the boundary, search goes on
        "Ai AGENT|ai agent|1",                      // case-insensitive phrase
        "'ai   \n agent'|ai agent|1",               // any whitespace inside a phrase
        "ai agents|ai agent|0",                     // no plural handling
        "AI2 ai_2|ai|0",
        "機器學習與机器学习|機器學習|2",             // Simplified page text is converted
        "歡迎大學生選修|大學|1",                     // known substring match (documented)
        "代理代理代理|代理代理|1",                   // matches do not overlap
        "gpt代理 chatgpt代理|gpt代理|1",             // English edge of a mixed keyword keeps its boundary
        "人工智能是一种软件|人工智慧|1",              // mainland term matches the Taiwan keyword
    })
    void bodyCounts(String text, String keyword, int expected) {
        Map<String, KeywordCount> counts = counter.count(body(text), List.of(new Keyword(keyword)));
        assertThat(counts.get(keyword).body()).isEqualTo(expected);
    }

    @Test
    void occurrencesInAnyText() {
        assertThat(counter.occurrences("/tw/ai/build-ai-agents/", "ai")).isEqualTo(2);
        assertThat(counter.occurrences("机器学习入门", "機器學習")).isEqualTo(1);
        assertThat(counter.occurrences("", "ai")).isZero();
    }

    @Test
    void englishFixtureTitleAndBody() {
        Map<String, KeywordCount> counts = count("en_normal.html", "ai agent");
        assertThat(counts.get("ai")).isEqualTo(new KeywordCount(1, 4));
        assertThat(counts.get("agent")).isEqualTo(new KeywordCount(0, 5));
    }

    @Test
    void simplifiedKeywordOnTraditionalFixture() {
        assertThat(count("zh_hant_utf8.html", "机器学习").get("机器学习")).isEqualTo(new KeywordCount(1, 4));
    }

    @Test
    void traditionalKeywordOnSimplifiedFixture() {
        Map<String, KeywordCount> counts = count("zh_hans_utf8.html", "機器學習 人工智慧");
        assertThat(counts.get("機器學習")).isEqualTo(new KeywordCount(1, 3));
        assertThat(counts.get("人工智慧")).isEqualTo(new KeywordCount(0, 1));
    }

    @Test
    void mixedQueryOnMixedFixture() {
        Map<String, KeywordCount> counts = count("mixed_zh_en.html", "AI 代理");
        assertThat(counts.get("AI")).isEqualTo(new KeywordCount(2, 4)); // keyed by the words as typed
        assertThat(counts.get("代理")).isEqualTo(new KeywordCount(1, 2));
    }

    @Test
    void big5FixtureSubstringBehavior() {
        Map<String, KeywordCount> counts = count("zh_big5.html", "台灣 大學");
        assertThat(counts.get("台灣").title()).isEqualTo(1); // 台 is normalized to 臺 on both sides
        assertThat(counts.get("大學")).isEqualTo(new KeywordCount(1, 2)); // 大學生, 大學部
    }

    @Test
    void surnameYuMatchesAndIsShownAsTyped() {
        Map<String, KeywordCount> counts = counter.count(body("教師傳習團隊：郁方老師（政治大學）"), parser.parse("郁方 政大"));
        assertThat(counts).containsOnlyKeys("郁方", "政大");
        assertThat(counts.get("郁方").body()).isEqualTo(1);
    }

    @Test
    void everyKeywordGetsAnEntryEvenOnFailedPages() {
        Map<String, KeywordCount> counts = counter.count(WebPage.failed("u", "HTTP 404"),
                parser.parse("ai 代理"));
        assertThat(counts).containsOnlyKeys("ai", "代理");
        assertThat(counts.values()).allMatch(c -> c.total() == 0);
    }
}
