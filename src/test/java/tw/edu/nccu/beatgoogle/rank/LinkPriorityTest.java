package tw.edu.nccu.beatgoogle.rank;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.fetch.UrlNormalizer;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.Link;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class LinkPriorityTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final LinkPriority priority = new LinkPriority(new WordCounter(normalizer));
    private final QueryParser parser = new QueryParser(normalizer);

    @Test
    void linkTextCountsTwiceAndUrlOnce() {
        // text: ai 1 ("agents" is not "agent") -> 2 * 1; URL path /ai/agents: ai 1 -> 1
        Link link = new Link("https://a.tw/ai/agents", "AI agents guide");
        assertThat(priority.of(link, parser.parse("ai agent"))).isEqualTo(3.0);
    }

    @Test
    void hostIsIgnored() {
        Link link = new Link("https://ai.example.com/contact", "Contact");
        assertThat(priority.of(link, parser.parse("ai"))).isZero();
    }

    @Test
    void chineseTextAndPercentEncodedChinesePath() {
        Link link = new Link(UrlNormalizer.normalize("https://a.tw/課程/機器學習"), "机器学习入门");
        assertThat(priority.of(link, parser.parse("機器學習"))).isEqualTo(3.0);
    }

    @Test
    void keywordWeightsCount() {
        Link link = new Link("https://a.tw/x", "AI");
        assertThat(priority.of(link, List.of(new Keyword("ai", 2)))).isEqualTo(4.0);
    }

    @Test
    void noHitsAndBadEscapes() {
        assertThat(priority.of(new Link("https://a.tw/contact", "聯絡我們"), parser.parse("AI 代理"))).isZero();
        assertThat(priority.of(new Link("https://a.tw/100%zz/ai", ""), parser.parse("ai"))).isEqualTo(1.0);
    }
}
