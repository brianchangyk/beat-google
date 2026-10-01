package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.SearchHit;

/** A search engine that returns ranked results. Implementations: SerpApi (real Google) and saved files. */
public interface SearchProvider {

    /** Short name, part of the cache key (e.g. {@code serpapi}). */
    String name();

    /**
     * Searches for {@code query}.
     *
     * @throws SearchException if the search cannot be done
     */
    List<SearchHit> search(String query, SearchLocale locale);
}
