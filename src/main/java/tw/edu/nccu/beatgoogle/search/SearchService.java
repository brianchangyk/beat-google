package tw.edu.nccu.beatgoogle.search;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.model.Keyword;

/**
 * Searches through the cache first: the same keywords (in any order, Simplified or
 * Traditional) are paid for only once. On a cache miss the {@link QueryBudget} must allow the
 * call; then the provider is asked with the query <b>exactly as the user typed it</b>, and the
 * result is saved.
 */
public class SearchService {

    private static final Logger log = LoggerFactory.getLogger(SearchService.class);

    private final SearchProvider provider;
    private final QueryBudget budget;
    private final Path cacheDir;
    private final Clock clock;
    private final FileSearchProvider seed;
    private final JsonMapper json = JsonMapper.builder().build();

    public SearchService(SearchProvider provider, QueryBudget budget, Path cacheDir, Clock clock) {
        this(provider, budget, cacheDir, clock, null);
    }

    /**
     * @param seed saved searches that are used before paying (e.g. the evaluation searches, so
     *             they stay free after a server restart wipes the cache), or {@code null}
     */
    public SearchService(SearchProvider provider, QueryBudget budget, Path cacheDir, Clock clock,
            FileSearchProvider seed) {
        this.provider = provider;
        this.budget = budget;
        this.cacheDir = cacheDir;
        this.clock = clock;
        this.seed = seed;
    }

    /**
     * Returns the search results for {@code keywords}, from the cache if possible.
     *
     * @param keywords   the parsed keywords (they decide the cache entry and the locale)
     * @param typedQuery the query as the user typed it; sent to the provider unchanged (only
     *                   leading/trailing spaces removed)
     * @throws SearchException if no searches are left or the provider fails
     */
    public SearchOutcome search(List<Keyword> keywords, String typedQuery, Purpose purpose) {
        String query = typedQuery == null || typedQuery.isBlank()
                ? keywords.stream().map(Keyword::display).reduce((a, b) -> a + " " + b).orElse("")
                : typedQuery.strip();
        SearchLocale locale = SearchLocale.forKeywords(keywords);
        Path file = cacheDir.resolve(hash(provider.name() + "\n" + locale + "\n" + SearchKeys.keywordKey(keywords)) + ".json");
        SavedSearch cached = read(file);
        if (cached != null) {
            log.debug("search cache hit: {}", query);
            return new SearchOutcome(cached.query(), cached.locale(), cached.provider(), cached.collectedAt(),
                    cached.hits(), true, cached.relatedSearches());
        }
        SearchOutcome saved = fromSeed(keywords, query, locale);
        if (saved != null) {
            save(saved, file);
            return saved;
        }
        budget.acquire(purpose);
        log.info("paid search ({}): {}", provider.name(), query);
        ProviderResult result = provider.search(query, locale);
        SearchOutcome outcome = new SearchOutcome(query, locale, provider.name(), Instant.now(clock).toString(),
                result.hits(), false, result.relatedSearches());
        save(outcome, file);
        return outcome;
    }

    private SearchOutcome fromSeed(List<Keyword> keywords, String query, SearchLocale locale) {
        if (seed == null) {
            return null;
        }
        try {
            ProviderResult result = seed.search(SearchKeys.queryText(keywords), locale);
            log.info("saved search used (free): {}", query);
            return new SearchOutcome(query, locale, provider.name(), Instant.now(clock).toString(),
                    result.hits(), true, result.relatedSearches());
        } catch (SearchException notSaved) {
            return null;
        }
    }

    /** The budget, e.g. to show how many searches are left. */
    public QueryBudget budget() {
        return budget;
    }

    /** Writes an outcome as a {@link SavedSearch} file (also used for {@code eval/search_results/}). */
    public void save(SearchOutcome outcome, Path file) {
        SavedSearch saved = new SavedSearch(outcome.query(), outcome.provider(), outcome.locale(),
                outcome.collectedAt(), outcome.hits(), outcome.relatedSearches());
        try {
            Path folder = file.toAbsolutePath().getParent();
            Files.createDirectories(folder);
            Path tmp = Files.createTempFile(folder, "search", ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), saved);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            log.warn("could not save search results to {}: {}", file, e.getMessage());
        }
    }

    private SavedSearch read(Path file) {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return json.readValue(file.toFile(), SavedSearch.class);
        } catch (RuntimeException e) {
            log.warn("ignoring damaged search cache file {}: {}", file, e.getMessage());
            return null;
        }
    }

    private static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
