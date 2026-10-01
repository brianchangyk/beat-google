package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class SearchServiceTest {

    /** Remembers every call; answers with one hit that echoes the query. */
    static class CountingProvider implements SearchProvider {
        final List<String> queries = new ArrayList<>();
        final List<SearchLocale> locales = new ArrayList<>();

        @Override
        public String name() {
            return "fake";
        }

        @Override
        public ProviderResult search(String query, SearchLocale locale) {
            queries.add(query);
            locales.add(locale);
            return new ProviderResult(List.of(new SearchHit(1, "https://a.tw/", "標題 " + query, "摘要")),
                    List.of(query + " 相關"));
        }
    }

    @TempDir
    Path dir;

    private final Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
    private final QueryParser parser = new QueryParser(new TextNormalizer());
    private final CountingProvider provider = new CountingProvider();

    private SearchService service(int monthlyLimit, int demoReserve) {
        QueryBudget budget = new QueryBudget(dir.resolve("budget.json"), monthlyLimit, demoReserve, clock);
        return new SearchService(provider, budget, dir.resolve("search"), clock);
    }

    @Test
    void firstSearchPaysAndIsCached() {
        SearchService service = service(10, 0);
        SearchOutcome first = service.search(parser.parse("AI 代理"), "AI 代理", Purpose.DEVELOPMENT);
        SearchOutcome second = service.search(parser.parse("AI 代理"), "AI 代理", Purpose.DEVELOPMENT);
        assertThat(first.fromCache()).isFalse();
        assertThat(second.fromCache()).isTrue();
        assertThat(second.hits()).isEqualTo(first.hits());
        assertThat(provider.queries).hasSize(1);
        assertThat(service.budget().used()).isEqualTo(1);
    }

    @Test
    void googlesRelatedSearchesAreKeptInTheCache() {
        SearchService service = service(10, 0);
        assertThat(service.search(parser.parse("AI 代理"), "AI 代理", Purpose.DEVELOPMENT).relatedSearches())
                .containsExactly("AI 代理 相關");
        assertThat(service.search(parser.parse("AI 代理"), "AI 代理", Purpose.DEVELOPMENT).relatedSearches())
                .containsExactly("AI 代理 相關"); // from the cache
    }

    @Test
    void equivalentQueriesShareOneCacheEntry() {
        SearchService service = service(10, 0);
        service.search(parser.parse("機器學習 代理"), "機器學習 代理", Purpose.DEVELOPMENT);
        assertThat(service.search(parser.parse("代理，机器学习"), "代理，机器学习", Purpose.DEVELOPMENT).fromCache()).isTrue();
        assertThat(service.search(parser.parse("代理:2 機器學習"), "代理:2 機器學習", Purpose.DEVELOPMENT).fromCache()).isTrue(); // weights don't matter
        assertThat(provider.queries).hasSize(1);
    }

    @Test
    void cacheSurvivesARestart() {
        service(10, 0).search(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT);
        assertThat(service(10, 0).search(parser.parse("ai agent"), "ai agent", Purpose.DEVELOPMENT).fromCache()).isTrue();
        assertThat(provider.queries).hasSize(1);
    }

    @Test
    void localeAndQueryTextFollowTheKeywords() {
        SearchService service = service(10, 0);
        SearchOutcome zh = service.search(parser.parse("机器学习 代理"), "机器学习 代理", Purpose.DEVELOPMENT);
        SearchOutcome en = service.search(parser.parse("\"AI agent\" Tutorial"), "\"AI agent\" Tutorial", Purpose.DEVELOPMENT);
        assertThat(provider.locales).containsExactly(SearchLocale.ZH_TW, SearchLocale.EN);
        // Google gets exactly what was typed (no Simplified -> Traditional, no lowercasing)
        assertThat(provider.queries).containsExactly("机器学习 代理", "\"AI agent\" Tutorial");
        assertThat(zh.query()).isEqualTo("机器学习 代理");
        assertThat(en.locale()).isEqualTo(SearchLocale.EN);
    }

    @Test
    void surnameIsSentAsTyped() {
        // Regression: "郁方 政大" was sent to Google as "鬱方 政大".
        service(10, 0).search(parser.parse("郁方 政大"), "  郁方 政大 ", Purpose.DEVELOPMENT);
        assertThat(provider.queries).containsExactly("郁方 政大");
    }

    @Test
    void budgetExhaustedMeansNoCall() {
        SearchService service = service(1, 0);
        service.search(parser.parse("ai"), "ai", Purpose.DEVELOPMENT);
        assertThatThrownBy(() -> service.search(parser.parse("agent"), "agent", Purpose.DEVELOPMENT))
                .isInstanceOf(SearchException.class);
        assertThat(provider.queries).hasSize(1);
        assertThat(service.search(parser.parse("ai"), "ai", Purpose.DEVELOPMENT).fromCache()).isTrue(); // cache still free
    }

    @Test
    void savedFilesCanBeReplayedByFileSearchProvider() {
        SearchService service = service(10, 0);
        SearchOutcome outcome = service.search(parser.parse("AI 代理"), "AI 代理", Purpose.DEVELOPMENT);
        Path file = dir.resolve("export.json");
        service.save(outcome, file);
        FileSearchProvider replay = new FileSearchProvider(dir.resolve("export.json").getParent(), parser);
        assertThat(replay.search("ai 代理", SearchLocale.ZH_TW).hits()).isEqualTo(outcome.hits());
        assertThat(replay.search("ai 代理", SearchLocale.ZH_TW).relatedSearches()).containsExactly("AI 代理 相關");
    }
}
