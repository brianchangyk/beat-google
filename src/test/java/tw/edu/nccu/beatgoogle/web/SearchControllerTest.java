package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.search.ProviderResult;
import tw.edu.nccu.beatgoogle.search.SearchException;
import tw.edu.nccu.beatgoogle.search.SearchLocale;
import tw.edu.nccu.beatgoogle.search.SearchProvider;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;

@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

    @DynamicPropertySource
    static void cacheInATempFolder(DynamicPropertyRegistry registry) throws Exception {
        Path dir = Files.createTempDirectory("beatgoogle-test-cache");
        registry.add("beatgoogle.cache-dir", dir::toString);
        registry.add("beatgoogle.search.seed-dir", () -> ""); // no saved searches: every new query is "paid"
        registry.add("beatgoogle.topic.zh", () -> ""); // topic tests: SearchTopicTest
        registry.add("beatgoogle.topic.en", () -> "");
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        PageFetcher fakePageFetcher() {
            return new FakePageFetcher()
                    .html("https://weak.tw/", "<title>首頁</title><p>代理</p>")
                    .html("https://strong.tw/", "<title>AI 代理</title><p>機器學習 代理 代理</p>");
        }

        @Bean
        @Primary
        SearchProvider fakeSearchProvider() {
            return new SearchProvider() {
                @Override
                public String name() {
                    return "fake";
                }

                @Override
                public ProviderResult search(String query, SearchLocale locale) {
                    if (query.contains("nokey")) {
                        throw new SearchException(SearchException.Kind.NOT_CONFIGURED,
                                "SerpApi key missing: put SERPAPI_API_KEY=... in .env");
                    }
                    return new ProviderResult(List.of(new SearchHit(1, "https://weak.tw/", "弱", "代理"),
                            new SearchHit(2, "https://strong.tw/", "強", "AI 代理")), List.of("ai 代理 是什麼"));
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void oneListOfPagesWithGoogleRanks() throws Exception {
        // strong: title "AI 代理" (3+3), body 代理 x2 -> 8, both keywords -> 8
        // weak: body 代理 -> 1, only one of two keywords -> 0.5
        String json = mvc.perform(get("/api/search").param("q", "AI 代理"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("AI 代理"))            // sent to Google as typed
                .andExpect(jsonPath("$.keywords[0].display").value("AI"))
                .andExpect(jsonPath("$.locale").value("ZH_TW"))
                .andExpect(jsonPath("$.fromCache").value(false))
                .andExpect(jsonPath("$.searchesLeft").isNumber())
                .andExpect(jsonPath("$.googleResults").value(2))
                .andExpect(jsonPath("$.googleRelatedSearches[0]").value("ai 代理 是什麼"))
                .andExpect(jsonPath("$.results[0].url").value("https://strong.tw/"))
                .andExpect(jsonPath("$.results[0].rank").value(1))
                .andExpect(jsonPath("$.results[0].score").value(8.0))
                .andExpect(jsonPath("$.results[0].ownScore").value(8.0))
                .andExpect(jsonPath("$.results[0].coverage").value(1.0))
                .andExpect(jsonPath("$.results[0].googleRank").value(2))
                .andExpect(jsonPath("$.results[0].rankChange").value(1))
                .andExpect(jsonPath("$.results[0].foundVia[0]").value(2))
                .andExpect(jsonPath("$.results[0].counts['代理'].body").value(2))
                .andExpect(jsonPath("$.results[0].usedSnippet").value(false))
                .andExpect(jsonPath("$.results[1].score").value(0.5))
                .andExpect(jsonPath("$.results[1].coverage").value(0.5))
                .andExpect(jsonPath("$.results[1].googleRank").value(1))
                .andExpect(jsonPath("$.results[1].rankChange").value(-1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json).contains("\"title\":\"AI 代理\""); // Chinese as-is, not \\u escapes

        mvc.perform(get("/api/search").param("q", "代理 AI"))   // same keywords, other order
                .andExpect(jsonPath("$.fromCache").value(true));
    }

    @Test
    void expandAddsRelatedTermsAndRankBefore() throws Exception {
        // its own query, so it does not share a cache entry with the other tests in this class
        mvc.perform(get("/api/search").param("q", "AI 代理 機器學習").param("expand", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relatedTerms").isArray())
                .andExpect(jsonPath("$.extraQuery").doesNotExist())
                .andExpect(jsonPath("$.results[0].rankBefore").value(1));
    }

    @Test
    void inputLimits() throws Exception {
        mvc.perform(get("/api/search").param("q", "a1 a2 a3 a4 a5 a6"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("at most 5 keywords"));
        mvc.perform(get("/api/search").param("q", "x".repeat(101)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("at most 100 characters"));
    }

    @Test
    void budgetShowsSearchesLeftToday() throws Exception {
        mvc.perform(get("/api/search").param("q", "AI 代理 今天"))
                .andExpect(jsonPath("$.searchesLeftToday").isNumber());
    }

    @Test
    void missingKeyGives503WithASetupMessage() throws Exception {
        mvc.perform(get("/api/search").param("q", "nokey"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("SerpApi key missing: put SERPAPI_API_KEY=... in .env"));
    }

    @Test
    void badInputGives400() throws Exception {
        mvc.perform(get("/api/search")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/search").param("q", " ，、")).andExpect(status().isBadRequest());
    }
}
