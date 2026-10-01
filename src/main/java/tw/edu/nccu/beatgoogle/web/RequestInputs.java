package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Checks the keywords and URLs of an API request; bad input throws {@link IllegalArgumentException} (→ 400). */
final class RequestInputs {

    private RequestInputs() {
    }

    static List<Keyword> keywords(QueryParser parser, String query) {
        List<Keyword> keywords = parser.parse(query);
        if (keywords.isEmpty()) {
            throw new IllegalArgumentException("no keywords given");
        }
        return keywords;
    }

    /** Non-blank URLs; at least one, at most {@code max} (named {@code what} in the message). */
    static List<String> urls(List<String> urls, int max, String what) {
        List<String> cleaned = urls == null ? List.of()
                : urls.stream().map(String::strip).filter(u -> !u.isEmpty()).toList();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("no URLs given");
        }
        if (cleaned.size() > max) {
            throw new IllegalArgumentException("at most " + max + " " + what + " per request");
        }
        return cleaned;
    }
}
