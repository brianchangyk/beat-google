package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import java.util.Map;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tw.edu.nccu.beatgoogle.expand.RelatedTerm;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.search.GoogleReranker;
import tw.edu.nccu.beatgoogle.search.Purpose;
import tw.edu.nccu.beatgoogle.search.QueryBudget;
import tw.edu.nccu.beatgoogle.search.RerankOutcome;
import tw.edu.nccu.beatgoogle.search.RerankedResult;
import tw.edu.nccu.beatgoogle.search.SearchLocale;
import tw.edu.nccu.beatgoogle.search.Topic;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Stage 3 API: Google's results and the pages they lead to, in one list ranked by our score. */
@RestController
@RequestMapping("/api")
@Tag(name = "Search", description = "Re-rank Google's results (Stages 3 and 4)")
public class SearchController {

    /** The search that was made, the related terms (Stage 4) and the ranked pages. */
    public record SearchResponse(
            @Schema(description = "What was sent to Google: as typed, plus the topic (for a cached search: the first wording)")
            String query,
            @Schema(description = "Your keywords (and the topic): display = as typed, text = matching form, weight")
            List<Keyword> keywords,
            @Schema(description = "The site's topic, added to every search (e.g. 職涯); null if there is none")
            String topic,
            @Schema(description = "ZH_TW = google.com.tw (any keyword with Chinese), EN = google.com") SearchLocale locale,
            @Schema(description = "true = no paid search was needed (searched before, or a saved search)") boolean fromCache,
            @Schema(description = "Paid searches still allowed now (the smaller of today and this month)") int searchesLeft,
            @Schema(description = "Paid searches still allowed today for the whole site") int searchesLeftToday,
            @Schema(description = "How many different pages Google returned") int googleResults,
            @Schema(description = "With expand: related terms learned from the top pages, best first") List<RelatedTerm> relatedTerms,
            @Schema(description = "With extraSearch: the second query sent to Google, else null") String extraQuery,
            @Schema(description = "Google's own related searches (for comparison only, not used for ranking)")
            List<String> googleRelatedSearches,
            @Schema(description = "The ranked pages, best first") List<ResultView> results) {
    }

    /**
     * One page: our rank and score; Google's rank and the change (Google results only); the
     * Google results it was found through.
     */
    public record ResultView(
            @Schema(description = "Our position (1 = best)") int rank,
            @Schema(description = "The page address (Chinese is percent-encoded)") String url,
            @Schema(description = "The page title (Google's title if we could not read the page)") String title,
            @Schema(description = "What the list is sorted by: own score × coverage") double score,
            @Schema(description = "Σ weight × (3 × title count + body count); related terms count 0.5") double ownScore,
            @Schema(description = "Share of your keywords on the page (1 = all of them)") double coverage,
            @Schema(description = "Per keyword or related term: appearances in the title and the body")
            Map<String, KeywordCount> counts,
            @Schema(description = "Google's position if the page is one of Google's results, else null") Integer googleRank,
            @Schema(description = "googleRank − rank (positive = we moved it up); null if not a Google result")
            Integer rankChange,
            @Schema(description = "The Google results whose pages led us here") List<Integer> foundVia,
            @Schema(description = "Google's summary text (search results only)") String snippet,
            @Schema(description = "true = the page was blocked, empty or too slow, so Google's title + snippet were scored")
            boolean usedSnippet,
            @Schema(description = "Why the page could not be read (e.g. HTTP 403), else null") String fetchError,
            @Schema(description = "With expand: the rank before expansion (null for pages only the extra search found)")
            Integer rankBefore,
            @Schema(description = "The page's position in the extra search, else null") Integer extraRank,
            @Schema(description = "true = job opening related to the searched company (or its group), pinned to the top")
            boolean jobMatch) {
        static ResultView of(RerankedResult r) {
            return new ResultView(r.rank(), r.url(), r.title(), r.score(), r.ownScore(), r.coverage(), r.counts(),
                    r.googleRank(), r.rankChange(), r.foundVia(), r.snippet(), r.usedSnippet(), r.fetchError(),
                    r.rankBefore(), r.extraRank(), r.jobMatch());
        }
    }

    private final QueryParser parser;
    private final GoogleReranker reranker;
    private final QueryBudget budget;
    private final Topic topic;

    public SearchController(QueryParser parser, GoogleReranker reranker, QueryBudget budget, Topic topic) {
        this.parser = parser;
        this.reranker = reranker;
        this.budget = budget;
        this.topic = topic;
    }

    /**
     * {@code GET /api/search?q=台積電 法說會&expand=false&extraSearch=false&refresh=false}.
     * {@code expand}: learn related terms and rank again (no extra search);
     * {@code extraSearch}: also search once more with the top 2 related terms (1 more search).
     */
    @GetMapping("/search")
    @Operation(summary = "Search Google and re-rank the results",
            description = "Gets Google's results through SerpApi, adds each result's 5 most promising same-site pages, "
                    + "and ranks all pages by score = keyword score × keyword coverage. The site's topic (e.g. 職涯) is added to every query (at most 3 pages per site first). "
                    + "A new query uses 1 search (2 with extraSearch); repeating it is free. "
                    + "Errors: 400 bad input, 429 no searches left, 502 SerpApi failed, 503 no API key.")
    public SearchResponse search(
            @Parameter(description = "Keywords, separated by spaces, full-width spaces, , ，、; \"quotes\" keep a phrase; "
                    + "word:2 gives a weight. At most 5 keywords and 100 characters.", example = "郁方 政大")
            @RequestParam(required = false) String q,
            @Parameter(description = "Learn related terms from the top pages and rank again with them (no extra search)")
            @RequestParam(defaultValue = "false") boolean expand,
            @Parameter(description = "Also search Google once more with your query + the top 2 related terms "
                    + "(1 more search; turns expand on)")
            @RequestParam(defaultValue = "false") boolean extraSearch,
            @Parameter(description = "Download the pages again instead of using the page cache (never pays for a search)")
            @RequestParam(defaultValue = "false") boolean refresh) {
        Topic.Applied applied = topic.apply(RequestInputs.keywords(parser, q), q);
        RerankOutcome outcome = reranker.rerank(applied.keywords(), applied.query(), Purpose.DEVELOPMENT, refresh,
                expand, extraSearch, applied.topic());
        return new SearchResponse(outcome.search().query(), applied.keywords(),
                applied.topic() == null ? null : applied.topic().display(), outcome.search().locale(),
                outcome.search().fromCache(), budget.remaining(Purpose.DEVELOPMENT), budget.remainingToday(),
                outcome.googleResults(),
                outcome.relatedTerms(), outcome.extraQuery(), outcome.search().relatedSearches(),
                outcome.results().stream().map(ResultView::of).toList());
    }
}
