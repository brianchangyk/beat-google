package tw.edu.nccu.beatgoogle.web;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tw.edu.nccu.beatgoogle.expand.RelatedTerm;
import tw.edu.nccu.beatgoogle.model.KeywordCount;
import tw.edu.nccu.beatgoogle.search.GoogleReranker;
import tw.edu.nccu.beatgoogle.search.Purpose;
import tw.edu.nccu.beatgoogle.search.QueryBudget;
import tw.edu.nccu.beatgoogle.search.RerankOutcome;
import tw.edu.nccu.beatgoogle.search.RerankedResult;
import tw.edu.nccu.beatgoogle.search.SearchException;
import tw.edu.nccu.beatgoogle.search.Topic;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Stage 5: the search page at {@code /} (Thymeleaf template {@code index.html}). */
@Controller
public class SearchPageController {

    /** One search as shown on the page. */
    public record PageSearch(String query, String topic, String locale, boolean fromCache, int googleResults, int pages,
            List<RelatedTerm> relatedTerms, String extraQuery, List<String> googleRelatedSearches,
            List<PageResult> results) {
    }

    /** One result as shown on the page (everything already turned into display text). */
    public record PageResult(int rank, String title, String url, String displayUrl, String score, String source,
            String change, String changeClass, String before, String counts, String snippet, String note) {

        static PageResult of(RerankedResult r) {
            String source;
            if (r.googleRank() != null) {
                source = "Google #" + r.googleRank();
            } else if (r.extraRank() != null) {
                source = "Extra search #" + r.extraRank();
            } else {
                source = "Found via Google " + r.foundVia().stream().map(n -> "#" + n).collect(Collectors.joining(", "));
            }
            String change = "";
            String changeClass = "";
            if (r.rankChange() != null) {
                int c = r.rankChange();
                change = c > 0 ? "↑" + c : c < 0 ? "↓" + (-c) : "=";
                changeClass = c > 0 ? "up" : c < 0 ? "down" : "same";
            }
            String before = r.rankBefore() == null || r.rankBefore() == r.rank() ? "" : "was #" + r.rankBefore();
            String note = r.usedSnippet() ? "Scored from Google's title and snippet (page: " + r.fetchError() + ")" : "";
            String title = r.title() == null || r.title().isBlank() ? displayUrl(r.url()) : r.title();
            return new PageResult(r.rank(), title, r.url(), displayUrl(r.url()), String.format(Locale.ROOT, "%.1f", r.score()),
                    source, change, changeClass, before, counts(r.counts()), r.snippet(), note);
        }

        private static String counts(Map<String, KeywordCount> counts) {
            return counts.entrySet().stream()
                    .filter(e -> e.getValue().total() > 0)
                    .map(e -> e.getKey() + " ×" + e.getValue().total())
                    .collect(Collectors.joining(" · "));
        }

        private static String displayUrl(String url) {
            String readable;
            try {
                readable = URLDecoder.decode(url, StandardCharsets.UTF_8); // show Chinese, not %E9%83%81
            } catch (IllegalArgumentException e) {
                readable = url;
            }
            readable = readable.replaceFirst("^https?://(www\\.)?", "");
            return readable.length() > 90 ? readable.substring(0, 89) + "…" : readable;
        }
    }

    private final QueryParser parser;
    private final GoogleReranker reranker;
    private final QueryBudget budget;
    private final Topic topic;

    public SearchPageController(QueryParser parser, GoogleReranker reranker, QueryBudget budget, Topic topic) {
        this.parser = parser;
        this.reranker = reranker;
        this.budget = budget;
        this.topic = topic;
    }

    /** The page; with {@code q} it also searches and shows the results. */
    @GetMapping("/")
    public String page(@RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean expand,
            @RequestParam(defaultValue = "false") boolean extraSearch, Model model) {
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("expand", expand || extraSearch);
        model.addAttribute("extraSearch", extraSearch);
        if (q != null && !q.isBlank()) {
            try {
                Topic.Applied applied = topic.apply(RequestInputs.keywords(parser, q), q);
                RerankOutcome outcome = reranker.rerank(applied.keywords(), applied.query(), Purpose.DEVELOPMENT,
                        false, expand, extraSearch);
                model.addAttribute("search", new PageSearch(outcome.search().query(),
                        applied.topic() == null ? null : applied.topic().display(),
                        outcome.search().locale() == tw.edu.nccu.beatgoogle.search.SearchLocale.ZH_TW
                                ? "google.com.tw" : "google.com",
                        outcome.search().fromCache(), outcome.googleResults(), outcome.results().size(),
                        outcome.relatedTerms(), outcome.extraQuery(), outcome.search().relatedSearches(),
                        outcome.results().stream().map(PageResult::of).toList()));
            } catch (IllegalArgumentException | SearchException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        int today = budget.remainingToday();
        model.addAttribute("leftToday", today == Integer.MAX_VALUE ? "no limit" : String.valueOf(today));
        model.addAttribute("leftMonth", budget.remainingThisMonth(Purpose.DEVELOPMENT));
        return "index";
    }
}
