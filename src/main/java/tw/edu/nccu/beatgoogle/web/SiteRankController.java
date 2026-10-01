package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.model.RankedSite;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.model.WebNode;
import tw.edu.nccu.beatgoogle.rank.SiteRanker;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Stage 2 API: rank whole sites (start page + sub-pages) by keywords. */
@RestController
@RequestMapping("/api")
public class SiteRankController {

    static final int MAX_SITES = 10;

    /** The parsed keywords, the site score mode used ("best" or "sum") and the ranked sites. */
    public record SiteRankResponse(List<Keyword> keywords, String siteScore, List<SiteView> results) {
    }

    /**
     * One ranked site with its tree, as JSON and as printed text. {@code score} is the site
     * score of the chosen mode; {@code bestPageScore} and {@code totalScore} show both inputs.
     */
    public record SiteView(int rank, String rootUrl, double score, double bestPageScore, double totalScore,
            int pages, String printedTree, NodeView tree) {
        static SiteView of(RankedSite site) {
            WebNode root = site.tree().getRoot();
            return new SiteView(site.rank(), site.rootUrl(), site.score(), root.getBestScore(),
                    root.getNodeScore(), site.pages(), site.tree().print(), NodeView.of(root));
        }
    }

    /** One page of a site tree (without the page text, to keep the JSON small). */
    public record NodeView(String url, String title, int depth, Map<String, KeywordCount> counts,
            double ownScore, double nodeScore, String error, List<NodeView> children) {
        static NodeView of(WebNode node) {
            return new NodeView(node.getPage().url(), node.getPage().title(), node.getDepth(), node.getCounts(),
                    node.getOwnScore(), node.getNodeScore(), node.getPage().error(),
                    node.getChildren().stream().map(NodeView::of).toList());
        }
    }

    private final QueryParser parser;
    private final SiteRanker ranker;

    public SiteRankController(QueryParser parser, SiteRanker ranker) {
        this.parser = parser;
        this.ranker = ranker;
    }

    /** {@code GET /api/sites?keywords=ai agent&urls=SITE1,SITE2&siteScore=best|sum&refresh=false} */
    @GetMapping("/sites")
    public SiteRankResponse get(@RequestParam(required = false) String keywords,
            @RequestParam(required = false) List<String> urls,
            @RequestParam(required = false) String siteScore,
            @RequestParam(defaultValue = "false") boolean refresh) {
        List<Keyword> parsed = RequestInputs.keywords(parser, keywords);
        List<String> sites = RequestInputs.urls(urls, MAX_SITES, "sites");
        SiteScoreMode mode = siteScore == null ? ranker.defaultMode() : parseMode(siteScore);
        List<SiteView> results = ranker.rank(parsed, sites, refresh, mode).stream().map(SiteView::of).toList();
        return new SiteRankResponse(parsed, mode.name().toLowerCase(Locale.ROOT), results);
    }

    private static SiteScoreMode parseMode(String value) {
        try {
            return SiteScoreMode.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("siteScore must be 'best' or 'sum'");
        }
    }
}
