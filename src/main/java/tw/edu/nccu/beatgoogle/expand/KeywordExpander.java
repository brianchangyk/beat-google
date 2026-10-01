package tw.edu.nccu.beatgoogle.expand;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tw.edu.nccu.beatgoogle.dsa.TopK;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * Stage 4: learns related terms from the top pages of a search, without a dictionary.
 *
 * <ol>
 *   <li>Cut the typed keywords out of each page's text, so no term can contain, overlap or
 *       straddle a keyword (臺積電法說會毛利率 → | | 毛利率; without this, 積電法說 appeared).</li>
 *   <li>Count every 2–6-character Chinese string and English word per page ({@link TermCounter}).</li>
 *   <li>Keep terms in at least 2 of the pages and 3+ times in total; drop stopwords, the typed
 *       keywords (English: also their plurals), and Chinese strings that start or end with a
 *       grammar character.</li>
 *   <li>Drop fragments: a Chinese string is removed if a longer kept string containing it
 *       appears at least 80% as often (台積 inside 台積電).</li>
 *   <li>Score {@code pages × ln(1 + count) × background rarity} and take the best with
 *       {@link TopK} (a min-heap); of two overlapping terms only the better one is kept.</li>
 * </ol>
 */
public class KeywordExpander {

    static final int MIN_PAGES = 2;
    static final int MIN_COUNT = 3;
    static final double FRAGMENT_RATIO = 0.8;
    static final double RELATED_WEIGHT = 0.5;
    private static final String GRAMMAR_EDGES = "的了是在和與及或也都就而但其之為以於把被讓對向從到這那有個一不並所將已很嗎呢吧啊";

    private final BackgroundCorpus background;
    private final TextNormalizer normalizer = new TextNormalizer();
    private final Set<String> stopwords;

    public KeywordExpander(BackgroundCorpus background) {
        this.background = background;
        this.stopwords = loadStopwords(normalizer);
    }

    /** Related terms learned from pages (their title and body are normalized first). */
    public List<RelatedTerm> expandPages(List<WebPage> pages, List<Keyword> keywords, int k) {
        return expand(pages.stream().map(p -> normalizer.normalize(p.title() + "\n" + p.body())).toList(), keywords, k);
    }

    /**
     * Related terms for {@code keywords}, best first.
     *
     * @param pageTexts the top pages' text (title + body), normalized
     * @param k         how many terms at most
     */
    public List<RelatedTerm> expand(List<String> pageTexts, List<Keyword> keywords, int k) {
        Map<String, Integer> pages = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        List<String> keywordTexts = keywords.stream().map(Keyword::text).toList();
        for (String text : pageTexts) {
            Map<String, Integer> pageCounts = TermCounter.count(withoutKeywords(text, keywordTexts));
            pageCounts.forEach((term, n) -> {
                pages.merge(term, 1, Integer::sum);
                counts.merge(term, n, Integer::sum);
            });
        }
        Set<String> kept = new HashSet<>();
        for (String term : counts.keySet()) {
            if (pages.get(term) >= MIN_PAGES && counts.get(term) >= MIN_COUNT
                    && !stopwords.contains(term) && !isKeyword(term, keywordTexts) && !hasGrammarEdge(term)) {
                kept.add(term);
            }
        }
        removeFragments(kept, counts);

        List<RelatedTerm> scored = new ArrayList<>();
        for (String term : kept) {
            double score = pages.get(term) * Math.log(1 + counts.get(term)) * background.idf(term);
            if (score > 0) {
                scored.add(new RelatedTerm(term, pages.get(term), counts.get(term), score));
            }
        }
        Comparator<RelatedTerm> better = Comparator.comparingDouble(RelatedTerm::score)
                .thenComparingInt(t -> t.term().length())
                .thenComparing(RelatedTerm::term, Comparator.reverseOrder());
        List<RelatedTerm> best = new ArrayList<>();
        for (RelatedTerm candidate : TopK.largest(scored, 3 * k, better)) {
            if (best.size() < k && best.stream().noneMatch(t -> overlaps(t.term(), candidate.term()))) {
                best.add(candidate);
            }
        }
        return best;
    }

    /** The typed keywords (weight 1.0) followed by the related terms (weight 0.5). */
    public static List<Keyword> withRelated(List<Keyword> keywords, List<RelatedTerm> related) {
        List<Keyword> all = new ArrayList<>(keywords);
        for (RelatedTerm term : related) {
            all.add(new Keyword(term.term(), RELATED_WEIGHT, term.term()));
        }
        return all;
    }

    /**
     * Replaces every keyword occurrence with a separator. Chinese keywords anywhere; English
     * keywords only as whole words ({@code agent} is cut from "ai agent tools", not from "agents").
     */
    static String withoutKeywords(String text, List<String> keywordTexts) {
        String result = text;
        for (String keyword : keywordTexts) {
            if (TermCounter.isChinese(keyword.replace(" ", ""))) {
                result = result.replace(keyword, " | ");
            } else {
                result = result.replaceAll("(?<![a-z0-9])" + Pattern.quote(keyword) + "(?![a-z0-9])", " | ");
            }
        }
        return result;
    }

    /** English: the same word or its plural. Chinese: inside a keyword or containing one. */
    private static boolean isKeyword(String term, List<String> keywordTexts) {
        for (String keyword : keywordTexts) {
            for (String word : keyword.split(" ")) {
                if (samePluralOrSingular(term, word)) {
                    return true;
                }
            }
            if (TermCounter.isChinese(term) && (keyword.contains(term) || term.contains(keyword))) {
                return true;
            }
        }
        return false;
    }

    /** {@code task} / {@code tasks}, {@code box} / {@code boxes}, or the same word. */
    private static boolean samePluralOrSingular(String a, String b) {
        return a.equals(b) || a.equals(b + "s") || b.equals(a + "s") || a.equals(b + "es") || b.equals(a + "es");
    }

    private static boolean hasGrammarEdge(String term) {
        return TermCounter.isChinese(term)
                && (GRAMMAR_EDGES.indexOf(term.charAt(0)) >= 0
                    || GRAMMAR_EDGES.indexOf(term.charAt(term.length() - 1)) >= 0);
    }

    /** Removes Chinese strings that mostly appear inside a longer kept string. */
    private static void removeFragments(Set<String> kept, Map<String, Integer> counts) {
        Map<String, Integer> longestCover = new HashMap<>(); // substring -> highest count of a longer kept string
        for (String longer : kept) {
            if (!TermCounter.isChinese(longer)) {
                continue;
            }
            for (int n = TermCounter.MIN_CHINESE; n < longer.length(); n++) {
                for (int i = 0; i + n <= longer.length(); i++) {
                    longestCover.merge(longer.substring(i, i + n), counts.get(longer), Math::max);
                }
            }
        }
        kept.removeIf(term -> longestCover.getOrDefault(term, 0) >= FRAGMENT_RATIO * counts.get(term));
    }

    /** Chinese: one inside the other. English: singular and plural of the same word. */
    private static boolean overlaps(String a, String b) {
        if (TermCounter.isChinese(a) && TermCounter.isChinese(b)) {
            return a.contains(b) || b.contains(a);
        }
        return samePluralOrSingular(a, b);
    }

    /** Both stopword lists, normalized like page text. */
    private static Set<String> loadStopwords(TextNormalizer normalizer) {
        Set<String> words = new HashSet<>();
        for (String file : List.of("/stopwords_en.txt", "/stopwords_zh.txt")) {
            try (InputStream in = KeywordExpander.class.getResourceAsStream(file)) {
                if (in == null) {
                    continue;
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line; (line = reader.readLine()) != null; ) {
                    String word = normalizer.normalize(line.replaceAll("#.*", ""));
                    if (!word.isEmpty()) {
                        words.add(word);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return words;
    }
}
