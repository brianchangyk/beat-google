package tw.edu.nccu.beatgoogle.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Title and description of the Swagger / OpenAPI documentation ({@code /swagger-ui.html}). */
@Configuration
public class ApiDocsConfig {

    @Bean
    OpenAPI beatGoogleApi() {
        return new OpenAPI().info(new Info()
                .title("BeatGoogle API")
                .version("0.1")
                .description("""
                        A mini search engine for the NCCU Data Structures course project "Let's Beat Google!".
                        `/api/search` re-ranks real Google results (through SerpApi) by keyword appearances,
                        optionally with related terms learned from the top pages. `/api/pages` and `/api/sites`
                        rank pages or whole sites you give (only in the local version).
                        Chinese (Traditional and Simplified) and English keywords work.
                        A new search uses one of the limited SerpApi searches; repeated searches are free."""));
    }
}
