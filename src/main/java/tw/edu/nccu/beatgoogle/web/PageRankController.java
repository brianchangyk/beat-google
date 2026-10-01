package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.RankedPage;
import tw.edu.nccu.beatgoogle.rank.PageRanker;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Stage 1 API: rank a list of URLs by keywords. */
@RestController
@RequestMapping("/api")
@ConditionalOnProperty(name = "beatgoogle.web.url-apis-enabled", havingValue = "true", matchIfMissing = true)
@Tag(name = "Pages (local only)", description = "Stage 1: rank URLs you give. Off in the online version.")
public class PageRankController {

    static final int MAX_URLS = 20;

    /** JSON body of {@code POST /api/pages}; {@code refresh} may be left out (= false). */
    public record PageRankRequest(String keywords, List<String> urls, Boolean refresh) {
    }

    /** The parsed keywords and the ranked pages. */
    public record PageRankResponse(List<Keyword> keywords, List<RankedPage> results) {
    }

    private final QueryParser parser;
    private final PageRanker ranker;

    public PageRankController(QueryParser parser, PageRanker ranker) {
        this.parser = parser;
        this.ranker = ranker;
    }

    /** {@code GET /api/pages?keywords=ai agent&urls=URL1,URL2&refresh=false} */
    @GetMapping("/pages")
    @Operation(summary = "Rank pages by keywords",
            description = "Downloads each URL and ranks it by score = Σ weight × (3 × title count + body count). "
                    + "Failed pages get score 0 and an error. No search quota is used.")
    public PageRankResponse get(
            @Parameter(description = "Keywords (as in /api/search)", example = "ai agent")
            @RequestParam(required = false) String keywords,
            @Parameter(description = "Up to 20 URLs, comma-separated", example = "https://example.com/")
            @RequestParam(required = false) List<String> urls,
            @Parameter(description = "Download again instead of using the page cache")
            @RequestParam(defaultValue = "false") boolean refresh) {
        return rank(keywords, urls, refresh);
    }

    /** {@code POST /api/pages} with {@code {"keywords": "...", "urls": [...], "refresh": false}} */
    @PostMapping("/pages")
    @Operation(summary = "Rank pages by keywords (JSON body)", description = "Same as GET /api/pages.")
    public PageRankResponse post(@RequestBody PageRankRequest request) {
        return rank(request.keywords(), request.urls(), Boolean.TRUE.equals(request.refresh()));
    }

    private PageRankResponse rank(String query, List<String> urls, boolean refresh) {
        List<Keyword> keywords = RequestInputs.keywords(parser, query);
        List<String> cleaned = RequestInputs.urls(urls, MAX_URLS, "URLs");
        return new PageRankResponse(keywords, ranker.rank(keywords, cleaned, refresh));
    }
}
