package tw.edu.nccu.beatgoogle.dsa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MinHeapTest {

    private static List<Integer> drain(MinHeap<Integer> heap) {
        List<Integer> out = new ArrayList<>();
        while (!heap.isEmpty()) {
            out.add(heap.poll());
        }
        return out;
    }

    @Test
    void pollReturnsTheSmallestFirst() {
        MinHeap<Integer> heap = new MinHeap<>(Comparator.naturalOrder());
        for (int x : new int[] {5, 2, 9, 1, 5, 6}) {
            heap.add(x);
        }
        assertThat(heap.size()).isEqualTo(6);
        assertThat(heap.peek()).isEqualTo(1);
        assertThat(drain(heap)).containsExactly(1, 2, 5, 5, 6, 9);
    }

    @Test
    void reversedComparatorMakesAMaxHeap() {
        MinHeap<Integer> heap = new MinHeap<>(Comparator.reverseOrder());
        List.of(3, 10, 0, 7).forEach(heap::add);
        assertThat(drain(heap)).containsExactly(10, 7, 3, 0);
    }

    @Test
    void peekDoesNotRemove() {
        MinHeap<String> heap = new MinHeap<>(Comparator.naturalOrder());
        heap.add("代理");
        heap.add("人工智慧");
        assertThat(heap.peek()).isEqualTo("人工智慧");
        assertThat(heap.size()).isEqualTo(2);
    }

    @Test
    void emptyHeap() {
        MinHeap<Integer> heap = new MinHeap<>(Comparator.naturalOrder());
        assertThat(heap.isEmpty()).isTrue();
        assertThatThrownBy(heap::poll).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(heap::peek).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void agreesWithSortingOnRandomInputs() {
        Random random = new Random(11);
        for (int run = 0; run < 500; run++) {
            MinHeap<Integer> heap = new MinHeap<>(Comparator.naturalOrder());
            List<Integer> values = new ArrayList<>();
            int size = random.nextInt(50);
            for (int i = 0; i < size; i++) {
                int v = random.nextInt(30);
                values.add(v);
                heap.add(v);
                if (random.nextInt(4) == 0 && !heap.isEmpty()) { // mix adds and removals
                    values.sort(Comparator.naturalOrder());
                    assertThat(heap.poll()).isEqualTo(values.remove(0));
                }
            }
            values.sort(Comparator.naturalOrder()); // reference answer, test only
            assertThat(drain(heap)).isEqualTo(values);
        }
    }
}
