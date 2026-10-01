package tw.edu.nccu.beatgoogle.model;

import java.util.Objects;

/**
 * A search keyword and its weight in scoring.
 *
 * @param text   the keyword, already normalized (see {@code text.TextNormalizer})
 * @param weight how much one appearance counts; 1.0 for typed keywords, 0.5 for related terms
 */
public record Keyword(String text, double weight) {

    public Keyword {
        Objects.requireNonNull(text, "text");
        if (text.isBlank()) {
            throw new IllegalArgumentException("keyword text is blank");
        }
        if (weight <= 0) {
            throw new IllegalArgumentException("keyword weight must be positive: " + weight);
        }
    }

    /** A keyword with weight 1.0. */
    public Keyword(String text) {
        this(text, 1.0);
    }
}
