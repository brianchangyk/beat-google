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

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "软件工程师职业发展|軟件工程師職業發展",   // Simplified -> Traditional characters
        "面试技巧与简历|面試技巧與簡歷",
        "软件|軟件",                                // only characters used in both scripts, still Simplified
        "EdisonZhou - 博客园|EdisonZhou - 博客園",   // characters only: names are not changed into Taiwan terms
        "Spring Boot 入门|Spring Boot 入門",        // English and spacing kept as they are
        "'郁方 | 政治大學商學院'|'郁方 | 政治大學商學院'", // Traditional text unchanged (郁 is not turned into 鬱)
        "台積電法說會|台積電法說會",                // 台 stays 台
        "Python 教程|Python 教程",                  // no Simplified-only character: unchanged
        "ai agent|ai agent",
    })
    void showsSimplifiedTextInTraditional(String input, String expected) {
        assertThat(TextNormalizer.toTraditional(input)).isEqualTo(expected);
    }

    @Test
    void toTraditionalNullAndBlank() {
        assertThat(TextNormalizer.toTraditional(null)).isEmpty();
        assertThat(TextNormalizer.toTraditional("")).isEmpty();
    }

    @Test
    void detectsChineseCharacters() {
        assertThat(TextNormalizer.containsCjk("ai代理")).isTrue();
        assertThat(TextNormalizer.containsCjk("ai agent")).isFalse();
        assertThat(TextNormalizer.containsCjk("")).isFalse();
    }
}
