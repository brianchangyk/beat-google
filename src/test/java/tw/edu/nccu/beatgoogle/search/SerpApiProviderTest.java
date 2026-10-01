package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.support.Fixtures;
import tw.edu.nccu.beatgoogle.support.TestServer;
import tw.edu.nccu.beatgoogle.support.TestServer.Route;

class SerpApiProviderTest {

    private TestServer server;

    @BeforeEach
    void start() throws IOException {
        server = new TestServer();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private void answer(int status, String fixture) {
        server.route("/search.json", new Route(status, "application/json",
                Fixtures.bytes("serpapi/" + fixture), Map.of(), 0));
    }

    private SerpApiProvider provider(String key) {
        return new SerpApiProvider(key, server.url("/search.json"));
    }

    private String sentQuery() {
        return URLDecoder.decode(server.requestedQueries().get(0), StandardCharsets.UTF_8);
    }

    @Test
    void parsesOrganicResults() {
        answer(200, "en_ok.json");
        List<SearchHit> hits = provider("secret").search("ai agent", SearchLocale.EN).hits();
        assertThat(hits).extracting(SearchHit::rank).containsExactly(1, 2, 3); // the result without a link is skipped
        assertThat(hits.get(0)).isEqualTo(new SearchHit(1, "https://aws.amazon.com/what-is/ai-agents/",
                "What are AI Agents?", "An AI agent is a software program that can interact with its environment."));
    }

    @Test
    void readsGooglesRelatedSearches() {
        answer(200, "en_ok.json");
        assertThat(provider("secret").search("ai agent", SearchLocale.EN).relatedSearches())
                .containsExactly("ai agent examples", "ai agents list");
    }

    @Test
    void englishLocaleParameters() {
        answer(200, "en_ok.json");
        provider("secret").search("ai agent", SearchLocale.EN);
        assertThat(sentQuery()).contains("engine=google", "q=ai agent", "api_key=secret",
                "google_domain=google.com", "gl=us", "hl=en");
    }

    @Test
    void chineseQueryAndTaiwanLocale() {
        answer(200, "zh_ok.json");
        ProviderResult result = provider("secret").search("AI 代理", SearchLocale.ZH_TW);
        List<SearchHit> hits = result.hits();
        assertThat(result.relatedSearches()).isEmpty(); // this response has none
        assertThat(sentQuery()).contains("q=AI 代理", "google_domain=google.com.tw", "gl=tw", "hl=zh-tw");
        assertThat(hits).extracting(SearchHit::title).containsExactly("什麼是 AI 代理程式？", "AI 代理 - iThome");
        assertThat(hits.get(1).url()).isEqualTo("https://www.ithome.com.tw/tags/ai代理");
    }

    @Test
    void noResultsIsAnEmptyListNotAnError() {
        answer(200, "no_results.json");
        assertThat(provider("secret").search("zzzzqqq", SearchLocale.EN).hits()).isEmpty();
    }

    @Test
    void missingKeyGivesASetupMessageWithoutCallingSerpApi() {
        assertThatThrownBy(() -> provider("").search("ai", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("SERPAPI_API_KEY")
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.NOT_CONFIGURED);
        assertThatThrownBy(() -> provider(null).search("ai", SearchLocale.EN)).isInstanceOf(SearchException.class);
        assertThat(server.requestedQueries()).isEmpty();
    }

    @Test
    void invalidKey() {
        answer(401, "invalid_key.json");
        assertThatThrownBy(() -> provider("wrong").search("ai", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("Invalid API key")
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.NOT_CONFIGURED);
    }

    @Test
    void accountOutOfSearches() {
        answer(429, "out_of_searches.json");
        assertThatThrownBy(() -> provider("secret").search("ai", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("run out of searches")
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.BUDGET);
    }

    @Test
    void serverErrorOrUnreachable() {
        server.route("/search.json", new Route(500, "text/html", "oops".getBytes(), Map.of(), 0));
        assertThatThrownBy(() -> provider("secret").search("ai", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.FAILED);
        String url = server.url("/search.json");
        server.close();
        assertThatThrownBy(() -> new SerpApiProvider("secret", url).search("ai", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.FAILED);
    }

    @Test
    void name() {
        assertThat(provider("secret").name()).isEqualTo("serpapi");
    }
}
