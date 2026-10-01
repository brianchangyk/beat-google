# PLAN.md — Implementation Specs

Java 17 + Spring Boot. Each stage lists: **goal, design, algorithm, output, acceptance
criteria**. Percentages are the course grade milestones. Guiding rule: **simple code built
on the course's data structures**.

---

## 1. DSA map (what the course topics are used for)

| Course topic | Class | Used in |
|---|---|---|
| String pattern matching (**Boyer-Moore**, last-occurrence rule) | `dsa.BoyerMooreMatcher` | counting keyword appearances (Stage 1) |
| Sorting (**merge sort**, stable) | `dsa.MergeSort<T>` | ranking pages and sites (Stages 1–3) |
| **Trees** + traversals (pre-order, post-order) | `model.WebTree`, `model.WebNode` | site score by post-order; printing by pre-order (Stage 2) |
| **Graph search** (links can form cycles): **best-first search** with a priority queue; BFS order on ties | `rank.SiteCrawler` | building the site tree (Stage 2) |
| **Hash tables** (`HashMap`, `HashSet`) | everywhere | visited set, keyword counts, term frequencies |
| **Heap / priority queue** (array-based binary min-heap; reversed comparator = max-heap) | `dsa.MinHeap<T>` | the crawler's frontier: most promising link first (Stage 2); top-k related keywords (Stage 4) |
| Lists (`ArrayList`) | models | keyword lists, children of a tree node |

The `dsa` classes (Boyer-Moore, merge sort, min-heap) are hand-written and fully tested. The tree is the project's own
class. `java.util` lists, maps, sets and `ArrayDeque` are used as normal.

---

## 2. Shared foundation

### 2.1 Models (`model/`)

```java
record Keyword(String text, double weight) {}            // text is normalized; weight 1.0 by default

class WebPage {                                          // one fetched page
    String url;  String finalUrl;  int status;
    String title;  String body;                          // body = visible text without title, nav, footer, scripts
    List<Link> links;                                    // absolute http(s) links with their text
    String error;                                        // null if OK
}

record Link(String url, String text) {}                 // text = visible link text

record KeywordCount(int title, int body) { int total(); }

class WebNode {                                          // a node of the site tree
    WebPage page;  int depth;
    Map<String, KeywordCount> counts;
    double ownScore;                                     // this page only
    double nodeScore;                                    // ownScore + children's nodeScore (post-order)
    double bestScore;                                    // highest ownScore in this subtree (post-order)
    List<WebNode> children;
}

class WebTree {                                          // one site
    WebNode root;
    double computeScores();                              // post-order traversal: nodeScore and bestScore
    double siteScore(SiteScoreMode mode, double otherPagesWeight);   // BEST or SUM
    String print();                                      // pre-order traversal, indented
    int size();
}

record RankedPage(int rank, String url, String title, double score,
                  Map<String, KeywordCount> counts, String error, Integer originalRank) {}
record RankedSite(int rank, String rootUrl, double score, int pages, WebTree tree,
                  Integer originalRank) {}
record SearchHit(int rank, String url, String title, String snippet) {}
```

### 2.2 Text and Chinese (`text/`)

Traditional Chinese, Simplified Chinese, English and mixed text all work.

1. **Decoding:** Jsoup uses the HTTP `charset`, then `<meta charset>`. Big5 pages decode with
   Java's `Big5`/`MS950` charsets. A fixture test covers Big5.
2. **`TextNormalizer.normalize(text)`**, applied to page text **and** keywords the same way:
   Unicode NFKC (full-width → half-width), lowercase, Simplified → Traditional with
   `opencc4j`'s `ZhTwConverterUtil` (also maps mainland terms to Taiwan terms:
   人工智能 → 人工智慧, 软件 → 軟體), collapse whitespace. After this, `机器学习` matches `機器學習`.
3. **`QueryParser.parse(query)`**: split on spaces (including the full-width space) and
   on `,` `，` `、`; text in `"..."` or `「...」` stays one phrase; duplicates removed.
   `AI 代理` → `ai`, `代理`.
4. **Matching (`rank.WordCounter`)** uses `BoyerMooreMatcher` on normalized text. The
   last-occurrence table is a `HashMap<Character, Integer>` instead of an array, because
   Chinese characters make the alphabet too large for an array.
   - Chinese keyword: every occurrence counts (Chinese has no spaces between words).
   - English keyword: an occurrence counts only if the characters before and after are not
     English letters or digits, so `ai` is not counted in `said` but is counted in `AI代理`.
   - Known limitations: `大學` also counts inside `大學生`; no plural handling (`agent` ≠ `agents`).
5. Everything is UTF-8 (files, JSON, HTML). The web page uses a CJK-capable font stack.

### 2.3 Fetching (`fetch/`)

```java
interface PageFetcher { WebPage fetch(String url, FetchOptions options); }   // never throws for network problems
record FetchOptions(String acceptLanguage, boolean refresh) {}
```
- `Accept-Language` follows the query: all-English keywords ask for `en` first, Chinese or
  mixed keywords for `zh-TW` first (some sites, e.g. aws.amazon.com, serve a different
  language at the same URL). The cache keeps each language version separately.
- `JsoupPageFetcher`: User-Agent `BeatGoogleBot/0.1 (NCCU course project; +<repo URL>)`,
  10 s timeout, max 2 MB, HTML only (PDF etc. → `error`), follows redirects, 0.5 s delay per
  host ("politeness": don't overload a site; configurable, `beatgoogle.crawl.delay-millis`) (requests to different hosts run in parallel), obeys `robots.txt` (`RobotsRules`:
  `User-agent` / `Disallow` / `Allow` prefixes, longest match wins; 2xx = its rules,
  4xx = allow all, 5xx = block all, network error = report it and retry next time).
- `CachedPageFetcher` (decorator around any `PageFetcher`): saves each page as a JSON file in
  `cache/pages/` so a second run makes no network requests; `refresh=true` re-downloads.
  Definite answers are cached (also HTTP 404/403, non-HTML, robots block); network errors
  (timeouts, refused connections) are not, because they are often temporary.
- Parsing (`HtmlParser`, Jsoup): title, visible body text, links. `script`, `style`, `nav`,
  `footer` are removed from the text; links are taken before removal. Charset: HTTP header,
  then `<meta>`; `big5` is decoded as `MS950`, `gb2312`/`gbk` as `GB18030` (supersets).
- `UrlNormalizer`: lowercase scheme/host, punycode for Chinese domains, no default port or
  `#fragment`, no `utm_*`/`fbclid`/`gclid`, non-ASCII percent-encoded, so encoded and decoded
  Chinese URLs are equal.

---

## Stage 1 — Page Ranking (30%+)

**Goal:** given keywords (with weights) and URLs, return each URL's rank, score and
per-keyword counts.

**Algorithm**
1. Fetch each URL (cached). A failure gives a result with `error` and score 0.
2. `WordCounter` counts each keyword in the title and in the body with Boyer-Moore.
3. `PageScorer`: `score = Σ_k weight_k × (3 × titleCount_k + bodyCount_k)` (title
   bonus 3, configurable in `application.properties`).
4. Sort with `MergeSort` by score descending; ties by URL; errors last.

**Interface:** `GET /api/pages?keywords=ai agent&urls=URL1,URL2&refresh=false`, or
`POST /api/pages` with `{"keywords": "...", "urls": [...], "refresh": false}` (max 20 URLs;
bad input gives `400 {"error": "..."}`). Returns JSON:
```json
{"keywords": [{"text": "機器學習", "weight": 1.0}, {"text": "代理", "weight": 1.0}],
 "results": [{"rank": 1, "url": "...", "title": "...", "score": 153.0,
              "counts": {"機器學習": {"title": 0, "body": 3}, "代理": {"title": 2, "body": 144}},
              "error": null, "originalRank": null}]}
```
Weights can be given as `ai:2 agent` (default weight 1; `：` works too).

**Acceptance criteria**
- [ ] Unit tests: `BoyerMooreMatcher` (agrees with brute force on many cases, overlapping
      patterns, empty input), `MergeSort` (stable, empty, one element, duplicates),
      `WordCounter` (boundaries, `AI代理`, `机器学习` vs `機器學習`), `PageScorer`
      (hand-computed), `QueryParser` (full-width space and comma, `、`, quotes).
- [ ] A dead link, a PDF, a redirect and an empty page don't crash; they get score 0.
- [ ] A second run makes no network requests (cache).
- [ ] Works on 10 real URLs, at least 4 Chinese (including one Simplified).

---

## Stage 2 — Site Ranking (50%+)

**Goal:** rank whole sites, including their sub-pages, and show the tree with counts.

**Algorithm**
1. **Best-first search** from the site's start URL. Discovered links wait in a **priority
   queue** (`MinHeap` with a "most promising first" comparator). A link's priority is guessed
   before fetching it (`LinkPriority`):
   `priority = Σ weight × (2 × keyword hits in the link text + keyword hits in the URL path)`.
   Equal priorities come out in the order they were found, so with no keyword hits the crawl
   is a plain BFS. A `HashSet` of visited URLs stops cycles; each URL is queued once.
2. Follow only links on the same host (`www.` ignored) that don't end in a non-HTML extension
   (`.pdf`, `.jpg`, ...). Limits: `maxDepth = 2`, at most `maxPages = 20` pages fetched per
   site (configurable). Because the budget goes to the most promising links, the crawl can
   reach depth 2 on big sites instead of filling depth 1 with menu pages.
3. The page that first linked to a URL becomes its parent → a **tree** (`WebTree`). A second
   `HashSet` holds each page's content (title + text): a page with the same content as one
   already in the tree (e.g. the same page with another tracking parameter) is skipped.
4. Score every node with the Stage 1 scorer (`ownScore`).
5. **Post-order traversal:** `nodeScore = ownScore + Σ children.nodeScore` (all pages) and
   `bestScore = max(ownScore, children.bestScore)` (best page). Site score
   (`beatgoogle.score.site-mode`):
   - `best` (default): `best page + 0.1 × (all pages − best page)`. One excellent page beats
     many so-so pages; the other pages break ties. Example: site A = one page of 100,
     site B = 20 pages of 6: A = 100, B = 6 + 0.1 × 114 = 17.4 → A wins.
   - `sum`: all pages added up (B = 120 would win).
6. Sort sites with `MergeSort`.

**Interface:** `GET /api/sites?keywords=...&urls=ROOT1,ROOT2&siteScore=best|sum&refresh=false`
(max 10 sites; `siteScore` defaults to the setting) returns `{keywords, siteScore, results:
[{rank, rootUrl, score, bestPageScore, totalScore, pages, printedTree, tree}]}`, where
`tree` is the nested JSON tree (`url, title, depth, counts, ownScore, nodeScore, error,
children`) and `printedTree` is the **pre-order** text form (keyword totals = title + body):
```
https://a.tw/  ai:2 代理:0  (own 2.0, total 6.0)
  /a  ai:3 代理:0  (own 3.0, total 4.0)
    /a/1  ai:1 代理:0  (own 1.0, total 1.0)
  /b  ai:0 代理:0  (own 0.0, total 0.0)
```

**Acceptance criteria**
- [x] Tests on a fake site (fake `PageFetcher`) with a cycle, duplicate links, relative
      links, an off-site link and a PDF link.
- [x] Depth and page limits respected; every node has counts.
- [x] Post-order scores (sum and best) checked by hand on a small tree; pre-order print checked.
- [x] Best-first: with a small budget the most promising links are fetched, also deeper ones.
- [x] `best` mode lets one excellent page beat many so-so pages; `sum` does the opposite.
- [x] A fake Chinese site (Chinese URL paths, Big5 page) works.

---

## Stage 3 — Refine Google's Ranking (70%+)

**Goal:** given only keywords, get Google's top results, then re-rank them.

### 3.1 Search provider
```java
interface SearchProvider { List<SearchHit> search(String query, int n); }
```
- `SerpApiProvider`: real Google results through SerpApi
  (`https://serpapi.com/search.json?engine=google&q=...&api_key=...`; Chinese queries add
  `google_domain=google.com.tw&gl=tw&hl=zh-tw`). Reads `organic_results[]`. Key from the
  `SERPAPI_API_KEY` environment variable; a missing or invalid key gives a clear message.
- `FileSearchProvider`: reads saved results (JSON) for tests and replays.
- Decision: the Google Custom Search API is closed to new customers; SerpApi returns real
  Google rankings with a free plan (250 searches/month). No scraping of Google.

### 3.2 Quota control (`QueryBudget`)
- Every search result is saved in `cache/search/<hash>.json`; the same query (after
  normalization) is never paid for twice.
- A counter file `cache/budget.json` counts paid calls per month; default limit 240,
  and the last 60 are reserved for the live demo (only the web UI may use them).
- One user search = **1 API call** (10 results). Stage 4 adds at most 1 more.

### 3.3 Algorithm
1. Search → top 10 hits, keep each hit's Google rank.
2. For each hit, build a small tree: the hit page as root plus up to 5 linked pages on the
   same host (depth 1). Score with Stage 2 (post-order).
3. Sort with `MergeSort`; output `originalRank`, `newRank` and the change.

**Acceptance criteria**
- [ ] `SerpApiProvider` tested with saved JSON responses (no real calls), including an
      error response and a missing key.
- [ ] `QueryBudget` tested: cache hits are free, the limit and demo reserve are enforced.
- [ ] Re-running a query costs zero API calls.
- [ ] Output shows original vs. new rank; works for an English and a Chinese query.

---

## Stage 4 — Semantic Analysis (80%+)

**Goal:** find related keywords from the top results and use them to improve the ranking.

**Algorithm**
1. Take the top 5 pages after Stage 3.
2. Split their text into candidate terms: English words (3+ letters) and Chinese words
   (segmented with `jieba-analysis`, 2+ characters); drop stopwords
   (`stopwords_en.txt`, `stopwords_zh.txt`) and the original keywords.
3. Count with a `HashMap`: how many of the 5 pages contain the term, and how often.
   Keep terms found in at least 2 of the 5 pages; term score = pages × log(1 + count).
4. Pick the **top 5 terms with a min-heap** of size 5 (`MinHeap` from Stage 2, O(n log k)).
5. New keyword list = original keywords (weight 1.0) + related terms (weight 0.5).
   Re-score the pages already fetched (no extra API call), then optionally search once
   more with the original keywords + the top 2 related terms (1 API call) and merge.

**Output:** related terms with scores, and the re-ranked list.

**Acceptance criteria**
- [ ] Top-k tests (matches sorting, ties, k larger than n), using `MinHeap` from Stage 2.
- [ ] Expansion tests on English and Chinese fixtures where the right related term is
      known; no stopwords or single characters in the output.
- [ ] Original keywords are never removed or outweighed.
- [ ] One search with expansion costs at most 2 API calls.

---

## Stage 5 — Publish (90%+)

- **Web page** (Thymeleaf, `/`): search box, "use related keywords" checkbox, results
  table (new rank, Google rank, change, score, title, link), related keywords, and a
  collapsible site tree per result. Works with Chinese input (full-width comma/space).
  Shows the remaining monthly searches.
- **REST API:** `/api/pages`, `/api/sites`, `/api/search?q=...&expand=true` (JSON, UTF-8).
- **Limits:** max 5 keywords, max 10 results, request timeout. The public page offers only
  keyword search (no user-supplied URLs), so the server cannot be pointed at internal
  addresses.
- **Deploy:** `Dockerfile`, deployed to Render (or similar), `SERPAPI_API_KEY` as a secret.
  Public URL in the README.

**Acceptance criteria**
- [ ] `MockMvc` tests for each endpoint (with `FileSearchProvider`), including Chinese.
- [ ] The deployed URL works from a clean browser and a phone.
- [ ] README has run, deploy and usage instructions.

---

## Stage 6 — Compare with LLMs (100%+)

- **Queries:** about 20 (≈ 8 Traditional Chinese, 8 English, 4 mixed), fixed before tuning,
  in `eval/queries.json`. Their Google results are fetched once and saved.
- **Systems:** (1) Google order, (2) our re-ranking, (3) our re-ranking + related keywords,
  (4) ChatGPT / Gemini / Claude given the same prompt ("top 10 URLs for these keywords",
  answers pasted in by hand into `eval/llm/`).
- **Metrics** (small Java class `EvalRunner` → `eval/results.csv`): precision@10 from our
  own relevance labels (0/1, one CSV), top-10 overlap between systems, how many LLM URLs
  actually exist (fetch check). Charts can be made in a spreadsheet.
- **Report:** method, results, discussion (where we win/lose and why), limitations.

---

## Stage gates
Work strictly stage by stage. At the end of each stage Claude Code writes a verification
report in `eval/NOTES.md` and **stops**. The user tests, commits, tags `stage-N`, and asks
to continue. Claude Code never commits, tags or pushes on its own.

## Known limitations (for the report)
JavaScript-rendered pages show only their static HTML; some sites block crawlers
(Wikipedia returns HTTP 403 to unregistered bots); substring matching for Chinese
(`大學` in `大學生`); no plural handling; search quota of 250/month.
