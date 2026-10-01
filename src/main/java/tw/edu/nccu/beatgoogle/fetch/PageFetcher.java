package tw.edu.nccu.beatgoogle.fetch;

import tw.edu.nccu.beatgoogle.model.WebPage;

/** Gets a web page. Never throws for network problems: failures come back as a page with an error. */
public interface PageFetcher {

    /** Fetches and parses {@code url}. */
    WebPage fetch(String url, FetchOptions options);
}
