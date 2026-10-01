package tw.edu.nccu.beatgoogle.web;

import java.util.List;
import java.util.Locale;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.SiteScoreMode;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/** Checks the keywords and URLs of an API request; bad input throws {@link IllegalArgumentException} (→ 400). */
final class RequestInputs {

    private RequestInputs() {
    }

    static final int MAX_KEYWORDS = 5;
    static final int MAX_QUERY_LENGTH = 100;

    /** The parsed keywords: at least 1, at most 5, from at most 100 characters. */
    static List<Keyword> keywords(QueryParser parser, String query) {
        if (query != null && query.strip().length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException("at most " + MAX_QUERY_LENGTH + " characters");
        }
        List<Keyword> keywords = parser.parse(query);
        if (keywords.isEmpty()) {
            throw new IllegalArgumentException("no keywords given");
        }
        if (keywords.size() > MAX_KEYWORDS) {
            throw new IllegalArgumentException("at most " + MAX_KEYWORDS + " keywords");
        }
        return keywords;
    }

    /** {@code best} / {@code sum} (any case), or {@code null} if not given. */
    static SiteScoreMode siteScoreMode(String value) {
        if (value == null) {
            return null;
        }
        try {
            return SiteScoreMode.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("siteScore must be 'best' or 'sum'");
        }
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
