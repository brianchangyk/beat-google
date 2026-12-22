package tw.edu.nccu.beatgoogle.search;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.rank.WordCounter;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * Generic job-page detector used to put a searched company's job openings (including its
 * group subsidiaries, e.g. 永豐銀行 for 永豐金控) at the top of the ranking.
 *
 * <p>Uses {@link WordCounter} (Boyer-Moore) on normalized text and percent-decoded URLs.
 */
@Component
public class JobPageDetector {

    /** Job-posting words (Traditional Chinese + English, matched after normalization). */
    private static final List<String> JOB_TERMS = List.of(
            "職缺", "徵才", "招募", "招聘", "應徵", "應聘", "履歷", "投遞",
            "儲備幹部", "職位", "求職", "實習", "正職", "工作機會", "加入我們",
            "人力銀行", "工作內容", "職務說明", "徵人", "誠徵", "策略人才",
            "careers", "career", "jobs", "job", "recruit", "recruitment",
            "hiring", "vacancy", "vacancies", "opening", "openings", "internship", "apply"
    );

    /** Minimum distinct job-posting terms required in a full page body when title/URL have none. */
    private static final int MIN_BODY_DISTINCT_JOB_TERMS = 3;

    /** Chinese holding/company suffixes stripped to derive a group root (longest first). */
    private static final List<String> ZH_GROUP_SUFFIXES = List.of(
            "股份有限公司", "金融控股", "控股集團", "有限公司", "金控", "控股", "集團", "公司"
    );

    /** English holding/company suffixes (whole-word, lowercase). */
    private static final Set<String> EN_GROUP_SUFFIXES = Set.of(
            "holdings", "holding", "group", "corp", "corporation", "inc", "ltd", "llc", "co"
    );

    /** Very common 2-char prefixes that must not be used alone as a subsidiary root. */
    private static final Set<String> GENERIC_ROOTS = Set.of(
            "台灣", "中華", "中國", "第一", "合作", "華南", "彰化", "土地", "國際", "台北", "全球", "亞洲"
    );

    private final WordCounter counter;
    private final TextNormalizer normalizer;
    private final Set<String> normalizedGenericRoots;

    public JobPageDetector(WordCounter counter, TextNormalizer normalizer) {
        this.counter = counter;
        this.normalizer = normalizer;
        Set<String> roots = new LinkedHashSet<>();
        for (String root : GENERIC_ROOTS) {
            roots.add(normalizer.normalize(root));
        }
        this.normalizedGenericRoots = Set.copyOf(roots);
    }

    /**
     * Whether job-page priority should run for this query: any query containing a job term
     * (e.g. 永豐金控 職缺, 台積電 職缺), or one company name with a corporate suffix (e.g. 永豐金控,
     * 永豐 金控, SinoPac Holdings). A single word without a suffix (資料分析師, 台積電) does not count:
     * on a career site a job title would make almost every page a "job page".
     */
    public boolean isJobPriorityQuery(List<Keyword> keywords, Keyword topic) {
        boolean hasSuffix = false;
        int names = 0;
        for (Keyword k : withoutTopic(keywords, topic)) {
            String text = normalizer.normalize(k.text());
            if (containsJobTerm(text)) {
                return true;
            }
            if (isCorporateSuffix(text)) {
                hasSuffix = true;
            } else if (!text.isEmpty()) {
                names++;
                hasSuffix |= endsWithCorporateSuffix(text);
            }
        }
        return hasSuffix && names == 1;
    }

    /** Whether a name ends with a company suffix, e.g. 永豐金控, 鴻海集團, sinopac holdings. */
    private static boolean endsWithCorporateSuffix(String normalized) {
        for (String suffix : ZH_GROUP_SUFFIXES) {
            if (normalized.length() > suffix.length() && normalized.endsWith(suffix)) {
                return true;
            }
        }
        int lastSpace = normalized.lastIndexOf(' ');
        return lastSpace > 0 && EN_GROUP_SUFFIXES.contains(normalized.substring(lastSpace + 1));
    }

    /**
     * Whether {@code page} is a job page related to the searched company (or its group).
     * Requires both a company/group match and job-posting terms in the title, URL, or body
     * (at least {@value #MIN_BODY_DISTINCT_JOB_TERMS} distinct terms in a full body, or 1 in a snippet).
     */
    public boolean matches(String url, String title, WebPage page, boolean usedSnippet,
            List<Keyword> keywords, Keyword topic) {
        if (!isJobPriorityQuery(keywords, topic)) {
            return false;
        }
        String decodedUrl = decodedUrl(url);
        String body = page == null ? "" : page.body();
        String pageTitle = title == null ? "" : title;

        List<String> companies = companyTerms(keywords, topic);
        if (!companies.isEmpty() && !matchesAnyCompany(pageTitle, decodedUrl, body, companies)) {
            return false;
        }

        if (containsJobTerm(pageTitle) || containsJobTerm(decodedUrl)) {
            return true;
        }
        int distinctBodyTerms = countDistinctJobTerms(body);
        return usedSnippet ? distinctBodyTerms >= 1 : distinctBodyTerms >= MIN_BODY_DISTINCT_JOB_TERMS;
    }

    /** Extracts normalized company names and stripped group roots (e.g. 永豐金控 -> 永豐金控, 永豐). */
    List<String> companyTerms(List<Keyword> keywords, Keyword topic) {
        Set<String> terms = new LinkedHashSet<>();
        for (Keyword k : withoutTopic(keywords, topic)) {
            String text = normalizer.normalize(k.text());
            if (text.isEmpty() || isCorporateSuffix(text) || isPureJobKeyword(text)) {
                continue;
            }
            terms.add(text);
            String root = stripGroupSuffix(text);
            if (root != null) {
                terms.add(root);
            }
        }
        return List.copyOf(terms);
    }

    private List<Keyword> withoutTopic(List<Keyword> keywords, Keyword topic) {
        if (topic == null) {
            return keywords;
        }
        String topicText = normalizer.normalize(topic.text());
        List<Keyword> typed = new ArrayList<>();
        for (Keyword k : keywords) {
            if (!normalizer.normalize(k.text()).equals(topicText)) {
                typed.add(k);
            }
        }
        return typed;
    }

    private boolean matchesAnyCompany(String title, String decodedUrl, String body, List<String> companies) {
        for (String company : companies) {
            if (counter.occurrences(title, company) > 0
                    || counter.occurrences(decodedUrl, company) > 0
                    || counter.occurrences(body, company) > 0) {
                return true;
            }
        }
        return false;
    }

    private boolean containsJobTerm(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String term : JOB_TERMS) {
            if (counter.occurrences(text, term) > 0) {
                return true;
            }
        }
        return false;
    }

    private int countDistinctJobTerms(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int found = 0;
        for (String term : JOB_TERMS) {
            if (counter.occurrences(text, term) > 0) {
                found++;
                if (found >= MIN_BODY_DISTINCT_JOB_TERMS) {
                    return found;
                }
            }
        }
        return found;
    }

    private boolean isPureJobKeyword(String normalized) {
        for (String term : JOB_TERMS) {
            if (normalized.equals(term)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isCorporateSuffix(String normalized) {
        return ZH_GROUP_SUFFIXES.contains(normalized) || EN_GROUP_SUFFIXES.contains(normalized);
    }

    /** Strips a trailing holding/group suffix when the remaining root is specific enough. */
    private String stripGroupSuffix(String normalized) {
        for (String suffix : ZH_GROUP_SUFFIXES) {
            if (normalized.endsWith(suffix)) {
                String root = normalized.substring(0, normalized.length() - suffix.length()).strip();
                if (root.length() >= 2 && !normalizedGenericRoots.contains(root)) {
                    return root;
                }
                return null;
            }
        }
        int lastSpace = normalized.lastIndexOf(' ');
        if (lastSpace > 0) {
            String lastWord = normalized.substring(lastSpace + 1);
            if (EN_GROUP_SUFFIXES.contains(lastWord)) {
                String root = normalized.substring(0, lastSpace).strip();
                if (root.length() >= 3) {
                    return root;
                }
            }
        }
        return null;
    }

    /** Decoded host, path and query with underscores turned into spaces for whole-word English checks. */
    private static String decodedUrl(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        String raw;
        try {
            URI uri = URI.create(url);
            raw = (uri.getHost() == null ? "" : uri.getHost())
                    + (uri.getRawPath() == null ? "" : uri.getRawPath())
                    + (uri.getRawQuery() == null ? "" : " " + uri.getRawQuery());
        } catch (IllegalArgumentException e) {
            raw = url;
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8).replace('_', ' ');
        } catch (IllegalArgumentException e) {
            return raw.replace('_', ' ');
        }
    }
}
