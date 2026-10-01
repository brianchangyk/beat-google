package tw.edu.nccu.beatgoogle.model;

/**
 * A link found on a page.
 *
 * @param url  absolute, normalized http(s) URL
 * @param text the visible link text (used to guess how useful the link is before fetching it)
 */
public record Link(String url, String text) {

    public Link {
        text = text == null ? "" : text;
    }
}
