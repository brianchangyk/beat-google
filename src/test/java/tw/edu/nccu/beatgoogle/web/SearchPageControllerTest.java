package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

/** The search page at "/" (Traditional Chinese interface). */
@SpringBootTest
@AutoConfigureMockMvc
class SearchPageControllerTest {

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws Exception {
        Path dir = Files.createTempDirectory("beatgoogle-page-test");
        registry.add("beatgoogle.cache-dir", dir::toString);
        registry.add("beatgoogle.search.seed-dir", () -> "");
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
                    .html("https://strong.tw/", "<title>AI 代理</title><p>機器學習 代理 代理</p>")
                    .html("https://cn.test/", "<title>软件工程师职业发展</title><p>软件 工程师 软件</p>")
                    .html("https://evil.test/", "<title>&lt;script&gt;alert(1)&lt;/script&gt; ai</title><p>ai</p>");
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
                    if (query.contains("软件")) {
                        return new ProviderResult(List.of(new SearchHit(1, "https://cn.test/", "软件", "面试技巧与简历")),
                                List.of("软件工程师 面试"));
                    }
                    if (query.contains("evil")) {
                        return ProviderResult.of(List.of(new SearchHit(1, "https://evil.test/", "evil", "evil ai")));
                    }
                    return new ProviderResult(List.of(new SearchHit(1, "https://weak.tw/", "弱", "代理"),
                            new SearchHit(2, "https://strong.tw/", "強", "AI 代理 的介紹")), List.of("ai 代理 是什麼"));
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    private String page(String... params) throws Exception {
        var request = get("/");
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void emptyPageShowsTheFormAndTheSearchesLeft() throws Exception {
        String html = page();
        assertThat(html).contains("<form", "name=\"q\"", "name=\"expand\"", "name=\"extraSearch\"");
        assertThat(html).contains("今日剩餘", "本月剩餘");
        assertThat(html).contains("/swagger-ui.html");
        assertThat(html).doesNotContain("class=\"result\"");
    }

    @Test
    void resultsShowTitleSourceCountsAndSnippet() throws Exception {
        String html = page("q", "AI 代理");
        assertThat(html).contains("value=\"AI 代理\"");               // the query stays in the box
        assertThat(html).contains("class=\"result\"");
        assertThat(html).contains("AI 代理</a>");                     // title of the best page, a link
        assertThat(html).contains("href=\"https://strong.tw/\"");
        assertThat(html).contains("Google #2", "↑1");                 // Google rank and change
        assertThat(html).contains("Google #1", "↓1");
        assertThat(html).contains("AI ×1", "代理 ×3");                // counts, keywords as typed
        assertThat(html).contains("AI 代理 的介紹");                   // Google's snippet
        assertThat(html.indexOf("strong.tw")).isLessThan(html.indexOf("weak.tw"));
    }

    @Test
    void relatedTermsSectionWithExpand() throws Exception {
        String html = page("q", "AI 代理 機器學習", "expand", "true");
        assertThat(html).contains("相關詞");
        assertThat(html).contains("checked");                         // the box stays ticked
        assertThat(html).contains("ai 代理 是什麼");                   // Google's related searches
    }

    @Test
    void simplifiedChineseResultsAreShownInTraditional() throws Exception {
        String html = page("q", "软件");
        assertThat(html).contains("軟件工程師職業發展</a>");            // page title
        assertThat(html).contains("面試技巧與簡歷");                      // Google's snippet
        assertThat(html).contains("軟件工程師 面試");                     // Google's suggestion
        assertThat(html).contains("軟件 ×");                             // keyword counts
        assertThat(html).doesNotContain("软件工程师职业发展", "面试技巧与简历");
        assertThat(html).contains("href=\"https://cn.test/\"");          // the link itself is unchanged
    }

    @Test
    void emptyFieldsAreLeftOut() throws Exception {
        String html = page("q", "软件");                                   // readable page: no note, no rank before
        assertThat(html).doesNotContain("class=\"note\"", "<span></span>");
    }

    @Test
    void errorsAreShownOnThePage() throws Exception {
        assertThat(page("q", "nokey")).contains("SerpApi key missing");
        assertThat(page("q", "a1 a2 a3 a4 a5 a6")).contains("at most 5 keywords");
    }

    @Test
    void pageTitlesAreEscaped() throws Exception {
        String html = page("q", "evil ai");
        assertThat(html).doesNotContain("<script>alert(1)</script>");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;");
    }
}
