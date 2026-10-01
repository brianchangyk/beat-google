package tw.edu.nccu.beatgoogle.dsa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Top-k selection with a min-heap of size k: walk the items once; the heap keeps the k largest
 * seen so far, with the smallest of them on top, so a new item only has to beat the top.
 * O(n log k) time and O(k) memory, instead of sorting everything.
 */
public final class TopK {

    private TopK() {
    }

    /** The {@code k} largest items by {@code order}, largest first. */
    public static <T> List<T> largest(Iterable<T> items, int k, Comparator<? super T> order) {
        if (k <= 0) {
            return List.of();
        }
        MinHeap<T> heap = new MinHeap<>(order);
        for (T item : items) {
            if (heap.size() < k) {
                heap.add(item);
            } else if (order.compare(item, heap.peek()) > 0) {
                heap.poll();     // drop the smallest of the current top k
                heap.add(item);
            }
        }
        List<T> result = new ArrayList<>(heap.size());
        while (!heap.isEmpty()) {
            result.add(heap.poll()); // smallest first
        }
        Collections.reverse(result);
        return result;
    }
}
