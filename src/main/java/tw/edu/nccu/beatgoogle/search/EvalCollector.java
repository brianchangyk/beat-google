package tw.edu.nccu.beatgoogle.search;

import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.text.QueryParser;

/**
 * Fetches Google's results for every query in {@code eval/queries.json} once and saves them as
 * {@code <id>.json} (committed, so the evaluation can be replayed later without searching
 * again). Queries that already have a file are skipped, so running it again only fills the
 * gaps. A query whose search fails (e.g. a SerpApi timeout) is skipped and retried next time;
 * a missing key or an empty budget stops the run.
 */
public class EvalCollector {

    private static final Logger log = LoggerFactory.getLogger(EvalCollector.class);

    private final SearchService search;
    private final QueryParser parser;
    private final JsonMapper json = JsonMapper.builder().build();

    public EvalCollector(SearchService search, QueryParser parser) {
        this.search = search;
        this.parser = parser;
    }

    /** Returns how many files were written. */
    public int collect(Path queriesFile, Path outDir) {
        JsonNode queries = json.readTree(queriesFile.toFile()).path("queries");
        int written = 0;
        for (JsonNode query : queries) {
            Path file = outDir.resolve(query.path("id").asString() + ".json");
            if (Files.exists(file)) {
                continue;
            }
            SearchOutcome outcome;
            try {
                String text = query.path("query").asString();
                outcome = search.search(parser.parse(text), text, Purpose.DEVELOPMENT);
            } catch (SearchException e) {
                if (e.kind() != SearchException.Kind.FAILED) {
                    throw e; // no key or no searches left: every other query would fail too
                }
                log.warn("skipping {} for now ({}); run again to retry", file.getFileName(), e.getMessage());
                continue;
            }
            search.save(outcome, file);
            written++;
        }
        return written;
    }
}
