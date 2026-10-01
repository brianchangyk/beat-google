package tw.edu.nccu.beatgoogle.model;

/**
 * One site in a ranking.
 *
 * @param rank         1-based position in our ranking
 * @param rootUrl      the site's start URL
 * @param score        the root's node score (the whole tree)
 * @param pages        number of pages in the tree
 * @param tree         the crawled site tree
 * @param originalRank position in Google's results (Stage 3), or {@code null}
 */
public record RankedSite(int rank, String rootUrl, double score, int pages, WebTree tree,
        Integer originalRank) {

    /** {@code originalRank - rank}: positive means we moved the site up; {@code null} if unknown. */
    public Integer rankChange() {
        return originalRank == null ? null : originalRank - rank;
    }
}
