package tw.edu.nccu.beatgoogle.expand;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class KeywordExpanderTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);

    /** Ordinary pages: generic words are everywhere, topic words are rare. */
    private static BackgroundCorpus background() {
        List<String> pages = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            pages.add("我們 使用 工具 可以 公司 these pages use tools data page " + i);
        }
        return BackgroundCorpus.build(pages);
    }

    private List<String> topPages(String... texts) {
        return List.of(texts).stream().map(normalizer::normalize).toList();
    }

    private List<RelatedTerm> expand(String query, List<String> pages) {
        return new KeywordExpander(background()).expand(pages, parser.parse(query), 5);
    }

    private static List<String> terms(List<RelatedTerm> related) {
        return related.stream().map(RelatedTerm::term).toList();
    }

    /** Five pages about a TSMC investor conference, full of generic words too. */
    private final List<String> tsmc = topPages(
            "台積電法說會：毛利率創新高，資本支出維持，我們使用工具看股價",
            "法說會重點：台積電毛利率優於預期，資本支出不變，公司可以",
            "台積電毛利率與先進製程需求強勁，資本支出持續，我們",
            "外資看台積電股價，先進製程，毛利率，我們使用",
            "法說會之後股價上漲，我們可以使用工具");

    @Test
    void topicWordsBeatGenericWords() {
        List<String> related = terms(expand("台積電 法說會", tsmc));
        assertThat(related).startsWith("毛利率");
        assertThat(related).contains("資本支出", "股價");
        assertThat(related).doesNotContain("我們", "使用", "工具", "可以", "公司"); // generic: common in the background
    }

    @Test
    void noFragmentsKeywordsSingleCharactersOrGrammarEdges() {
        List<String> related = terms(expand("台積電 法說會", tsmc));
        assertThat(related).doesNotContain("毛利", "利率", "資本支", "本支出");       // fragments of longer terms
        assertThat(related).noneMatch(t -> t.contains("積電") || t.contains("法說")); // the typed keywords (台 is normalized to 臺)
        assertThat(related).allMatch(t -> t.length() >= 2);
        assertThat(related).noneMatch(t -> t.startsWith("的") || t.endsWith("的") || t.startsWith("與"));
    }

    @Test
    void termsMustAppearInAtLeastTwoPagesAndThreeTimes() {
        List<String> related = terms(expand("台積電 法說會", tsmc));
        assertThat(related).doesNotContain("外資", "上漲"); // only on one page
    }

    @Test
    void scoresAndCountsAreReported() {
        RelatedTerm first = expand("台積電 法說會", tsmc).get(0);
        assertThat(first.term()).isEqualTo("毛利率");
        assertThat(first.pages()).isEqualTo(4);
        assertThat(first.count()).isEqualTo(4);
        assertThat(first.score()).isPositive();
    }

    @Test
    void englishPages() {
        List<String> pages = topPages(
                "A binary search tree keeps every node in order: left subtree smaller, right subtree larger.",
                "Insertion into a binary search tree walks from the root node down to a leaf.",
                "Each node has a key; the left subtree holds smaller keys and these pages use data.",
                "Balanced trees keep the height small so every node lookup is fast.");
        List<String> related = terms(expand("binary search tree", pages));
        assertThat(related).contains("node", "subtree"); // English compares whole words: "subtree" is not "tree"
        assertThat(related).doesNotContain("these", "the", "and", "use", "data", "binary", "search", "tree");
    }

    @Test
    void piecesStraddlingTwoKeywordsAreDropped() {
        // Regression from the real search 台積電 法說會: 「積電法說」 (臺積電 + 法說會) came out 4th.
        List<String> pages = topPages("台積電法說會 毛利率", "台積電法說會 毛利率", "台積電法說會 毛利率");
        assertThat(terms(expand("台積電 法說會", pages))).doesNotContain("積電法說", "積電法", "電法說").contains("毛利率");
    }

    @Test
    void relatedTermsSharingAnEndingWithAKeywordAreKept() {
        List<String> pages = topPages("機器學習 深度學習 深度學習", "機器學習 深度學習", "深度學習 機器學習");
        assertThat(terms(expand("機器學習", pages))).contains("深度學習");
    }

    @Test
    void englishPluralsOfKeywordsAreDroppedAndSingularPluralPairsCountOnce() {
        // Regression from the real search "ai agent": "agents" came out first, "task" and "tasks" both.
        List<String> pages = topPages(
                "agents agents plan tasks inside a workflow; each task", "agents run tasks and every task",
                "agents tasks task workflow", "the workflow of agents and tasks inside");
        List<String> related = terms(expand("ai agent", pages));
        assertThat(related).doesNotContain("agents", "inside");
        assertThat(related.contains("task") && related.contains("tasks")).isFalse();
        assertThat(related).contains("workflow");
    }

    @Test
    void atMostKTerms() {
        assertThat(new KeywordExpander(background()).expand(tsmc, parser.parse("台積電 法說會"), 2)).hasSize(2);
    }

    @Test
    void notEnoughPagesGivesNothing() {
        assertThat(expand("台積電", topPages("台積電 毛利率 毛利率 毛利率"))).isEmpty();
        assertThat(expand("台積電", List.of())).isEmpty();
    }

    @Test
    void relatedTermsBecomeHalfWeightKeywords() {
        List<RelatedTerm> related = expand("台積電 法說會", tsmc);
        List<Keyword> keywords = KeywordExpander.withRelated(parser.parse("台積電 法說會"), related);
        assertThat(keywords).hasSize(2 + related.size());
        assertThat(keywords.subList(0, 2)).allMatch(k -> k.weight() == 1.0);
        assertThat(keywords.subList(2, keywords.size())).allMatch(k -> k.weight() == 0.5);
    }
}
