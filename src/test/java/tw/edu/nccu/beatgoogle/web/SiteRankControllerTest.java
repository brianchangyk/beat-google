package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.support.FakePageFetcher;

@SpringBootTest
@AutoConfigureMockMvc
class SiteRankControllerTest {

    @TestConfiguration
    static class FakeWeb {
        @Bean
        @Primary
        PageFetcher fakePageFetcher() {
            return new FakePageFetcher()
                    .html("https://zh.test/", "<title>機器學習教室</title><p>機器學習</p><a href=\"/課程\">課程</a>")
                    .html("https://zh.test/%E8%AA%B2%E7%A8%8B", "<title>課程</title><p>机器学习 机器学习</p>")
                    .html("https://en.test/", "<title>Home</title><p>nothing</p>");
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void ranksSitesAndReturnsTheTree() throws Exception {
        String json = mvc.perform(get("/api/sites")
                        .param("keywords", "机器学习")
                        .param("urls", "https://en.test/,https://zh.test/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keywords[0].text").value("機器學習"))
                .andExpect(jsonPath("$.results[0].rootUrl").value("https://zh.test/"))
                .andExpect(jsonPath("$.results[0].score").value(4.2)) // best: home 4 + 0.1 x 課程 2
                .andExpect(jsonPath("$.results[0].bestPageScore").value(4.0))
                .andExpect(jsonPath("$.results[0].totalScore").value(6.0)) // home 3*1+1 = 4, 課程 0*3+2 = 2
                .andExpect(jsonPath("$.results[0].pages").value(2))
                .andExpect(jsonPath("$.results[0].tree.title").value("機器學習教室"))
                .andExpect(jsonPath("$.results[0].tree.ownScore").value(4.0))
                .andExpect(jsonPath("$.results[0].tree.nodeScore").value(6.0))
                .andExpect(jsonPath("$.results[0].tree.children[0].url").value("https://zh.test/%E8%AA%B2%E7%A8%8B"))
                .andExpect(jsonPath("$.results[0].tree.children[0].counts['機器學習'].body").value(2))
                .andExpect(jsonPath("$.results[1].score").value(0.0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(json).contains("\"printedTree\"").contains("機器學習:2").doesNotContain("\"body\":\"");
    }

    @Test
    void siteScoreParameterChoosesTheMode() throws Exception {
        mvc.perform(get("/api/sites").param("keywords", "机器学习").param("urls", "https://zh.test/")
                        .param("siteScore", "sum"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteScore").value("sum"))
                .andExpect(jsonPath("$.results[0].score").value(6.0));
        mvc.perform(get("/api/sites").param("keywords", "机器学习").param("urls", "https://zh.test/")
                        .param("siteScore", "nonsense"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("siteScore must be 'best' or 'sum'"));
    }

    @Test
    void badInputGives400() throws Exception {
        mvc.perform(get("/api/sites").param("urls", "https://en.test/")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/sites").param("keywords", "ai")).andExpect(status().isBadRequest());
        String urls = String.join(",", Collections.nCopies(11, "https://en.test/"));
        mvc.perform(get("/api/sites").param("keywords", "ai").param("urls", urls))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("at most 10 sites per request"));
    }
}
