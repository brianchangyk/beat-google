package tw.edu.nccu.beatgoogle.text;

import com.github.houbb.opencc4j.util.ZhConverterUtil;
import com.github.houbb.opencc4j.util.ZhTwConverterUtil;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Puts text into one canonical form so that keywords and pages can be compared:
 * full-width characters become half-width (NFKC), English is lowercased, Simplified
 * Chinese and mainland terms become Traditional Chinese with Taiwan terms
 * (机器学习 → 機器學習, 人工智能 → 人工智慧), and whitespace is collapsed.
 * The same method is used for page text and for keywords.
 */
@Component
public class TextNormalizer {

    private static final String CJK = "\\u3400-\\u4dbf\\u4e00-\\u9fff\\uf900-\\ufaff";
    private static final Pattern CJK_CHAR = Pattern.compile("[" + CJK + "]");
    private static final Pattern SPACE_BETWEEN_CJK =
            Pattern.compile("(?<=[" + CJK + "])\\s+(?=[" + CJK + "])");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** Returns the canonical form of {@code text}; {@code null} gives an empty string. */
    public String normalize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = ZhTwConverterUtil.toTraditional(s);
        // Chinese has no spaces between words, so a line break inside a Chinese
        // sentence in the HTML source must not split a word.
        s = SPACE_BETWEEN_CJK.matcher(s).replaceAll("");
        return WHITESPACE.matcher(s).replaceAll(" ").strip();
    }

    /**
     * For display: Simplified Chinese text shown in Traditional characters (软件工程师 → 軟件工程師).
     * Characters only, no Taiwan terms, so names stay as written (博客园 → 博客園, not 部落格園);
     * case and spacing are kept. Only Simplified text is converted:
     * text with a Simplified-only character (职, 发), or text that Simplified conversion leaves
     * unchanged but Traditional conversion changes (软件). Traditional text stays exactly as
     * written (the converter would otherwise turn the surname 郁 into 鬱 and 台 into 臺).
     * {@code null} gives an empty string.
     */
    public static String toTraditional(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String traditional = ZhConverterUtil.toTraditional(text);
        if (traditional.equals(text)) {
            return text;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (ZhConverterUtil.isSimple(c) && !ZhConverterUtil.isTraditional(c)) {
                return traditional;
            }
        }
        return ZhConverterUtil.toSimple(text).equals(text) ? traditional : text;
    }

    /** {@code true} if {@code text} contains at least one Chinese character. */
    public static boolean containsCjk(String text) {
        return text != null && CJK_CHAR.matcher(text).find();
    }
}
