package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import java.util.Map;
import tw.edu.nccu.beatgoogle.model.KeywordCount;

/**
 * One page in our ranking: one of Google's results, a page we found through one (a same-site
 * page a Google result links to), or (with the Stage 4 extra search) a result of the second search.
 *
 * @param rank       our rank (1 = best)
 * @param url        the page URL
 * @param title      the page title (Google's title for Google results we could not read)
 * @param score      {@code ownScore × coverage}
 * @param ownScore   the Stage 1 score of the page (with expansion: typed keywords + related terms × 0.5)
 * @param coverage   share of the typed keywords on the page (1 = all of them)
 * @param counts     keyword or related term (as shown) to its counts on the page
 * @param googleRank Google's rank if the page is one of Google's results, else {@code null}
 * @param foundVia   the Google ranks whose small tree contained this page
 * @param snippet    Google's snippet (search results only, else empty)
 * @param fetchError why a search result could not be read ({@code null} if it could); then
 *                   Google's title and snippet were scored instead
 * @param rankBefore with expansion: the rank before expansion ({@code null} without expansion,
 *                   or for pages only the extra search found)
 * @param extraRank  the rank in the extra search (Stage 4), else {@code null}
 * @param jobMatch   {@code true} if the page is a job opening related to the searched company
 *                   (or its group subsidiaries) and was pinned to the top
 */
public record RerankedResult(int rank, String url, String title, double score, double ownScore, double coverage,
        Map<String, KeywordCount> counts, Integer googleRank, List<Integer> foundVia, String snippet,
        String fetchError, Integer rankBefore, Integer extraRank, boolean jobMatch) {

    /** {@code googleRank - rank} for Google results (positive = we moved it up), else {@code null}. */
    public Integer rankChange() {
        return googleRank == null ? null : googleRank - rank;
    }

    /** {@code true} if the page is one of Google's results. */
    public boolean fromGoogle() {
        return googleRank != null;
    }

    /** {@code true} if the page was blocked or empty and Google's title + snippet were scored instead. */
    public boolean usedSnippet() {
        return fetchError != null;
    }
}
