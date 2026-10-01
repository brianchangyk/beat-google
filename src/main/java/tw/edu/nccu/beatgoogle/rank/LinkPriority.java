package tw.edu.nccu.beatgoogle.rank;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.Link;

/**
 * Guesses how useful a link is <i>before</i> fetching it, so the crawler can spend its page
 * budget on the most promising links:
 * {@code priority = Σ weight × (2 × hits in the link text + hits in the URL path)}.
 * The host is ignored (it is the same for every link of a site).
 */
@Component
public class LinkPriority {

    private final WordCounter counter;

    public LinkPriority(WordCounter counter) {
        this.counter = counter;
    }

    /** Higher means more promising; 0 means no keyword in the text or the URL. */
    public double of(Link link, List<Keyword> keywords) {
        String path = decodedPath(link.url());
        double priority = 0;
        for (Keyword keyword : keywords) {
            int inText = counter.occurrences(link.text(), keyword.text());
            int inUrl = counter.occurrences(path, keyword.text());
            priority += keyword.weight() * (2 * inText + inUrl);
        }
        return priority;
    }

    /** Path and query, percent-decoded so Chinese paths can match Chinese keywords. */
    private static String decodedPath(String url) {
        String raw;
        try {
            URI uri = URI.create(url);
            raw = (uri.getRawPath() == null ? "" : uri.getRawPath())
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
        } catch (IllegalArgumentException e) {
            raw = url;
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) { // a broken escape such as "%zz"
            return raw;
        }
    }
}
