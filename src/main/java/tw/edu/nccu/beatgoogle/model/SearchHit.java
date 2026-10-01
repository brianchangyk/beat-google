package tw.edu.nccu.beatgoogle.model;

/**
 * One result returned by the search engine.
 *
 * @param rank    1-based position in the search engine's results
 * @param url     the result URL
 * @param title   the result title
 * @param snippet the short text shown under the result
 */
public record SearchHit(int rank, String url, String title, String snippet) {
}
