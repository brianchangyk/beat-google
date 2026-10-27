package tw.edu.nccu.beatgoogle.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class BeatGooglePropertiesTest {

    @Autowired
    private BeatGoogleProperties properties;

    @Test
    void defaultsMatchThePlan() {
        assertThat(properties.score().titleBonus()).isEqualTo(3.0);
        assertThat(properties.crawl().maxDepth()).isEqualTo(2);
        assertThat(properties.crawl().maxPages()).isEqualTo(20);
        assertThat(properties.crawl().delayMillis()).isEqualTo(500);
        assertThat(properties.score().siteMode()).isEqualTo(tw.edu.nccu.beatgoogle.model.SiteScoreMode.BEST);
        assertThat(properties.score().otherPagesWeight()).isEqualTo(0.1);
        assertThat(properties.crawl().timeoutMillis()).isEqualTo(10_000);
        assertThat(properties.crawl().maxBytes()).isEqualTo(2_000_000);
        assertThat(properties.crawl().respectRobots()).isTrue();
        assertThat(properties.crawl().userAgent()).startsWith("BeatGoogleBot/");
        assertThat(properties.search().results()).isEqualTo(10);
        assertThat(properties.search().monthlyLimit()).isEqualTo(240);
        assertThat(properties.search().demoReserve()).isEqualTo(60);
        assertThat(properties.search().provider()).isEqualTo("serpapi");
        assertThat(properties.search().serpapiUrl()).isEqualTo("https://serpapi.com/search.json");
        assertThat(properties.search().savedDir()).isEqualTo("eval/search_results/serpapi");
        assertThat(properties.search().subPages()).isEqualTo(5);
        assertThat(properties.search().maxPerSite()).isEqualTo(2);
        assertThat(properties.search().dailyLimit()).isEqualTo(20);
        assertThat(properties.search().timeLimitSeconds()).isEqualTo(40);
        assertThat(properties.search().seedDir()).isEmpty();
        assertThat(properties.topic().zh()).isEqualTo("職涯");
        assertThat(properties.topic().en()).isEqualTo("career");
        assertThat(properties.topic().weight()).isEqualTo(1.0);
        assertThat(properties.web().urlApisEnabled()).isTrue();
        assertThat(properties.cacheDir()).isEqualTo("cache");
    }
}
