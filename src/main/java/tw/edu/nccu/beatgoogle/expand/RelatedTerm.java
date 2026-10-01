package tw.edu.nccu.beatgoogle.expand;

/**
 * A term learned from the top pages.
 *
 * @param term  the term (normalized form)
 * @param pages in how many of the top pages it appears
 * @param count how often it appears in the top pages in total
 * @param score {@code pages × ln(1 + count) × background rarity}
 */
public record RelatedTerm(String term, int pages, int count, double score) {
}
