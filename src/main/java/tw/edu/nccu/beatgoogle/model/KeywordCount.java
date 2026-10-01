package tw.edu.nccu.beatgoogle.model;

/**
 * How many times one keyword appears in a page's title and body.
 *
 * @param title appearances in the title
 * @param body  appearances in the visible body text
 */
public record KeywordCount(int title, int body) {

    /** No appearances. */
    public static final KeywordCount ZERO = new KeywordCount(0, 0);

    /** Appearances in the title and the body together. */
    public int total() {
        return title + body;
    }
}
