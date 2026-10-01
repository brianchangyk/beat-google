package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.SearchHit;

/**
 * Search results as stored on disk: in the cache ({@code cache/search/}) and in
 * {@code eval/search_results/} (committed, replayable with {@link FileSearchProvider}).
 */
public record SavedSearch(String query, String provider, SearchLocale locale, String collectedAt,
        List<SearchHit> hits, List<String> relatedSearches) {

    public SavedSearch {
        relatedSearches = relatedSearches == null ? List.of() : relatedSearches; // older files have none
    }
}
