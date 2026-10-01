package tw.edu.nccu.beatgoogle.expand;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * How many of N ordinary pages contain each term ("document frequency"), used to tell common
 * words (使用, these) from topic words (毛利率). Only terms found in at least 2 pages are stored;
 * any other term counts as rare. Built once from the page cache and shipped as
 * {@code background-terms.json}.
 */
public final class BackgroundCorpus {

    static final String RESOURCE = "/background-terms.json";
    private static final int MIN_PAGES = 2;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** The stored form. */
    record Table(int pages, Map<String, Integer> terms) {
    }

    private final int pages;
    private final Map<String, Integer> pagesContaining;

    private BackgroundCorpus(int pages, Map<String, Integer> pagesContaining) {
        this.pages = pages;
        this.pagesContaining = pagesContaining;
    }

    /** No background: every term has the same weight (1). */
    public static BackgroundCorpus empty() {
        return new BackgroundCorpus(0, Map.of());
    }

    /** Builds the table from page texts (already normalized). */
    public static BackgroundCorpus build(Iterable<String> texts) {
        Map<String, Integer> df = new HashMap<>();
        int n = 0;
        for (String text : texts) {
            n++;
            for (String term : new HashSet<>(TermCounter.count(text).keySet())) {
                df.merge(term, 1, Integer::sum);
            }
        }
        df.values().removeIf(v -> v < MIN_PAGES);
        return new BackgroundCorpus(n, df);
    }

    /** Builds the table from the cached pages in {@code dir} (failed or unreadable files are skipped). */
    public static BackgroundCorpus fromPageCache(Path dir, TextNormalizer normalizer) {
        try (Stream<Path> files = Files.list(dir)) {
            return build(files.filter(f -> f.toString().endsWith(".json")).sorted()
                    .map(BackgroundCorpus::readPage)
                    .filter(p -> p != null && p.isOk() && !(p.title().isBlank() && p.body().isBlank()))
                    .map(p -> normalizer.normalize(p.title() + "\n" + p.body()))
                    .toList());
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the page cache " + dir, e);
        }
    }

    private static WebPage readPage(Path file) {
        try {
            return JSON.readValue(file.toFile(), WebPage.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The background shipped with the app ({@code background-terms.json}), or {@link #empty()}. */
    public static BackgroundCorpus bundled() {
        try (InputStream in = BackgroundCorpus.class.getResourceAsStream(RESOURCE)) {
            return in == null ? empty() : load(in);
        } catch (IOException e) {
            return empty();
        }
    }

    public static BackgroundCorpus load(InputStream in) {
        Table table = JSON.readValue(in, Table.class);
        return new BackgroundCorpus(table.pages(), new HashMap<>(table.terms()));
    }

    /** Writes the table as UTF-8 JSON (sorted, so rebuilding gives small diffs). */
    public void save(Path file) throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path tmp = Files.createTempFile(folder, "background", ".tmp");
        JSON.writeValue(tmp.toFile(), new Table(pages, new TreeMap<>(pagesContaining)));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Number of background pages. */
    public int pages() {
        return pages;
    }

    /** How many background pages contain {@code term} (0 if fewer than 2). */
    public int pagesContaining(String term) {
        return pagesContaining.getOrDefault(term, 0);
    }

    /**
     * Rarity weight {@code ln(N / (1 + pages containing the term))}, never below 0; 1 if
     * there is no background.
     */
    public double idf(String term) {
        if (pages == 0) {
            return 1.0;
        }
        return Math.max(0.0, Math.log((double) pages / (1 + pagesContaining(term))));
    }
}
