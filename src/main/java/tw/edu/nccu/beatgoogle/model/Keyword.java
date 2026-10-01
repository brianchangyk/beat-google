package tw.edu.nccu.beatgoogle.model;

import java.util.Objects;

/**
 * A search keyword and its weight in scoring.
 *
 * @param text    the keyword in matching form (see {@code text.TextNormalizer}); used to find the
 *                keyword on pages
 * @param weight  how much one appearance counts; 1.0 for typed keywords, 0.5 for related terms
 * @param display the keyword as the user typed it; shown in results (the matching form can differ,
 *                e.g. the surname 郁 becomes 鬱 when matching)
 */
public record Keyword(String text, double weight, String display) {

    public Keyword {
        Objects.requireNonNull(text, "text");
        if (text.isBlank()) {
            throw new IllegalArgumentException("keyword text is blank");
        }
        if (weight <= 0) {
            throw new IllegalArgumentException("keyword weight must be positive: " + weight);
        }
        display = display == null || display.isBlank() ? text : display;
    }

    /** A keyword with weight 1.0, shown as {@code text}. */
    public Keyword(String text) {
        this(text, 1.0, text);
    }

    /** A keyword shown as {@code text}. */
    public Keyword(String text, double weight) {
        this(text, weight, text);
    }
}
