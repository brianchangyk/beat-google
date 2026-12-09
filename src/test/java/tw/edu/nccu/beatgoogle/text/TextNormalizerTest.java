package tw.edu.nccu.beatgoogle.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class TextNormalizerTest {

    private final TextNormalizer normalizer = new TextNormalizer();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "机器学习|機器學習",              // Simplified -> Traditional
        "機器學習|機器學習",              // already Traditional
        "人工智能|人工智慧",              // mainland term -> Taiwan term
        "ＡＩ　Agent|ai agent",          // full-width letters and space, case
        "'  AI \n\t agent  '|ai agent",  // whitespace collapse
        "'機器\n  學習'|機器學習",        // line break inside a Chinese word
        "AI 代理|ai 代理",                // Latin-Chinese space is kept
    })
    void normalizes(String input, String expected) {
        assertThat(normalizer.normalize(input)).isEqualTo(expected);
    }

    @Test
    void nullAndBlank() {
        assertThat(normalizer.normalize(null)).isEmpty();
        assertThat(normalizer.normalize("   ")).isEmpty();
    }

    @Test
    void detectsChineseCharacters() {
        assertThat(TextNormalizer.containsCjk("ai代理")).isTrue();
        assertThat(TextNormalizer.containsCjk("ai agent")).isFalse();
        assertThat(TextNormalizer.containsCjk("")).isFalse();
    }
}
