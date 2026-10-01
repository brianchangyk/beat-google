package tw.edu.nccu.beatgoogle.dsa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TopKTest {

    @Test
    void largestFirst() {
        assertThat(TopK.largest(List.of(5, 1, 9, 3, 7, 2), 3, Comparator.naturalOrder())).containsExactly(9, 7, 5);
    }

    @Test
    void kLargerThanTheInputReturnsEverythingSorted() {
        assertThat(TopK.largest(List.of(2, 8, 4), 10, Comparator.naturalOrder())).containsExactly(8, 4, 2);
    }

    @Test
    void zeroOrEmpty() {
        assertThat(TopK.largest(List.of(1, 2), 0, Comparator.naturalOrder())).isEmpty();
        assertThat(TopK.largest(List.<Integer>of(), 3, Comparator.naturalOrder())).isEmpty();
    }

    @Test
    void tiesFollowTheComparator() {
        record Term(String text, double score) {
        }
        Comparator<Term> byScoreThenText = Comparator.comparingDouble(Term::score)
                .thenComparing(Term::text, Comparator.reverseOrder()); // equal scores: "a" counts as larger than "b"
        List<Term> terms = List.of(new Term("b", 1), new Term("a", 1), new Term("c", 2), new Term("d", 0));
        assertThat(TopK.largest(terms, 2, byScoreThenText)).extracting(Term::text).containsExactly("c", "a");
    }

    @Test
    void agreesWithSortingOnRandomInputs() {
        Random random = new Random(3);
        for (int run = 0; run < 300; run++) {
            List<Integer> values = new ArrayList<>();
            for (int i = random.nextInt(40); i > 0; i--) {
                values.add(random.nextInt(100));
            }
            int k = random.nextInt(8);
            List<Integer> expected = new ArrayList<>(values);
            expected.sort(Comparator.reverseOrder()); // reference answer, test only
            assertThat(TopK.largest(values, k, Comparator.naturalOrder()))
                    .isEqualTo(expected.subList(0, Math.min(k, expected.size())));
        }
    }
}
