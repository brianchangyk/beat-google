package tw.edu.nccu.beatgoogle.dsa;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * A binary min-heap (priority queue) stored in an array: the element at index {@code i} has
 * its children at {@code 2i+1} and {@code 2i+2}, and is never larger than them. The smallest
 * element (by the comparator) is always at index 0.
 *
 * <p>{@link #add} puts the new element at the end and moves it up ("up-heap");
 * {@link #poll} moves the last element to the top and moves it down ("down-heap").
 * Both take O(log n). With a reversed comparator it works as a max-heap.
 */
public class MinHeap<T> {

    private final List<T> heap = new ArrayList<>();
    private final Comparator<? super T> comparator;

    /** An empty heap ordered by {@code comparator}; the smallest element comes out first. */
    public MinHeap(Comparator<? super T> comparator) {
        this.comparator = Objects.requireNonNull(comparator, "comparator");
    }

    public void add(T element) {
        heap.add(element);
        upHeap(heap.size() - 1);
    }

    /** Removes and returns the smallest element. */
    public T poll() {
        T top = peek();
        T last = heap.remove(heap.size() - 1);
        if (!heap.isEmpty()) {
            heap.set(0, last);
            downHeap(0);
        }
        return top;
    }

    /** Returns the smallest element without removing it. */
    public T peek() {
        if (heap.isEmpty()) {
            throw new NoSuchElementException("heap is empty");
        }
        return heap.get(0);
    }

    public int size() {
        return heap.size();
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    private void upHeap(int i) {
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (comparator.compare(heap.get(i), heap.get(parent)) >= 0) {
                return;
            }
            swap(i, parent);
            i = parent;
        }
    }

    private void downHeap(int i) {
        while (true) {
            int left = 2 * i + 1;
            int right = left + 1;
            int smallest = i;
            if (left < heap.size() && comparator.compare(heap.get(left), heap.get(smallest)) < 0) {
                smallest = left;
            }
            if (right < heap.size() && comparator.compare(heap.get(right), heap.get(smallest)) < 0) {
                smallest = right;
            }
            if (smallest == i) {
                return;
            }
            swap(i, smallest);
            i = smallest;
        }
    }

    private void swap(int i, int j) {
        T tmp = heap.get(i);
        heap.set(i, heap.get(j));
        heap.set(j, tmp);
    }
}
