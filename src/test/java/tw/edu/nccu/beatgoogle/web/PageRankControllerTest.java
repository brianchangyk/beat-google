package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;

@SpringBootTest
@AutoConfigureMockMvc
class PageRankControllerTest {

    @TestConfiguration
    static class FakeWeb {
        @Bean
        @Primary
        PageFetcher fakePageFetcher() {
            return new FakePageFetcher()
                    .fixture("https://zh.test/hant", "zh_hant_utf8.html")
                    .fixture("https://zh.test/hans", "zh_hans_utf8.html")
                    .fixture("https://en.test/normal", "en_normal.html");
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void getWithChineseKeywords() throws Exception {
        String json = mvc.perform(get("/api/pages")
                        .param("keywords", "机器学习，代理")
                        .param("urls", "https://en.test/normal,https://zh.test/hant,https://zh.test/hans,https://dead.test/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keywords[0].text").value("機器學習"))
                .andExpect(jsonPath("$.keywords[1].text").value("代理"))
                .andExpect(jsonPath("$.keywords[0].display").value("机器学习"))   // as typed
                .andExpect(jsonPath("$.results[0].rank").value(1))
                .andExpect(jsonPath("$.results[0].url").value("https://zh.test/hant"))
                .andExpect(jsonPath("$.results[0].counts['机器学习'].title").value(1))
                .andExpect(jsonPath("$.results[0].counts['机器学习'].body").value(4))
                .andExpect(jsonPath("$.results[3].error").value("HTTP 404"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json).contains("機器學習入門"); // Chinese is sent as-is, not as \\u escapes
    }

    @Test
    void postWithJsonBody() throws Exception {
        mvc.perform(post("/api/pages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keywords\": \"ai:2 agent\", \"urls\": [\"https://en.test/normal\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keywords[0].weight").value(2.0))
                .andExpect(jsonPath("$.results[0].score").value(19.0)); // 2*(3+4) + (0+5)
    }

    @Test
    void postWithRefresh() throws Exception {
        mvc.perform(post("/api/pages").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keywords\": \"ai\", \"urls\": [\"https://en.test/normal\"], \"refresh\": true}"))
                .andExpect(status().isOk());
    }

    @Test
    void missingOrEmptyKeywordsGive400() throws Exception {
        mvc.perform(get("/api/pages").param("urls", "https://en.test/normal"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/pages").param("keywords", " ，、 ").param("urls", "https://en.test/normal"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("no keywords given"));
    }

    @Test
    void missingUrlsGive400() throws Exception {
        mvc.perform(get("/api/pages").param("keywords", "ai"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tooManyUrlsGive400() throws Exception {
        String urls = String.join(",", java.util.Collections.nCopies(21, "https://en.test/normal"));
        mvc.perform(get("/api/pages").param("keywords", "ai").param("urls", urls))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("at most 20 URLs per request"));
    }

    @Test
    void invalidWeightGives400() throws Exception {
        mvc.perform(get("/api/pages").param("keywords", "ai:0").param("urls", "https://en.test/normal"))
                .andExpect(status().isBadRequest());
    }
}
