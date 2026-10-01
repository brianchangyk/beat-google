package tw.edu.nccu.beatgoogle.expand;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TermCounterTest {

    @Test
    void chineseStringsOfTwoToSixCharacters() {
        Map<String, Integer> counts = TermCounter.count("台積電法說會");
        assertThat(counts).containsEntry("台積", 1).containsEntry("台積電", 1).containsEntry("台積電法說會", 1)
                .containsEntry("法說會", 1).doesNotContainKey("台").doesNotContainKey("台積電法說會x");
        assertThat(counts).hasSize(5 + 4 + 3 + 2 + 1); // 2..6-character strings of a 6-character run
    }

    @Test
    void countsRepeats() {
        assertThat(TermCounter.count("毛利率上升，毛利率下降").get("毛利率")).isEqualTo(2);
    }

    @Test
    void punctuationAndSpacesSplitChineseRuns() {
        Map<String, Integer> counts = TermCounter.count("資本，支出 資本");
        assertThat(counts).containsEntry("資本", 2).doesNotContainKey("本支").doesNotContainKey("資本支出");
    }

    @Test
    void englishWordsOfThreeOrMoreLettersLowercased() {
        Map<String, Integer> counts = TermCounter.count("Binary search tree: a BST is a binary tree, by AI");
        assertThat(counts).containsEntry("binary", 2).containsEntry("tree", 2).containsEntry("bst", 1)
                .doesNotContainKey("is").doesNotContainKey("ai").doesNotContainKey("by");
    }

    @Test
    void mixedText() {
        Map<String, Integer> counts = TermCounter.count("使用Spring Boot開發REST API");
        assertThat(counts).containsKeys("spring", "boot", "rest", "api", "使用", "開發");
        assertThat(counts).doesNotContainKey("使用spring");
    }

    @Test
    void empty() {
        assertThat(TermCounter.count("")).isEmpty();
        assertThat(TermCounter.count(null)).isEmpty();
    }
}
