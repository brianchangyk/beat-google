package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/** Which Google to ask: Taiwan (google.com.tw, Traditional Chinese) or English (google.com). */
public enum SearchLocale {
    ZH_TW, EN;

    /** English if no keyword contains Chinese; otherwise Taiwan. */
    public static SearchLocale forKeywords(List<Keyword> keywords) {
        boolean english = !keywords.isEmpty()
                && keywords.stream().noneMatch(k -> TextNormalizer.containsCjk(k.text()));
        return english ? EN : ZH_TW;
    }
}
