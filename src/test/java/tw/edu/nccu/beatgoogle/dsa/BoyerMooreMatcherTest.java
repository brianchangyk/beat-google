package tw.edu.nccu.beatgoogle.dsa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BoyerMooreMatcherTest {

    /** Reference answer: brute-force search, non-overlapping matches. */
    private static List<Integer> bruteForce(String text, String pattern) {
        List<Integer> found = new ArrayList<>();
        int i = 0;
        while (i + pattern.length() <= text.length()) {
            if (text.startsWith(pattern, i)) {
                found.add(i);
                i += pattern.length();
            } else {
                i++;
            }
        }
        return found;
    }

    @Test
    void textbookExample() {
        BoyerMooreMatcher matcher = new BoyerMooreMatcher("abacab");
        assertThat(matcher.indexOf("abacaabadcabacabaabb", 0)).isEqualTo(10);
    }

    @Test
    void findsAllMatches() {
        assertThat(new BoyerMooreMatcher("example").findAll("here is a simple example"))
                .containsExactly(17);
        assertThat(new BoyerMooreMatcher("ab").findAll("ab ab xab")).containsExactly(0, 3, 7);
    }

    @Test
    void matchesDoNotOverlap() {
        assertThat(new BoyerMooreMatcher("aa").findAll("aaaa")).containsExactly(0, 2);
        assertThat(new BoyerMooreMatcher("代理代理").findAll("代理代理代理")).containsExactly(0);
    }

    @Test
    void chineseText() {
        assertThat(new BoyerMooreMatcher("機器學習").findAll("機器學習與機器學習")).containsExactly(0, 5);
        assertThat(new BoyerMooreMatcher("大學").findAll("歡迎大學生選修")).containsExactly(2);
    }

    @Test
    void noMatch() {
        assertThat(new BoyerMooreMatcher("xyz").findAll("abcabc")).isEmpty();
        assertThat(new BoyerMooreMatcher("代理").indexOf("機器學習", 0)).isEqualTo(-1);
    }

    @Test
    void patternLongerThanTextOrEmptyText() {
        assertThat(new BoyerMooreMatcher("abcdef").findAll("abc")).isEmpty();
        assertThat(new BoyerMooreMatcher("a").findAll("")).isEmpty();
    }

    @Test
    void indexOfFromPosition() {
        BoyerMooreMatcher matcher = new BoyerMooreMatcher("ai");
        assertThat(matcher.indexOf("said ai", 0)).isEqualTo(1);
        assertThat(matcher.indexOf("said ai", 2)).isEqualTo(5);
        assertThat(matcher.indexOf("said ai", 6)).isEqualTo(-1);
        assertThat(matcher.indexOf("said ai", 100)).isEqualTo(-1);
    }

    @Test
    void emptyOrNullPatternIsRejected() {
        assertThatThrownBy(() -> new BoyerMooreMatcher("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BoyerMooreMatcher(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void agreesWithBruteForceOnRandomInputs() {
        Random random = new Random(42);
        String[] alphabets = {"ab", "abc", "機器學習代理"};
        for (int run = 0; run < 3000; run++) {
            String alphabet = alphabets[run % alphabets.length];
            String text = randomString(random, alphabet, random.nextInt(40));
            String pattern = randomString(random, alphabet, 1 + random.nextInt(4));
            assertThat(new BoyerMooreMatcher(pattern).findAll(text))
                    .as("text=%s pattern=%s", text, pattern)
                    .isEqualTo(bruteForce(text, pattern));
        }
    }

    private static String randomString(Random random, String alphabet, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }
}
