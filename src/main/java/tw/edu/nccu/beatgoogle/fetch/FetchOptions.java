package tw.edu.nccu.beatgoogle.fetch;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * How to fetch pages for one request.
 *
 * @param acceptLanguage the {@code Accept-Language} header; some sites (e.g. aws.amazon.com)
 *                       return a different language version of the same URL depending on it
 * @param refresh        ignore the cache and download again
 */
public record FetchOptions(String acceptLanguage, boolean refresh) {

    /** For Chinese or mixed queries. */
    public static final String ZH_TW_FIRST = "zh-TW,zh;q=0.9,en;q=0.8";
    /** For all-English queries. */
    public static final String EN_FIRST = "en,zh-TW;q=0.9,zh;q=0.8";

    /** English first if no keyword contains Chinese, otherwise Traditional Chinese first. */
    public static FetchOptions forKeywords(List<Keyword> keywords, boolean refresh) {
        boolean english = !keywords.isEmpty()
                && keywords.stream().noneMatch(k -> TextNormalizer.containsCjk(k.text()));
        return new FetchOptions(english ? EN_FIRST : ZH_TW_FIRST, refresh);
    }

    /** The first language tag, lowercased (e.g. {@code zh-tw}); part of the cache key. */
    public String primaryLanguage() {
        return acceptLanguage.split(",")[0].split(";")[0].strip().toLowerCase(java.util.Locale.ROOT);
    }
}
