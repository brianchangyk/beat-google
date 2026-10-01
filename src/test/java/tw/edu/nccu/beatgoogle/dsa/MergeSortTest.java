package tw.edu.nccu.beatgoogle.dsa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MergeSortTest {

    private record Item(int key, String name) {
    }

    @Test
    void sortsNumbers() {
        assertThat(MergeSort.sort(List.of(5, 2, 9, 1, 5, 6), Comparator.naturalOrder()))
                .containsExactly(1, 2, 5, 5, 6, 9);
    }

    @Test
    void sortsDescendingWithReversedComparator() {
        assertThat(MergeSort.sort(List.of(3.5, 10.0, 0.0), Comparator.reverseOrder()))
                .containsExactly(10.0, 3.5, 0.0);
    }

    @Test
    void isStable() {
        List<Item> items = List.of(new Item(2, "a"), new Item(1, "b"), new Item(2, "c"),
                new Item(1, "d"), new Item(2, "e"));
        List<Item> sorted = MergeSort.sort(items, Comparator.comparingInt(Item::key));
        assertThat(sorted).extracting(Item::name).containsExactly("b", "d", "a", "c", "e");
    }

    @Test
    void edgeCases() {
        assertThat(MergeSort.sort(List.<Integer>of(), Comparator.naturalOrder())).isEmpty();
        assertThat(MergeSort.sort(List.of(7), Comparator.naturalOrder())).containsExactly(7);
        assertThat(MergeSort.sort(List.of(1, 2, 3), Comparator.naturalOrder())).containsExactly(1, 2, 3);
        assertThat(MergeSort.sort(List.of(3, 2, 1), Comparator.naturalOrder())).containsExactly(1, 2, 3);
    }

    @Test
    void doesNotModifyTheInput() {
        List<Integer> input = new ArrayList<>(List.of(3, 1, 2));
        MergeSort.sort(input, Comparator.naturalOrder());
        assertThat(input).containsExactly(3, 1, 2);
    }

    @Test
    void sortsChineseStrings() {
        assertThat(MergeSort.sort(List.of("代理", "人工智慧", "代理", "機器學習"), Comparator.naturalOrder()))
                .containsExactly("人工智慧", "代理", "代理", "機器學習");
    }

    @Test
    void agreesWithLibrarySortOnRandomLists() {
        Random random = new Random(7);
        for (int run = 0; run < 500; run++) {
            List<Integer> list = new ArrayList<>();
            int size = random.nextInt(60);
            for (int i = 0; i < size; i++) {
                list.add(random.nextInt(20));
            }
            List<Integer> expected = new ArrayList<>(list);
            expected.sort(Comparator.naturalOrder()); // reference answer, test only
            assertThat(MergeSort.sort(list, Comparator.naturalOrder())).isEqualTo(expected);
        }
    }

    @Test
    void nullArgumentsAreRejected() {
        assertThatThrownBy(() -> MergeSort.sort(List.of(1), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> MergeSort.sort(null, Comparator.<Integer>naturalOrder()))
                .isInstanceOf(NullPointerException.class);
    }
}
