package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
import tw.edu.nccu.beatgoogle.search.SearchLocale;
import tw.edu.nccu.beatgoogle.search.SearchProvider;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;

/** The site's topic (職涯 / career, the default settings) is added to every search. */
@SpringBootTest
@AutoConfigureMockMvc
class SearchTopicTest {

    static final List<String> SENT = new CopyOnWriteArrayList<>();

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws Exception {
        Path dir = Files.createTempDirectory("beatgoogle-topic-test");
        registry.add("beatgoogle.cache-dir", dir::toString);
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        PageFetcher fakePageFetcher() {
            return new FakePageFetcher()
                    .html("https://jobs.tw/", "<title>工程師 職涯</title><p>工程師 職涯 規劃</p>")
                    .html("https://news.tw/", "<title>工程師 新聞</title><p>工程師 工程師 工程師</p>")
                    .html("https://sinopac-wiki.tw/", "<title>永豐金控 職涯 百科</title><p>永豐金控 職涯 永豐金控 職涯 永豐金控</p>")
                    .html("https://sinopac-bank.tw/careers", "<title>永豐銀行 人才招募</title><p>歡迎應徵最新職缺</p>")
                    .html("https://career.example/", "<title>AI careers</title><p>ai career ai career</p>");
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
                    SENT.add(query);
                    if (locale == SearchLocale.EN) {
                        return ProviderResult.of(List.of(new SearchHit(1, "https://career.example/", "c", "")));
                    }
                    if (query.contains("永豐金控")) {
                        return ProviderResult.of(List.of(
                                new SearchHit(1, "https://sinopac-wiki.tw/", "永豐金控", ""),
                                new SearchHit(2, "https://sinopac-bank.tw/careers", "永豐銀行 人才招募", "")));
                    }
                    return ProviderResult.of(List.of(new SearchHit(1, "https://news.tw/", "n", ""),
                            new SearchHit(2, "https://jobs.tw/", "j", "")));
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void chineseQueryIsSentWithTheTopicAndPagesWithoutItScoreLess() throws Exception {
        // jobs: title 工程師 職涯 (3+3), body 工程師 職涯 (1+1) -> 8, coverage 1 -> 8
        // news: title 工程師 (3), body 工程師 x3 -> 6, no 職涯 -> coverage 0.5 -> 3
        mvc.perform(get("/api/search").param("q", "工程師"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("工程師 職涯"))
                .andExpect(jsonPath("$.topic").value("職涯"))
                .andExpect(jsonPath("$.locale").value("ZH_TW"))
                .andExpect(jsonPath("$.keywords[1].text").value("職涯"))
                .andExpect(jsonPath("$.results[0].url").value("https://jobs.tw/"))
                .andExpect(jsonPath("$.results[0].score").value(8.0))
                .andExpect(jsonPath("$.results[1].url").value("https://news.tw/"))
                .andExpect(jsonPath("$.results[1].coverage").value(0.5))
                .andExpect(jsonPath("$.results[1].score").value(3.0));
        assertThat(SENT).contains("工程師 職涯");
    }

    @Test
    void simplifiedTopicTypedByTheUserIsNotAddedAgain() throws Exception {
        mvc.perform(get("/api/search").param("q", "职涯 AI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keywords.length()").value(2))
                .andExpect(jsonPath("$.topic").value("職涯"));
        assertThat(SENT).contains("职涯 AI");
    }

    @Test
    void englishQueryGetsTheEnglishTopicAndStaysOnGoogleCom() throws Exception {
        mvc.perform(get("/api/search").param("q", "ai engineer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("ai engineer career"))
                .andExpect(jsonPath("$.topic").value("career"))
                .andExpect(jsonPath("$.locale").value("EN"));
    }

    @Test
    void topicDoesNotCountTowardTheKeywordLimit() throws Exception {
        mvc.perform(get("/api/search").param("q", "a1 a2 a3 a4 a5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keywords.length()").value(6));
    }

    @Test
    void companySearchPinsRelatedJobOpeningsAtTheTopAndShowsBadge() throws Exception {
        mvc.perform(get("/api/search").param("q", "永豐金控"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("永豐金控 職涯"))
                .andExpect(jsonPath("$.results[0].url").value("https://sinopac-bank.tw/careers"))
                .andExpect(jsonPath("$.results[0].jobMatch").value(true))
                .andExpect(jsonPath("$.results[1].url").value("https://sinopac-wiki.tw/"))
                .andExpect(jsonPath("$.results[1].jobMatch").value(false));

        String html = mvc.perform(get("/").param("q", "永豐金控"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("職缺優先");
        assertThat(html.indexOf("sinopac-bank.tw/careers")).isLessThan(html.indexOf("sinopac-wiki.tw/"));
    }

    @Test
    void pageShowsTheTopic() throws Exception {
        String html = mvc.perform(get("/").param("q", "AI 工程師"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("主題 <b>職涯</b>").contains("<b>AI 工程師 職涯</b>");
    }
}
