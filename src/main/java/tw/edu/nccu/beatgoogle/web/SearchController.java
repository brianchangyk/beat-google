package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import java.util.Map;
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
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Stage 3 API: Google's results and the pages they lead to, in one list ranked by our score. */
@RestController
@RequestMapping("/api")
public class SearchController {

    /** The search that was made, the related terms (Stage 4) and the ranked pages. */
    public record SearchResponse(String query, List<Keyword> keywords, SearchLocale locale, boolean fromCache,
            int searchesLeft, int googleResults, List<RelatedTerm> relatedTerms, String extraQuery,
            List<String> googleRelatedSearches, List<ResultView> results) {
    }

    /**
     * One page: our rank and score; Google's rank and the change (Google results only); the
     * Google results it was found through.
     */
    public record ResultView(int rank, String url, String title, double score, double ownScore, double coverage,
            Map<String, KeywordCount> counts, Integer googleRank, Integer rankChange, List<Integer> foundVia,
            String snippet, boolean usedSnippet, String fetchError, Integer rankBefore, Integer extraRank) {
        static ResultView of(RerankedResult r) {
            return new ResultView(r.rank(), r.url(), r.title(), r.score(), r.ownScore(), r.coverage(), r.counts(),
                    r.googleRank(), r.rankChange(), r.foundVia(), r.snippet(), r.usedSnippet(), r.fetchError(),
                    r.rankBefore(), r.extraRank());
        }
    }

    private final QueryParser parser;
    private final GoogleReranker reranker;
    private final QueryBudget budget;

    public SearchController(QueryParser parser, GoogleReranker reranker, QueryBudget budget) {
        this.parser = parser;
        this.reranker = reranker;
        this.budget = budget;
    }

    /**
     * {@code GET /api/search?q=台積電 法說會&expand=false&extraSearch=false&refresh=false}.
     * {@code expand}: learn related terms and rank again (no extra search);
     * {@code extraSearch}: also search once more with the top 2 related terms (1 more search).
     */
    @GetMapping("/search")
    public SearchResponse search(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean expand,
            @RequestParam(defaultValue = "false") boolean extraSearch,
            @RequestParam(defaultValue = "false") boolean refresh) {
        List<Keyword> keywords = RequestInputs.keywords(parser, q);
        RerankOutcome outcome = reranker.rerank(keywords, q, Purpose.DEVELOPMENT, refresh, expand, extraSearch);
        return new SearchResponse(outcome.search().query(), keywords, outcome.search().locale(),
                outcome.search().fromCache(), budget.remaining(Purpose.DEVELOPMENT), outcome.googleResults(),
                outcome.relatedTerms(), outcome.extraQuery(), outcome.search().relatedSearches(),
                outcome.results().stream().map(ResultView::of).toList());
    }
}
