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
| **Heap / priority queue** (array-based binary min-heap; reversed comparator = max-heap) | `dsa.MinHeap<T>`, `dsa.TopK` | the crawler's frontier: most promising link first (Stage 2); top-k related terms (Stage 4) |
| Lists (`ArrayList`) | models | keyword lists, children of a tree node |

The `dsa` classes (Boyer-Moore, merge sort, min-heap) are hand-written and fully tested. The tree is the project's own
class. `java.util` lists, maps, sets and `ArrayDeque` are used as normal.

---

## 2. Shared foundation

### 2.1 Models (`model/`)

```java
record Keyword(String text, double weight, String display) {}   // text = matching form; display = as typed; weight 1.0 by default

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
  10 s timeout, max 2 MB, HTML only (PDF etc. → `error`), follows redirects, 0.25 s delay per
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
interface SearchProvider { String name(); List<SearchHit> search(String query, SearchLocale locale); }
```
- `SerpApiProvider`: real Google results through SerpApi
  (`GET https://serpapi.com/search.json?engine=google&q=...&api_key=...`). Taiwan
  (`ZH_TW`, any keyword with Chinese): `google_domain=google.com.tw&gl=tw&hl=zh-tw`;
  English (`EN`): `google.com`, `gl=us`, `hl=en`. Reads `organic_results[]` (`position`,
  `link`, `title`, `snippet`). Key from `SERPAPI_API_KEY` (`.env`). Errors become a
  `SearchException` with a message for the user: missing/invalid key → `NOT_CONFIGURED`
  (HTTP 503), out of searches → `BUDGET` (429), unreachable/other → `FAILED` (502).
  "No results" is an empty list, not an error.
- `FileSearchProvider`: replays saved results (`SavedSearch` JSON files) from a folder;
  a query matches a file with the same keywords in any order. Used by tests and by the
  replay mode `beatgoogle.search.provider=file` (no quota used).
- The query sent to Google is **exactly what the user typed** (only leading/trailing spaces
  removed). The normalized keywords are used only for our matching and the cache key.
  Results show the keywords as typed (`Keyword.display`); the matching form can differ
  (the surname 郁 becomes 鬱 when matching, because 郁 is also the Simplified form of 鬱).
- Decision: the Google Custom Search API is closed to new customers; SerpApi returns real
  Google rankings with a free plan (250 searches/month). No scraping of Google.

### 3.2 Quota control (`SearchService` + `QueryBudget`)
- Every search result is saved in `cache/search/<hash>.json`; the key is provider + locale +
  the sorted keyword texts, so `代理 机器学习` and `機器學習，代理` are paid for only once.
- `QueryBudget` counts paid searches per calendar month in `cache/budget.json`: limit 240,
  development (API, eval collection) stops at 180, the last 60 are for the demo web page
  (Stage 5). A search is counted **before** it is sent, so a timed-out search also counts
  (SerpApi may have billed it); our count can only be higher than SerpApi's, never lower.
- One user search = **1 API call** (Google's first page, usually 6–9 regular results).

### 3.3 Algorithm (`GoogleReranker`)
1. Search → Google's results (the same page listed twice is kept once), each with its Google rank.
2. For each result, a small tree: the result page plus its **5 most promising same-site
   links** (best-first crawl from Stage 2, depth 1; `beatgoogle.search.sub-pages=3`).
   Results are crawled in parallel (5 threads).
3. If a result page **cannot be used** (fetch error such as HTTP 403 or robots.txt, or a
   page with no text at all, e.g. JavaScript-only), **Google's title + snippet** are scored
   in its place.
4. **One flat list of pages:** all pages of all trees, each page once (hash map by
   normalized URL; a page shared by several results, such as a site's homepage, appears once
   and remembers every result it was found through).
5. **Page score = own score (Stage 1) × keyword coverage**, where coverage is the share of
   the keywords (by weight) that appear on the page: a page with only 政大 for `郁方 政大`
   counts half. Google's results are always listed; found pages only if their score is > 0.
6. Sort with `MergeSort`: highest score first; ties: Google's results first, in Google's
   order, then found pages.
7. **At most 3 pages per site first** (`beatgoogle.search.max-per-site=3`, 0 = off): a site's
   4th and later pages move below all other sites' pages (still in score order, not removed).
   Which 2 stay up: the site's best **search result** (a page Google returned), if it has one,
   plus its next best page; so pages found *through* a Google result can never push that
   result itself down. Sites are counted by host without `www.`.

Why one flat list (decided with the user after the `郁方 政大` check): with one score per
Google result (its tree combined), results from the same site were lifted by shared pages
(the department homepage) and the best page found (郁方's faculty profile, which Google did
not list) was hidden inside a result. Ranking pages directly removes both problems and lets
us show better pages than Google's, while each Google result still shows its Google rank.

**Interface:** `GET /api/search?q=郁方 政大&refresh=false` returns
`{query, keywords, locale, fromCache, searchesLeft, googleResults, results: [{rank, url, title,
score, ownScore, coverage, counts, googleRank, rankChange, foundVia, snippet, usedSnippet,
fetchError}]}`; `googleRank`/`rankChange` are `null` for pages found through a result.

**Evaluation data:** `eval/queries.json` (20 queries, frozen 2026-10-01).
`./mvnw spring-boot:run -Dspring-boot.run.arguments="--collect-eval --spring.main.web-application-type=none"`
saves Google's results for each query in `eval/search_results/serpapi/<id>.json`
(committed; skips existing files; a failed query is retried on the next run).

**Acceptance criteria**
- [x] `SerpApiProvider` tested with saved JSON responses (no real calls), including an
      error response and a missing key.
- [x] `QueryBudget` tested: cache hits are free, the limit and demo reserve are enforced.
- [x] Re-running a query costs zero API calls.
- [x] Output shows original vs. new rank; works for an English and a Chinese query.
- [x] Blocked and empty result pages are scored from Google's title + snippet.
- [x] One flat list: shared pages listed once, score × keyword coverage, found pages can
      outrank Google's results.
- [x] At most 3 pages per site before other sites' pages.

---

## Stage 4 — Semantic Analysis (80%+)

**Goal:** learn **related terms** from the best pages of a search and use them to improve the
ranking (pseudo-relevance feedback), without a dictionary or word-splitting library.

**Why no word splitter:** `jieba-analysis` (2015, mainland dictionary) was tried on real text
and split Taiwan terms and names badly (台積電法說會 → 台積 / 電法 / 說 / 會; 政大資管系 →
政大資 / 管系). Instead, the pages themselves define the words: a real word or name appears
as the same block of characters again and again across several top pages.

**Algorithm** (`/api/search?expand=true`)
1. Take the **top 5 pages** of the Stage 3 list, **one page per site** (pages we could not
   read are skipped). One per site, so a site's repeated menus cannot pass step 3.
2. **Cut the typed keywords out** of each page's normalized text (each occurrence becomes a
   separator; English keywords only as whole words), so no term can contain, overlap or
   straddle a keyword (臺積電法說會毛利率 → | | 毛利率).
3. **Count candidate terms** (`TermCounter`, `HashMap`): every 2–6-character Chinese string
   and every English word of 3+ letters.
4. **Filter:** keep terms that appear in **at least 2 of the 5 pages** and **3+ times** in
   total; drop stopwords and web boilerplate (`stopwords_zh.txt`, `stopwords_en.txt`),
   plurals of English keywords (`agents` for `agent`), Chinese strings inside a keyword, and
   Chinese strings that start or end with a grammar character (的, 是, 在, 與, …). Drop a
   **fragment**: a string is removed if a longer candidate containing it occurs at least 80%
   as often (台積 inside 台積電).
5. **Score** (TF-IDF): `pages in the top 5 × ln(1 + count) × ln(N / (1 + background pages))`.
   The **background** (`BackgroundCorpus`) is a stored table of how many of N ordinary
   pages contain each term (`src/main/resources/background-terms.json`, built from the page
   cache with `--build-background`; terms in fewer than 2 background pages count as rare).
   Common words (使用, 什麼, these) get a low weight; topic words (毛利率, 資本支出) a high one.
6. **Top 5 terms with the heap** (`dsa.TopK` on `MinHeap`, O(n log k)); of two overlapping
   terms (毛利 / 毛利率, task / tasks) only the higher-scoring one is kept.
7. **Re-score the pages we already have** with the typed keywords (weight 1.0) plus the
   related terms (weight 0.5). **Coverage still counts only the typed keywords**, so a page
   needs the user's own words to score at all: related terms can never outweigh them.
   Re-sort with merge sort and the 2-per-site rule; each page shows its rank before.
8. **Optional extra search** (`&extraSearch=true`, off by default, 1 more SerpApi search):
   the typed query plus the top 2 related terms; its new results (pages only, no sub-pages)
   join the list. At most 2 searches per user query.

**Output:** `relatedTerms` (term, pages, count, score), `extraQuery` (if an extra search was
made), `googleRelatedSearches` (Google's own suggestions, stored for comparison only), and per
page `rankBefore` (and `extraRank` for pages from the extra search).

**Interface:** `GET /api/search?q=...&expand=true[&extraSearch=true]` (see README for all fields).
Rebuild the background after caching more pages:
`./mvnw spring-boot:run -Dspring-boot.run.arguments="--build-background --spring.main.web-application-type=none"`.

**Acceptance criteria**
- [x] Top-k tests (agrees with sorting, ties, k larger than n), using `MinHeap` from Stage 2.
- [x] Term extraction tests on English and Chinese fixtures where the right related term is
      known; no stopwords, single characters or fragments in the output.
- [x] Typed keywords are never removed or outweighed (a page with only related terms scores 0).
- [x] One search with expansion costs at most 2 API calls; repeating it costs 0.
- [x] Real check on 3 cached queries (≥ 1 Chinese): the related terms make sense.

---

## Stage 5 — Publish (90%+)

- **Web page** (Thymeleaf, English, `/`): search box, "Use related terms" and "Search again
  with them" options, searches left today / this month, results (rank, title link, address,
  score, source with ↑/↓ change or "found via Google #n", rank before expansion, keyword
  counts, snippet), related terms and Google's suggestions. Chinese input works; phone layout.
- **Swagger:** springdoc-openapi at `/swagger-ui.html` (OpenAPI at `/v3/api-docs`), with a
  description for every endpoint, parameter and response field.
- **REST API:** `/api/search` everywhere; `/api/pages`, `/api/sites` only locally
  (`beatgoogle.web.url-apis-enabled`, set to false by the Dockerfile): they download any
  address they are given, which a public server must not do.
- **Limits** (team demo, kept simple): one **daily limit for the whole site** (20 new
  searches/day) on top of the monthly limit and the demo reserve (set `DEMO_RESERVE=0` on demo
  day); at most 5 keywords and 100 characters per query; a time limit per search (40 s;
  pages not loaded by then are scored from Google's snippet). Saved evaluation searches are
  free (used before paying).
- **Deploy:** `Dockerfile` + `render.yaml`, Render free plan from a private GitHub repo,
  `SERPAPI_API_KEY` as a secret. Public URL in the README.

**Acceptance criteria**
- [x] `MockMvc` tests for each endpoint and the page (fake search provider), including Chinese.
- [ ] The deployed URL works from a clean browser and a phone.
- [x] README has run, deploy and usage instructions.

---

## Change request (2026-10-27) — Site topic

The professor asked that the site be about one specific topic. Topic: **職涯** (career).
- `search.Topic` adds one topic keyword to every query: `beatgoogle.topic.zh=職涯` for Chinese
  and mixed queries, `beatgoogle.topic.en=career` for English-only queries (so they still go
  to google.com), weight `beatgoogle.topic.weight=1.0`. Empty = no topic.
- The topic is **sent to Google** (`軟體工程師` → `軟體工程師 職涯`) and **counts like a typed
  keyword**, also for coverage: a page without it gets at most half its score (one-word query).
- Not added if already typed: Chinese if a keyword contains it (职涯, 職涯規劃), English as a
  whole word (`career fair`, but not `careers`). It does not count toward the 5-keyword limit.
- Related terms cut the topic out like the typed keywords, so it never comes back as a term.
- Shown in the API (`topic`, and `query` = what Google was asked) and on the page.
- Saved evaluation searches were made without the topic, so they are **no longer used as free
  answers** (`seed-dir` empty, not copied into Docker). The files stay in git; they are not
  collected again (user decision).

---

## Stage 6 — Compare with LLMs (100%+)

> **DRAFT: waiting for the team's decision. Nothing of Stage 6 is built yet.**
> The open decisions are listed at the end of this section.
> Since the topic change, our engine adds 職涯 / career to every query; the saved Google results
> and the evaluation queries were made without it. To decide with the team: evaluation
> queries on the career topic, and the same topic in the LLM prompts.

**Goal (course slide):** "Wrap our search tricks to prompt" and "collect/compare outputs
against LLM services such as ChatGPT/Gemini/DeepSeek".

### 6.1 Systems compared
All on the same **20 frozen evaluation queries** (`eval/queries.json`: 8 Traditional
Chinese, 8 English, 3 mixed, 1 Simplified).

| # | system | how | search quota |
|---|---|---|---|
| 1 | Google | Google's own order (saved results) | free (saved) |
| 2 | BeatGoogle (Stage 3) | our ranking | free (saved searches) |
| 3 | BeatGoogle + related terms (Stage 4) | `expand=true` | free |
| 4 | BeatGoogle + search again | `extraSearch=true` | 20 searches (one per query) |
| 5–7 | ChatGPT, Gemini, DeepSeek | the prompt below | none (see 6.3) |
| (8) | optional: iterative related terms | repeat learn → search again, at most 2–3 rounds | 1 search per round per query |

### 6.2 The prompt ("our search tricks")
The same text goes to every model; only the keywords and related terms change. Rules 1–3 and
5 are our scoring rules (coverage, title bonus, keyword counts, 2 per site); rule 4 gives our
Stage 4 related terms exactly as our engine produced them (also imperfect ones, e.g. `face`
and `足夠` for `AI 代理`). Chinese and mixed queries use the Chinese template.

English template (example: `ai agent`, related terms from our engine):
```
You are a search engine. Find the 10 most relevant web pages on the internet today for
these keywords.

Keywords: ai agent

Choose and order them the way our search engine scores pages:
1. A page must contain all the keywords; pages with only some of them come last.
2. A keyword in the page title matters more than in the body text.
3. The more often the keywords appear in the body, the more the page is about the topic.
4. These related terms also show that a page is on topic: execution, actions, logic,
   autonomous, enterprise
5. At most 3 pages from the same website, so the results come from different sites.

Only list real URLs you are sure exist. Do not invent URLs.

Reply with this JSON only, no other text:
[
  {"rank": 1, "url": "https://...", "title": "page title", "reason": "one sentence why it is relevant"},
  ...
]
```

Chinese template (example: `AI 代理`):
```
你是一個搜尋引擎。請針對以下關鍵字，找出目前網路上最相關的 10 個網頁。

關鍵字：AI 代理

請依照我們搜尋引擎的評分方式來挑選與排序：
1. 網頁必須同時包含所有關鍵字；只包含部分關鍵字的網頁排在後面。
2. 關鍵字出現在網頁標題中，比出現在內文中更重要。
3. 關鍵字在內文中出現的次數越多，代表這個網頁越專注於此主題。
4. 這些相關詞也可以幫助判斷網頁是否切題：agent、模型、程式、足夠、face
5. 同一個網站最多選 2 個網頁，讓結果來自不同網站。
6. 優先選擇台灣的繁體中文網頁。

只列出你確定存在的真實網址，不要自行編造網址。

請只回傳以下 JSON 格式，不要加其他文字：
[
  {"rank": 1, "url": "https://...", "title": "網頁標題", "reason": "一句話說明為什麼相關"},
  ...
]
```

Optional **plain baseline** (to show whether our tricks help the LLM): "Find the 10 most
relevant web pages for: <keywords>", same JSON format.

### 6.3 Collecting the LLM answers
- **Proposed: by hand in the free chat apps** (no cost). 20 queries × 3 models = 60 prompts
  (120 with the plain baseline), split across the team.
- A script generates all prompts into one file; each answer is pasted into
  `eval/llm/<model>/<query-id>.json` (templates provided), with the model name and date.
- Alternative: the providers' APIs. They cost money (OpenAI needs prepaid credit; Gemini has
  a free tier with rate limits; DeepSeek needs a small top-up), likely well under US$1 per
  model for 20 queries; check current prices first. From code they usually do not browse
  the web, so they answer from memory (URLs may be outdated or invented); the chat apps may
  search the web. Answers change over time: record model and date.

### 6.4 Measurements
1. **Relevance (precision@k):** every unique URL from all systems' top k is labeled
   relevant (1) or not (0) by people, in one spreadsheet generated by a script; precision@k
   = share of relevant pages in a system's top k. Proposed k = 5 (about 300 URLs to label,
   split across the team; k = 10 doubles the work).
2. **Do the LLM URLs exist?** Each URL is opened automatically (HTTP check); dead and
   invented links are counted (hallucination rate).
3. **Overlap:** how many top-k results each system shares with Google and with each other.
4. Every measurement also **by language** (Chinese / English / mixed).

Output: `eval/results.csv`, charts, and a report: method, parameters, results, where we
win or lose and why, limitations.

### 6.5 Open decisions for the team
1. LLM answers by hand in the chat apps (free), or through the APIs (small cost)?
2. Models: ChatGPT, Gemini, DeepSeek (as on the slide)? Others?
3. Plain baseline prompt as well (60 → 120 prompts)?
4. Related terms in the prompt as our engine produced them, or cleaned by hand?
5. Labeling depth: top 5 or top 10? Who labels which queries?
6. Add the iterative related-terms search (slide's Stage 4: "iteratively do the same
   analysis") as one more system?

---

## Stage gates
Work strictly stage by stage. At the end of each stage Claude Code writes a verification
report in `eval/NOTES.md` and **stops**. The user tests, commits, tags `stage-N`, and asks
to continue. Claude Code never commits, tags or pushes on its own.

## Known limitations (for the report)
JavaScript-rendered pages show only their static HTML; some sites block crawlers
(Wikipedia returns HTTP 403 to unregistered bots); substring matching for Chinese
(`大學` in `大學生`); no plural handling; search quota of 250/month.
