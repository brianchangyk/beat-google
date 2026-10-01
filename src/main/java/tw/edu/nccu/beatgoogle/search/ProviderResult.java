package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.SearchHit;

/**
 * What a search provider returns.
 *
 * @param hits            the results in the engine's order
 * @param relatedSearches the engine's own "related searches" (Google's 相關搜尋), kept only to
 *                        compare with our related terms; may be empty
 */
public record ProviderResult(List<SearchHit> hits, List<String> relatedSearches) {

    public ProviderResult {
        hits = hits == null ? List.of() : List.copyOf(hits);
        relatedSearches = relatedSearches == null ? List.of() : List.copyOf(relatedSearches);
    }

    /** Results without related searches. */
    public static ProviderResult of(List<SearchHit> hits) {
        return new ProviderResult(hits, List.of());
    }
}
