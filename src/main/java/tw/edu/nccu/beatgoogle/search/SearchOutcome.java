package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.SearchHit;

/**
 * The result of one search.
 *
 * @param query       the text sent to Google
 * @param locale      Taiwan or English Google
 * @param provider    {@code serpapi} or {@code file}
 * @param collectedAt when the results were fetched from the provider (ISO-8601)
 * @param hits        the results in Google's order
 * @param fromCache   {@code true} if no paid search was needed
 * @param relatedSearches Google's "related searches" (for comparison only; may be empty)
 */
public record SearchOutcome(String query, SearchLocale locale, String provider, String collectedAt,
        List<SearchHit> hits, boolean fromCache, List<String> relatedSearches) {
}
