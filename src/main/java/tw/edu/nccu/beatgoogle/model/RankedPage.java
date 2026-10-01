package tw.edu.nccu.beatgoogle.model;

import java.util.Map;

/**
 * One page in a ranking.
 *
 * @param rank         1-based position in our ranking
 * @param url          the page URL
 * @param title        the page title
 * @param score        our score
 * @param counts       keyword text to its counts on this page
 * @param error        why the page could not be used, or {@code null}
 * @param originalRank position in Google's results (Stage 3), or {@code null}
 */
public record RankedPage(int rank, String url, String title, double score,
        Map<String, KeywordCount> counts, String error, Integer originalRank) {

    /** {@code originalRank - rank}: positive means we moved the page up; {@code null} if unknown. */
    public Integer rankChange() {
        return originalRank == null ? null : originalRank - rank;
    }
}
