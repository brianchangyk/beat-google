package tw.edu.nccu.beatgoogle.search;

/** Who is searching; the last searches of the month are kept for the live demo. */
public enum Purpose {
    /** API calls, tests by hand, evaluation runs: may not use the demo reserve. */
    DEVELOPMENT,
    /** The public web page (Stage 5): may use the whole monthly limit. */
    DEMO
}
