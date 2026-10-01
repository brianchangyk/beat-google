package tw.edu.nccu.beatgoogle.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** The online version runs with {@code beatgoogle.web.url-apis-enabled=false} (set in the Dockerfile). */
@SpringBootTest(properties = "beatgoogle.web.url-apis-enabled=false")
@AutoConfigureMockMvc
class UrlApisSwitchTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void urlApisAreGoneWhenSwitchedOff() throws Exception {
        mvc.perform(get("/api/pages").param("keywords", "ai").param("urls", "http://127.0.0.1/"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/sites").param("keywords", "ai").param("urls", "http://127.0.0.1/"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theyAreAlsoHiddenFromTheApiDocs() throws Exception {
        String docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        // the documented endpoints ("paths") no longer include them (the description text may mention them)
        assertThat(docs).contains("\"/api/search\":").doesNotContain("\"/api/pages\":", "\"/api/sites\":");
    }
}
