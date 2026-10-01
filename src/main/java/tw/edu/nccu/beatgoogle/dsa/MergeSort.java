package tw.edu.nccu.beatgoogle.dsa;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Merge sort: split the list in half, sort each half recursively, then merge the two
 * sorted halves. O(n log n) time; stable, so equal elements keep their original order.
 */
public final class MergeSort {

    private MergeSort() {
    }

    /** Returns a new sorted list; {@code list} itself is not changed. */
    public static <T> List<T> sort(List<T> list, Comparator<? super T> comparator) {
        Objects.requireNonNull(list, "list");
        Objects.requireNonNull(comparator, "comparator");
        if (list.size() <= 1) {
            return new ArrayList<>(list);
        }
        int middle = list.size() / 2;
        List<T> left = sort(list.subList(0, middle), comparator);
        List<T> right = sort(list.subList(middle, list.size()), comparator);
        return merge(left, right, comparator);
    }

    private static <T> List<T> merge(List<T> left, List<T> right, Comparator<? super T> comparator) {
        List<T> merged = new ArrayList<>(left.size() + right.size());
        int i = 0;
        int j = 0;
        while (i < left.size() && j < right.size()) {
            // "<= 0" takes from the left half on ties, which keeps the sort stable
            if (comparator.compare(left.get(i), right.get(j)) <= 0) {
                merged.add(left.get(i++));
            } else {
                merged.add(right.get(j++));
            }
        }
        while (i < left.size()) {
            merged.add(left.get(i++));
        }
        while (j < right.size()) {
            merged.add(right.get(j++));
        }
        return merged;
    }
}
