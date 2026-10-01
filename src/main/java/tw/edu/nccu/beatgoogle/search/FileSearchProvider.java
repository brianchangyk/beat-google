package tw.edu.nccu.beatgoogle.search;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/**
 * Replays saved search results ({@link SavedSearch} JSON files in one folder), e.g.
 * {@code eval/search_results/serpapi/}. Used by tests and to run the evaluation offline.
 * A query matches a file when both have the same keywords, in any order.
 */
public class FileSearchProvider implements SearchProvider {

    private final Path dir;
    private final QueryParser parser;
    private final JsonMapper json = JsonMapper.builder().build();

    public FileSearchProvider(Path dir, QueryParser parser) {
        this.dir = dir;
        this.parser = parser;
    }

    @Override
    public String name() {
        return "file";
    }

    @Override
    public List<SearchHit> search(String query, SearchLocale locale) {
        String wanted = SearchKeys.keywordKey(parser.parse(query));
        try (Stream<Path> files = Files.isDirectory(dir) ? Files.list(dir) : Stream.empty()) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                SavedSearch saved = read(file);
                if (saved != null && saved.query() != null
                        && SearchKeys.keywordKey(parser.parse(saved.query())).equals(wanted)) {
                    return saved.hits();
                }
            }
        } catch (IOException e) {
            throw new SearchException(SearchException.Kind.FAILED, "cannot read saved results in " + dir, e);
        }
        throw new SearchException(SearchException.Kind.FAILED, "no saved results for \"" + query + "\" in " + dir);
    }

    private SavedSearch read(Path file) {
        try {
            return json.readValue(file.toFile(), SavedSearch.class);
        } catch (RuntimeException e) {
            return null; // not a saved search (e.g. another JSON file in the folder)
        }
    }
}
