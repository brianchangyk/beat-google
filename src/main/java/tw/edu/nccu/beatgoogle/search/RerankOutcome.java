package tw.edu.nccu.beatgoogle.search;

import java.util.List;

/**
 * The search that was made and the ranked pages.
 *
 * @param search        the search (query, locale, Google's hits, cache)
 * @param googleResults how many different pages Google returned
 * @param results       Google's results and the pages found through them, best first
 */
public record RerankOutcome(SearchOutcome search, int googleResults, List<RerankedResult> results) {
}
