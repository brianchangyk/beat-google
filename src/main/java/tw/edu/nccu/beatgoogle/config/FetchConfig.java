package tw.edu.nccu.beatgoogle.config;

import java.nio.file.Path;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tw.edu.nccu.beatgoogle.fetch.CachedPageFetcher;
import tw.edu.nccu.beatgoogle.fetch.HtmlParser;
import tw.edu.nccu.beatgoogle.fetch.JsoupPageFetcher;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;

/** Wires the page fetcher: polite jsoup downloads behind a file cache. */
@Configuration
public class FetchConfig {

    @Bean
    PageFetcher pageFetcher(BeatGoogleProperties properties, HtmlParser parser) {
        PageFetcher jsoup = new JsoupPageFetcher(properties.crawl(), parser);
        return new CachedPageFetcher(jsoup, Path.of(properties.cacheDir(), "pages"));
    }
}
