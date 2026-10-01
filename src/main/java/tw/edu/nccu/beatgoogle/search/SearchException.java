package tw.edu.nccu.beatgoogle.search;

/** A search that could not be done, with a message meant for the user. */
public class SearchException extends RuntimeException {

    /** What went wrong; the API maps each kind to an HTTP status. */
    public enum Kind {
        /** No or invalid API key (503). */
        NOT_CONFIGURED,
        /** Our monthly budget or the SerpApi account is used up (429). */
        BUDGET,
        /** SerpApi could not be reached or answered with an error (502). */
        FAILED
    }

    private final Kind kind;

    public SearchException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public SearchException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
