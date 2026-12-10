package tw.edu.nccu.beatgoogle.text;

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
    /**
     * 面 is both Traditional 面 (face, 面試, 面議) and Simplified for 麵 (noodle); the converter
     * reads it as 麵 unless it sits in a Simplified phrase, so Traditional 面試 became 麵試. It is
     * kept as 面 by hiding it behind a private-use character during the conversion.
     */
    private static final char MIAN = '面';
    private static final char MIAN_PLACEHOLDER = '\uE000';

    /** Returns the canonical form of {@code text}; {@code null} gives an empty string. */
    public String normalize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String s = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = ZhTwConverterUtil.toTraditional(s.replace(MIAN, MIAN_PLACEHOLDER))
                .replace(MIAN_PLACEHOLDER, MIAN);
        // Chinese has no spaces between words, so a line break inside a Chinese
        // sentence in the HTML source must not split a word.
        s = SPACE_BETWEEN_CJK.matcher(s).replaceAll("");
        return WHITESPACE.matcher(s).replaceAll(" ").strip();
    }

    /** {@code true} if {@code text} contains at least one Chinese character. */
    public static boolean containsCjk(String text) {
        return text != null && CJK_CHAR.matcher(text).find();
    }
}
