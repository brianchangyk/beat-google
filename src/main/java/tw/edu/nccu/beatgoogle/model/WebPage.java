package tw.edu.nccu.beatgoogle.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/**
 * One fetched web page. A page that could not be fetched has {@code error} set and no content.
 *
 * @param url      the requested URL
 * @param finalUrl the URL after redirects, or {@code null}
 * @param status   the HTTP status, or 0 if no response was received
 * @param title    the page title
 * @param body     visible text without the title, navigation, footer and scripts
 * @param links    links found on the page (absolute http(s) URL + link text)
 * @param error    why the page could not be used, or {@code null} if it is fine
 */
public record WebPage(String url, String finalUrl, int status, String title, String body,
        List<Link> links, String error) {

    public WebPage {
        title = title == null ? "" : title;
        body = body == null ? "" : body;
        links = links == null ? List.of() : List.copyOf(links);
    }

    /** A page that could not be fetched or used. */
    public static WebPage failed(String url, String error) {
        return new WebPage(url, null, 0, "", "", List.of(), error);
    }

    /** {@code true} if the page was fetched and parsed without an error. */
    @JsonIgnore
    public boolean isOk() {
        return error == null;
    }
}
