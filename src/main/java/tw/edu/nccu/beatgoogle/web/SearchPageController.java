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
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * Stage 5: the search page at {@code /} (Thymeleaf template {@code index.html}), in Traditional
 * Chinese. Simplified Chinese from result pages and Google is shown in Traditional Chinese.
 */
@Controller
public class SearchPageController {

    /** One search as shown on the page. */
    public record PageSearch(String query, String topic, String locale, boolean fromCache, int googleResults, int pages,
            List<RelatedTerm> relatedTerms, String extraQuery, List<String> googleRelatedSearches,
            List<PageResult> results) {
    }

    /** One result as shown on the page (everything already turned into display text, Simplified shown as Traditional). */
    public record PageResult(int rank, String title, String url, String displayUrl, String score, int bar,
            String source, String change, String changeClass, String before, String counts, String snippet,
            String note) {

        /** @param maxScore the highest score of the list, for the score bar (0–100 % of it) */
        static PageResult of(RerankedResult r, double maxScore) {
            String source;
            if (r.googleRank() != null) {
                source = "Google #" + r.googleRank();
            } else if (r.extraRank() != null) {
                source = "延伸搜尋 #" + r.extraRank();
            } else {
                source = "經由 Google " + r.foundVia().stream().map(n -> "#" + n).collect(Collectors.joining(", ")) + " 找到";
            }
            String change = "";
            String changeClass = "";
            if (r.rankChange() != null) {
                int c = r.rankChange();
                change = c > 0 ? "↑" + c : c < 0 ? "↓" + (-c) : "=";
                changeClass = c > 0 ? "up" : c < 0 ? "down" : "same";
            }
            String before = r.rankBefore() == null || r.rankBefore() == r.rank() ? "" : "原 #" + r.rankBefore();
            String note = r.usedSnippet() ? "無法讀取此頁（" + r.fetchError() + "），改用 Google 的標題與摘要評分" : "";
            String title = r.title() == null || r.title().isBlank() ? displayUrl(r.url()) : TextNormalizer.toTraditional(r.title());
            int bar = maxScore > 0 ? (int) Math.round(100 * r.score() / maxScore) : 0;
            return new PageResult(r.rank(), title, r.url(), displayUrl(r.url()), String.format(Locale.ROOT, "%.1f", r.score()),
                    bar, source, change, changeClass, before, counts(r.counts()), TextNormalizer.toTraditional(r.snippet()), note);
        }

        private static String counts(Map<String, KeywordCount> counts) {
            return counts.entrySet().stream()
                    .filter(e -> e.getValue().total() > 0)
                    .map(e -> TextNormalizer.toTraditional(e.getKey()) + " ×" + e.getValue().total())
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
                double maxScore = maxScore(outcome);
                model.addAttribute("search", new PageSearch(outcome.search().query(),
                        applied.topic() == null ? null : applied.topic().display(),
                        outcome.search().locale() == tw.edu.nccu.beatgoogle.search.SearchLocale.ZH_TW
                                ? "google.com.tw" : "google.com",
                        outcome.search().fromCache(), outcome.googleResults(), outcome.results().size(),
                        outcome.relatedTerms(), outcome.extraQuery(),
                        outcome.search().relatedSearches().stream().map(TextNormalizer::toTraditional).toList(),
                        outcome.results().stream().map(r -> PageResult.of(r, maxScore)).toList()));
            } catch (IllegalArgumentException | SearchException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        int today = budget.remainingToday();
        model.addAttribute("leftToday", today == Integer.MAX_VALUE ? "無上限" : String.valueOf(today));
        model.addAttribute("leftMonth", budget.remainingThisMonth(Purpose.DEVELOPMENT));
        return "index";
    }

    private static double maxScore(RerankOutcome outcome) {
        double max = 0;
        for (RerankedResult r : outcome.results()) {
            max = Math.max(max, r.score());
        }
        return max;
    }
}
