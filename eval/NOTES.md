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

