# NOTES — design decisions and stage verification reports

Feeds the final report. One line per design decision; one verification report per stage.

## Design decisions

- **Java + Spring Boot, logic built on course DSA** (2026-10-01, professor's requirement).
  Boyer-Moore for keyword counting, merge sort for ranking, a tree with post-order /
  pre-order traversals for sites, BFS with a queue for crawling, hash maps for counting,
  a min-heap for top-k related keywords. See PLAN §1.
- **Spring Boot 4.1.1** (Phase 0). start.spring.io no longer offers 3.x; 4.1.1 is the current
  stable release and supports the installed Java 17.
- **Search provider: SerpApi** (2026-10-01). The Google Custom Search API is closed to new
  customers. SerpApi returns real Google rankings; free plan 250 searches/month.
- **Thymeleaf for the web page** (2026-10-01): one Java project, no separate frontend.
- **Scoring: `weight × (3 × titleCount + bodyCount)`** (2026-10-01): simple, course style.
- **Chinese: Taiwan conversion** (Phase 0). `ZhTwConverterUtil` (opencc4j) converts
  Simplified to Traditional *and* mainland terms to Taiwan terms (人工智能 → 人工智慧,
  软件 → 軟體), so a Taiwan user's keywords match Simplified pages. Plain
  `ZhConverterUtil` keeps 人工智能 / 軟件. Checked in `ChineseLibrariesTest`.
- **Title bonus 3** (Stage 1): a keyword in the title says much more about the page topic
  than one more body mention; 3 lets a title hit outweigh a couple of passing mentions
  without letting the title alone beat a page that is really about the topic.
- **Boyer-Moore table as a `HashMap<Character, Integer>`** (Stage 1): the textbook's array
  indexed by character does not work for Chinese (tens of thousands of characters).
- **Non-overlapping matches** (Stage 1): after a match, the search continues after it
  (`aa` in `aaaa` counts 2), so a keyword is never counted twice in the same characters.
- **English word boundaries checked by hand** (Stage 1): letters/digits/`_` around an English
  keyword reject the match; Chinese characters don't, so `ai` counts in `AI代理`. Java's
  `\b` treats Chinese characters as word characters and would miss it.
- **Spaces between Chinese characters are removed when normalizing** (Stage 1): jsoup's text
  turns a line break inside a Chinese sentence into a space, which would split words.
  Side effect: two separate blocks such as `<li>機器</li><li>學習</li>` can form 機器學習.
- **Queries are split before full normalization** (Stage 1): otherwise the space-removal
  above would merge `機器學習　代理` into one keyword.
- **Accept-Language follows the query language; cache key includes it** (Stage 1, carried
  over from the earlier Python prototype): `aws.amazon.com/what-is/ai-agents/` serves the
  Chinese page to `zh-TW` requests and the English page to `en` requests.
- **Network errors are not cached** (Stage 1 manual check): a temporary connect timeout on
  www.nccu.edu.tw was stored and stuck. Now only definite answers are cached (OK pages,
  HTTP 4xx/5xx, non-HTML, robots block); timeouts and refused connections are retried, also
  for robots.txt.
- **No retries inside one request** (Stage 1): kept simple; a failed page is an error row,
  and the next request tries again because network errors are not cached.
- **Wikipedia returns HTTP 403** to crawlers not registered with Wikimedia (any User-Agent).
  It shows as an error row; accepted (user decision after Stage 1).
- **Site score = best page + 0.1 × the other pages (default), or the sum** (Stage 2, user
  request after verification). With the plain sum, a site with many so-so pages beat a site
  with one excellent page (real check: iThome 500 vs the AWS AI-agent page 497). In `best`
  mode the best page counts fully and the rest at 10%, so quantity alone can hardly win, and
  the other pages still break ties. Post-order computes both the sum and the best page.
  Setting `beatgoogle.score.site-mode`; API parameter `siteScore=best|sum`.
- **Best-first crawling with a heap** (Stage 2, user request). With plain BFS the 20-page
  budget was used up at depth 1 on big sites, partly on pages scoring 0 (`/cfp`, `/search`).
  Now a link's priority is guessed before fetching: `2 × keyword hits in the link text +
  hits in the URL path` (weighted); the frontier is our `MinHeap` with a reversed order;
  ties keep discovery order (= BFS). Real check: iThome's tree now reaches the "AI代理" tag
  page and the articles under it (depth 2); the same budget collects 1016 points of relevant
  pages instead of 500. Needs the link text, so `WebPage.links` became `List<Link>` (model
  change approved by the user). It is a guess: a link that says only "read more" gets 0.
- **Politeness delay 0.5 s** (Stage 2, user request; was 1 s). Big sites don't notice 20
  requests 0.5 s apart; much faster risks HTTP 429, blocks or CAPTCHAs, and small sites can
  feel it. Only the first crawl waits; repeats come from the cache. Limits: depth 2, 20 pages per site.
- **Fetch budget counts every fetched page** (Stage 2): `maxPages` caps the network requests
  per site, including duplicates and broken links that are not added to the tree.
- **Broken sub-pages stay in the tree as leaves with an error** (Stage 2): they show broken
  links and score 0; they are not expanded.
- **Same page under two URLs is scored once** (Stage 2 real check): aws.amazon.com linked the
  same page as `/events/reinvent/?nc2=h_l1_f` and `?nc2=h_dsc_ex_s1`. The crawler keeps a
  hash set of page contents (title + text) and skips repeats; `UrlNormalizer` also drops
  `utm_*`, `fbclid`, `gclid`.
- **Sites are crawled in parallel (5 threads); pages of one site one by one** (Stage 2): the
  per-host delay makes same-site requests sequential anyway.
- **`.env` support** (Phase 0): `spring.config.import=optional:file:.env[.properties]`, so a
  local `.env` with `SERPAPI_API_KEY=...` works without exporting environment variables.

---

## Stage 0 verification report

**What was built**
- Spring Boot 4.1.1 project (Maven wrapper, Java 17, Spring Web MVC, Thymeleaf), package
  `tw.edu.nccu.beatgoogle`; dependencies `jsoup` 1.23.2 and `opencc4j` 1.14.0.
- `model/`: `Keyword`, `KeywordCount`, `WebPage`, `WebNode`, `WebTree`, `RankedPage`,
  `RankedSite`, `SearchHit` (PLAN §2.1). Tree traversals come in Stage 2.
- `config/BeatGoogleProperties` bound from `application.properties` (title bonus, crawl
  limits, delay, timeout, search budget).
- `.gitignore` (`cache/`, `.env`, `target/`), `.env.example`, README.

**Commands to run**
```bash
./mvnw test
./mvnw spring-boot:run      # starts on http://localhost:8080 (no pages yet; Ctrl+C to stop)
```

**Expected output**
- `./mvnw test`: `Tests run: 21, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.
- `spring-boot:run`: a line `Tomcat started on port 8080`. Opening the URL shows a
  "Whitelabel Error Page" (404) because no pages exist yet; that is expected.

**Tests (21)**: models (keyword validation, counts, failed pages, tree nodes, rank change),
settings binding, the Spring context, and the Chinese library checks (Simplified →
Traditional, Taiwan phrases, Big5 decoding with jsoup).

**Known limitations**: none yet.

**Open item for you**: sign up at serpapi.com (free plan) and put `SERPAPI_API_KEY=...` in a
`.env` file in the project folder. Needed from Stage 3, not before.

---

## Stage 1 verification report

**What was built**
- `dsa/BoyerMooreMatcher` (last-occurrence rule, `HashMap` table, non-overlapping matches)
  and `dsa/MergeSort` (stable, returns a new list).
- `text/TextNormalizer` (NFKC, lowercase, Simplified → Traditional with Taiwan terms,
  whitespace) and `text/QueryParser` (full-width space/comma, `、`, quotes, `word:2` weights).
- `fetch/`: `UrlNormalizer`, `HtmlParser` (title, body without nav/footer/scripts, links,
  Big5/GBK), `RobotsRules`, `JsoupPageFetcher` (robots.txt, 1 s per host, timeout, 2 MB cap,
  HTML only, parallel across hosts), `CachedPageFetcher` (JSON files in `cache/pages/`).
- `rank/WordCounter` (Boyer-Moore + English word boundaries), `rank/PageScorer`
  (`Σ weight × (3 × title + body)`), `rank/PageRanker` (merge sort: score, then URL; errors last).
- `web/PageRankController`: `GET` and `POST /api/pages`; bad input → `400 {"error": ...}`.

**Commands to run**
```bash
./mvnw test
./mvnw spring-boot:run          # in a second terminal:

# English
curl -G http://localhost:8080/api/pages --data-urlencode "keywords=ai agent" \
  --data-urlencode "urls=$(paste -sd, - < eval/urls_en.txt)"

# Chinese: Simplified input with a full-width comma, on Traditional + Simplified pages
curl -G http://localhost:8080/api/pages --data-urlencode "keywords=机器学习，代理" \
  --data-urlencode "urls=$(paste -sd, - < eval/urls_zh.txt)"

# Taiwan term vs the Simplified page's 人工智能
curl -G http://localhost:8080/api/pages --data-urlencode "keywords=人工智慧" \
  --data-urlencode "urls=$(paste -sd, - < eval/urls_zh.txt)"
```
Run a command twice: the app log shows `GET https://...` lines only the first time.
Tip: pipe the output through `python3 -m json.tool` (or open the URL in a browser) to read it.

**Expected output** (2026-10-01; live pages change)

`ai agent`:
| rank | score | ai (title/body) | agent (title/body) | page |
|---|---|---|---|---|
| 1 | 131 | 1/66 | 0/62 | aws.amazon.com/what-is/ai-agents/ (English version) |
| 2 | 42 | 0/12 | 1/27 | huggingface.co agents course |
| 3 | 0 | 0/0 | 0/0 | example.com |
| 4 | 0 | – | – | en.wikipedia.org → `error: HTTP 403` |
| 5 | 0 | – | – | no-such-host.beatgoogle.invalid → `error: ConnectException` |

`机器学习，代理` → keywords `機器學習`, `代理`:
| rank | score | 機器學習 | 代理 | page |
|---|---|---|---|---|
| 1 | 153 | 0/3 | 2/144 | aws.amazon.com/tw (Traditional) |
| 2 | 153 | 0/9 | 1/141 | cloud.google.com ?hl=zh-TW |
| 3 | 151 | 0/3 | 2/142 | aws.amazon.com/cn (**Simplified**, matched) |
| 4 | 9 | 0/0 | 0/9 | www.ithome.com.tw |
| 5 | 0 | 0/0 | 0/0 | www.nccu.edu.tw |

`人工智慧`: the Simplified AWS page ranks first (74; it says 人工智能, mapped to 人工智慧).

**Test results:** 153 passed, 0 failed (`./mvnw test`, offline; fetcher tests use a local
server on 127.0.0.1).

| Test class | Tests | Covers |
|---|---|---|
| BoyerMooreMatcherTest | 9 | textbook example, 3,000 random cases vs brute force (English and Chinese), non-overlap, edge cases |
| MergeSortTest | 8 | 500 random lists vs library sort, stability, edge cases, input unchanged |
| TextNormalizerTest | 9 | Simplified → Traditional, Taiwan terms, full-width, case, whitespace |
| QueryParserTest | 14 | full-width space/comma, `、`, quotes, weights, duplicates |
| UrlNormalizerTest | 15 | case, ports, fragments, Chinese paths/domains, invalid URLs |
| HtmlParserTest | 9 | fields, nav/footer/scripts removed, Big5 (meta and header), GBK, Chinese links |
| RobotsRulesTest | 7 | groups, prefixes, longest match, comments |
| JsoupPageFetcherTest | 17 | headers, 404, PDF, redirects, redirect loop, size cap, timeout, robots.txt (incl. retry after a network error), per-host delay, Big5, Chinese paths |
| CachedPageFetcherTest | 8 | zero network on rerun, refresh, per-language entries, which failures are cached |
| WordCounterTest | 18 | boundaries (`said`, `AI代理`, `ai_2`), phrases, Chinese, all fixtures by hand |
| PageScorerTest, PageRankerTest | 9 | hand-computed scores, ordering, ties, failures last, duplicates, Accept-Language |
| PageRankControllerTest | 7 | GET/POST, Chinese JSON, 400 errors |
| Phase 0 tests | 23 | models, settings, Chinese libraries |

**How to check counts by hand:** open a page, Ctrl+F the keyword, compare with `counts`.
Browser counts are often higher because navigation, footer and scripts are not counted.

**Known limitations**
- Wikipedia returns HTTP 403 to unregistered crawlers.
- Chinese substring matching (`大學` inside `大學生`); no plural handling (`agent` ≠ `agents`).
- Separate HTML blocks can join into a Chinese word (see design decisions).
- robots.txt wildcards (`*`, `$`) are not supported (rules with them never match).
- JavaScript-rendered pages show only their static HTML.

**Decision (user, after verification):** sites that block crawlers (Wikipedia's HTTP 403 and
others) stay as error rows with score 0; no special handling. Exceptions are acceptable for
this course project.

---

## Stage 2 verification report

**What was built**
- `model/WebTree`: `computeScores()` by **post-order** traversal (`nodeScore` = own + children,
  `bestScore` = max of own and children's best), `siteScore(mode, 0.1)`, `preOrder()`,
  `postOrder()`, `size()`, and `print()` (**pre-order**, indented by depth).
- `dsa/MinHeap`: array-based binary heap (up-heap / down-heap); a reversed comparator makes it
  a max-heap.
- `rank/LinkPriority`: guesses a link's value from its text and URL before fetching it.
- `rank/SiteCrawler`: **best-first search**: the frontier is a `MinHeap` (most promising link
  first, BFS order on ties); visited `HashSet`; same site only; skips non-HTML links;
  depth ≤ 2; ≤ 20 pages; a content `HashSet` skips duplicate pages.
- `rank/SiteRanker`: scores every node with the Stage 1 counter/scorer, combines with
  post-order (`best` or `sum`), sorts sites with merge sort (dead start pages last).
- `web/SiteRankController`: `GET /api/sites` (+ `siteScore=best|sum`), JSON tree + printed tree.
- `HtmlParser` keeps each link's text (`model/Link`); `UrlNormalizer` drops `utm_*`,
  `fbclid`, `gclid`; delay between requests to one site is now 0.5 s.

**Commands to run**
```bash
./mvnw test
./mvnw spring-boot:run          # restart it if it is already running, so the new code loads

URLS="https://aws.amazon.com/tw/what-is/ai-agents/,https://www.ithome.com.tw/,https://example.com/"
for mode in best sum; do
  curl -s -G http://localhost:8080/api/sites --data-urlencode "keywords=AI 代理" \
    --data-urlencode "urls=$URLS" --data-urlencode "siteScore=$mode" | python3 -c "
import json,sys; d=json.load(sys.stdin); print('siteScore =', d['siteScore'])
for r in d['results']: print(r['rank'], r['rootUrl'], 'score', r['score'], 'best page', r['bestPageScore'], 'all pages', r['totalScore'], 'pages', r['pages'])"
done

# the tree of one site
curl -s -G http://localhost:8080/api/sites --data-urlencode "keywords=AI 代理" \
  --data-urlencode "urls=https://www.ithome.com.tw/" | python3 -c "import json,sys; print(json.load(sys.stdin)['results'][0]['printedTree'])"
```
The first crawl takes about 10–30 s; repeats take under a second (cache).

**Expected output** (2026-10-01; live pages change)
| mode | rank 1 | rank 2 | rank 3 |
|---|---|---|---|
| `best` | AWS AI-agent page **345** (best page 251 + 0.1 × 940) | iThome **193.4** (102 + 0.1 × 914) | example.com 0 |
| `sum` | AWS **1191** (17 pages) | iThome **1016** (20 pages) | example.com 0 |

Start of the iThome tree (best-first went to the "AI代理" tag page and its articles):
```
https://www.ithome.com.tw/  ai:47 代理:11  (own 58.0, total 1016.0)
  /tags/ai%E4%BB%A3%E7%90%86  ai:40 代理:40  (own 84.0, total 419.0)
    /tags/ai%E7%A8%8B%E5%BC%8F%E9%96%8B%E7%99%BC%E4%BB%A3%E7%90%86  ai:31 代理:21  (own 56.0, total 56.0)
    /news/179260  ai:16 代理:27  (own 49.0, total 49.0)
    ...
```

**Checked by hand**
- `best` scores: 251 + 0.1 × (1191 − 251) = 345; 102 + 0.1 × (1016 − 102) = 193.4.
- Post-order totals: each node's total = own + children's totals (e.g. the tag page:
  84 + 56 + 49 + 32 + 28 + 19 + 23 + 35 + 40 + 24 + 29 = 419).
- Same counts both ways: `/api/pages` for `https://www.ithome.com.tw/ai` gives the same
  counts and score (81) as its tree node.
- The plain-BFS crawl of the same sites (before best-first) totalled 497 and 500; best-first
  found more relevant pages with the same 20-page budget (1191 and 1016).

**Test results:** 199 passed, 0 failed (`./mvnw test`, offline).

| Test class | Tests | Covers |
|---|---|---|
| MinHeapTest | 5 | order, max-heap via reversed comparator, peek, empty heap, 500 random add/poll runs vs sorting |
| LinkPriorityTest | 5 | link text ×2 + URL, host ignored, Chinese text and encoded Chinese paths, weights, bad escapes |
| WebTreeTest | 8 | pre-/post-order visit order, post-order sum and best on a hand-made tree, `best`/`sum` site score, size, printed tree |
| SiteCrawlerTest | 14 | best-first picks the best links (also deeper ones), BFS order on ties, cycle, duplicate/relative/off-site/PDF links, depth and page limits, `www.`, broken links, dead/invalid start page, Chinese paths + Big5, same page under two URLs |
| SiteRankerTest | 7 | one excellent page vs many so-so pages in `best` and `sum` mode (hand-computed), default mode, ties, dead sites last, Simplified/Traditional, duplicates |
| SiteRankControllerTest | 3 | JSON tree with Chinese paths, `bestPageScore`/`totalScore`, `siteScore=sum`, invalid `siteScore`, 400 errors |
| HtmlParserTest, WordCounterTest, WebPageTest, UrlNormalizerTest | +5 | link text, `occurrences`, tracking parameters |
| Stage 0 + 1 tests | 152 | unchanged, all passing |

**Known limitations**
- Link priority is a guess: links that say only "read more" or an image get priority 0.
- `best` mode with weight 0.1 is a design choice; `sum` is still available for comparison.
- Pages that differ only slightly (e.g. a changing timestamp) are not detected as duplicates.
- Twice today all requests briefly failed with connection timeouts (network trouble, not
  reproducible). Timeouts are not cached, so the next request recovered by itself.
