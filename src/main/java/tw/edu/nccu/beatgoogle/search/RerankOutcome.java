package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.expand.RelatedTerm;

/**
 * The search that was made and the ranked pages.
 *
 * @param search        the search (query, locale, Google's hits, cache, Google's related searches)
 * @param googleResults how many different pages Google returned
 * @param results       the ranked pages, best first
 * @param relatedTerms  with expansion: the related terms learned from the top pages, best first
 * @param extraQuery    with the extra search: the query sent to Google the second time, else {@code null}
 */
public record RerankOutcome(SearchOutcome search, int googleResults, List<RerankedResult> results,
        List<RelatedTerm> relatedTerms, String extraQuery) {
}
