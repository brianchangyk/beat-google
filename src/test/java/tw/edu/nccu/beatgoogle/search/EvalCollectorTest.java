package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class EvalCollectorTest {

    @TempDir
    Path dir;

    @Test
    void savesOneFilePerQueryAndSkipsExistingFiles() throws Exception {
        Path queries = dir.resolve("queries.json");
        Files.writeString(queries, """
                {"queries": [{"id": "zh01", "query": "AI 代理", "lang": "zh"},
                             {"id": "en01", "query": "ai agent", "lang": "en"}]}""");
        Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
        SearchServiceTest.CountingProvider provider = new SearchServiceTest.CountingProvider();
        SearchService service = new SearchService(provider,
                new QueryBudget(dir.resolve("budget.json"), 100, 0, clock), dir.resolve("cache"), clock);
        QueryParser parser = new QueryParser(new TextNormalizer());
        EvalCollector collector = new EvalCollector(service, parser);
        Path out = dir.resolve("out");

        assertThat(collector.collect(queries, out)).isEqualTo(2);
        assertThat(out.resolve("zh01.json")).exists();
        assertThat(Files.readString(out.resolve("zh01.json"))).contains("\"AI 代理\""); // sent as written
        assertThat(new FileSearchProvider(out, parser).search("ai agent", SearchLocale.EN)).hasSize(1);

        assertThat(collector.collect(queries, out)).isZero(); // files exist: nothing to do
        assertThat(provider.queries).containsExactly("AI 代理", "ai agent");
    }

    @Test
    void oneFailedQueryDoesNotStopTheRestAndIsRetriedNextTime() throws Exception {
        // Regression: a SerpApi timeout on the 3rd evaluation query stopped the whole run.
        Path queries = dir.resolve("queries.json");
        Files.writeString(queries, """
                {"queries": [{"id": "a", "query": "first"}, {"id": "b", "query": "timeout"},
                             {"id": "c", "query": "third"}]}""");
        Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
        boolean[] slow = {true};
        SearchProvider flaky = new SearchProvider() {
            @Override
            public String name() {
                return "flaky";
            }

            @Override
            public java.util.List<tw.edu.nccu.beatgoogle.model.SearchHit> search(String query, SearchLocale locale) {
                if (query.equals("timeout") && slow[0]) {
                    throw new SearchException(SearchException.Kind.FAILED, "could not reach SerpApi: timed out");
                }
                return java.util.List.of(new tw.edu.nccu.beatgoogle.model.SearchHit(1, "https://a.tw/", "t", "s"));
            }
        };
        SearchService service = new SearchService(flaky,
                new QueryBudget(dir.resolve("budget.json"), 100, 0, clock), dir.resolve("cache"), clock);
        EvalCollector collector = new EvalCollector(service, new QueryParser(new TextNormalizer()));
        Path out = dir.resolve("out");

        assertThat(collector.collect(queries, out)).isEqualTo(2);
        assertThat(out.resolve("a.json")).exists();
        assertThat(out.resolve("b.json")).doesNotExist();
        assertThat(out.resolve("c.json")).exists();

        slow[0] = false; // SerpApi answers again
        assertThat(collector.collect(queries, out)).isEqualTo(1);
        assertThat(out.resolve("b.json")).exists();
    }

    @Test
    void missingKeyStopsAtOnce() throws Exception {
        Path queries = dir.resolve("queries.json");
        Files.writeString(queries, """
                {"queries": [{"id": "a", "query": "first"}, {"id": "b", "query": "second"}]}""");
        Clock clock = Clock.fixed(Instant.parse("2026-10-01T00:00:00Z"), ZoneOffset.UTC);
        SearchService service = new SearchService(new SerpApiProvider("", "http://127.0.0.1:1/none"),
                new QueryBudget(dir.resolve("budget.json"), 100, 0, clock), dir.resolve("cache"), clock);
        EvalCollector collector = new EvalCollector(service, new QueryParser(new TextNormalizer()));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> collector.collect(queries, dir.resolve("out")))
                .isInstanceOf(SearchException.class).hasMessageContaining("SERPAPI_API_KEY");
    }
}
