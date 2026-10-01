package tw.edu.nccu.beatgoogle.web;

import java.util.List;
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
    public PageRankResponse get(@RequestParam(required = false) String keywords,
            @RequestParam(required = false) List<String> urls,
            @RequestParam(defaultValue = "false") boolean refresh) {
        return rank(keywords, urls, refresh);
    }

    /** {@code POST /api/pages} with {@code {"keywords": "...", "urls": [...], "refresh": false}} */
    @PostMapping("/pages")
    public PageRankResponse post(@RequestBody PageRankRequest request) {
        return rank(request.keywords(), request.urls(), Boolean.TRUE.equals(request.refresh()));
    }

    private PageRankResponse rank(String query, List<String> urls, boolean refresh) {
        List<Keyword> keywords = parser.parse(query);
        if (keywords.isEmpty()) {
            throw new IllegalArgumentException("no keywords given");
        }
        List<String> cleaned = urls == null ? List.of()
                : urls.stream().map(String::strip).filter(u -> !u.isEmpty()).toList();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("no URLs given");
        }
        if (cleaned.size() > MAX_URLS) {
            throw new IllegalArgumentException("at most " + MAX_URLS + " URLs per request");
        }
        return new PageRankResponse(keywords, ranker.rank(keywords, cleaned, refresh));
    }
}
