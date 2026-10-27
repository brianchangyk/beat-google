package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class TopicTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);
    private final Topic topic = new Topic("職涯", "career", 1.0, normalizer);

    @Test
    void chineseQueryGetsTheChineseTopic() {
        Topic.Applied applied = topic.apply(parser.parse("AI 代理"), "AI 代理");

        assertThat(applied.query()).isEqualTo("AI 代理 職涯");
        assertThat(applied.keywords()).extracting(Keyword::text).containsExactly("ai", "代理", "職涯");
        assertThat(applied.topic().display()).isEqualTo("職涯");
    }

    @Test
    void englishQueryGetsTheEnglishTopic() {
        Topic.Applied applied = topic.apply(parser.parse("ai agent"), " ai agent ");

        assertThat(applied.query()).isEqualTo("ai agent career");
        assertThat(applied.keywords()).extracting(Keyword::text).containsExactly("ai", "agent", "career");
        assertThat(SearchLocale.forKeywords(applied.keywords())).isEqualTo(SearchLocale.EN); // stays google.com
    }

    @Test
    void simplifiedTopicTypedByTheUserIsNotAddedTwice() {
        // 职涯 is normalized to 職涯, the topic itself
        Topic.Applied applied = topic.apply(parser.parse("职涯 規劃"), "职涯 規劃");

        assertThat(applied.query()).isEqualTo("职涯 規劃");
        assertThat(applied.keywords()).extracting(Keyword::text).containsExactly("職涯", "規劃");
        assertThat(applied.topic().display()).isEqualTo("職涯");
    }

    @Test
    void keywordContainingTheTopicIsEnough() {
        Topic.Applied applied = topic.apply(parser.parse("職涯規劃"), "職涯規劃");

        assertThat(applied.query()).isEqualTo("職涯規劃");
        assertThat(applied.keywords()).hasSize(1);
    }

    @Test
    void englishTopicOnlyAsAWholeWord() {
        // "careers" contains "career", but not "career" itself: the topic is still added
        assertThat(topic.apply(parser.parse("careers"), "careers").query()).isEqualTo("careers career");
        assertThat(topic.apply(parser.parse("Career fair"), "Career fair").query()).isEqualTo("Career fair");
    }

    @Test
    void weightIsUsed() {
        Topic light = new Topic("職涯", "career", 0.5, normalizer);

        List<Keyword> keywords = light.apply(parser.parse("面試"), "面試").keywords();

        assertThat(keywords.get(1)).isEqualTo(new Keyword("職涯", 0.5, "職涯"));
    }

    @Test
    void emptyTopicChangesNothing() {
        Topic none = new Topic("", " ", 1.0, normalizer);
        List<Keyword> keywords = parser.parse("AI 代理");

        Topic.Applied applied = none.apply(keywords, "AI 代理");

        assertThat(applied.query()).isEqualTo("AI 代理");
        assertThat(applied.keywords()).isEqualTo(keywords);
        assertThat(applied.topic()).isNull();
    }
}
