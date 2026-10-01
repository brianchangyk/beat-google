package tw.edu.nccu.beatgoogle.search;

import java.util.List;
import tw.edu.nccu.beatgoogle.dsa.MergeSort;
import tw.edu.nccu.beatgoogle.model.Keyword;

/** Turns keywords into a cache key. */
final class SearchKeys {

    private SearchKeys() {
    }

    /**
     * The same for equivalent queries: keyword texts (already normalized) in sorted order,
     * without weights. {@code 代理 机器学习} and {@code 機器學習，代理} give the same key.
     */
    static String keywordKey(List<Keyword> keywords) {
        List<String> texts = MergeSort.sort(keywords.stream().map(Keyword::text).toList(), String::compareTo);
        return String.join("\u0001", texts);
    }
}
