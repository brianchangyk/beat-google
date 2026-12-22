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
- **Evaluation queries frozen before tuning** (Stage 3, 2026-10-01): 20 queries in
  `eval/queries.json` (8 Traditional Chinese, 8 English, 3 mixed, 1 Simplified); Google's
  results saved in `eval/search_results/serpapi/` (committed) so Stage 6 can replay them.
- **Google gets the query exactly as typed; results show the keywords as typed** (Stage 3,
  user decision after the `郁方 政大` check). Before, the normalized keywords were sent, and
  the converter turned the surname 郁 into 鬱 (郁 is also the Simplified form of 鬱; the
  Simplified → Traditional direction has to guess), so Google got `鬱方 政大` and results
  showed `鬱方`. Other surnames have the same problem (余→餘, 范→範, 叶→葉, 杰→傑).
  `Keyword` now has `display` (as typed, model change approved); counts are keyed by it.
  Internal matching is unchanged (user decision): pages and keywords still go through the
  same conversion, so 郁方 on a page matches the keyword 郁方. Equivalent queries still
  share one cached search (the first wording is the one sent). Evaluation queries zh04
  (台北) and mx04 (Simplified) were re-collected as typed; the other 18 had only been
  lowercased, which Google ignores.
- **Search locale from the keywords** (Stage 3): any Chinese keyword → google.com.tw
  (`gl=tw`, `hl=zh-tw`); all-English → google.com (`gl=us`, `hl=en`).
- **Small tree per Google result: result page + 5 best same-site links, depth 1** (Stage 3):
  enough context to judge the result's site, while a new search stays around 10–30 s.
- **Blocked or empty result pages are scored from Google's title + snippet** (Stage 3): many
  top results block crawlers (LinkedIn via robots.txt; Reddit, Dribbble, TechOrange,
  Microsoft Learn with HTTP 403) or are JavaScript-only (creatio.com answered 200 with no
  text). Scoring them 0 would push Google's #1 to the bottom only because we could not read
  it. Snippet scores are small, though (see limitations).
- **One flat list of pages instead of one score per Google result** (Stage 3, user decision
  after the `郁方 政大` check). With a combined score per result (`best` mode), the four
  mis2.nccu.edu.tw results were all lifted by the same department homepage (13 points) and
  tied, and the best page found, 郁方's faculty profile (49), was hidden inside Google's #3,
  whose own page scored 3. Now every page we fetched is ranked on its own, each page once
  (shared homepage listed once, with all the results it was found through). The profile
  page ranks #1; Google's #1 (a syllabus) #2. Stage 2's `/api/sites` keeps `best`/`sum`.
- **Page score × keyword coverage** (Stage 3): coverage = share of the keywords (by weight)
  on the page. Without it the department homepage (政大 ×13, 郁方 ×0) ranked 2nd for
  `郁方 政大`; now it scores 13 × ½ = 6.5. Applies only to the Stage 3 list.
- **Google's results are always listed; found pages only if they score above 0** (Stage 3):
  every Google result stays visible for the comparison with Google; broken, empty or
  off-topic sub-pages are not shown as results.
- **Ties: Google's results first, in Google's order** (Stage 3).
- **At most 2 pages per site before other sites' pages** (Stage 3, user decision). For
  `ai agent`, 6 of the top 10 pages were from solulab.com (a company selling AI-agent
  development, whose every page repeats the keywords; Google listed only one of them). Now a
  site's 3rd and later pages move below all other sites' pages (not removed): the top 10
  shows 6 different sites instead of 3, including Google's #1, #2 and #4. Trade-off: the list
  is no longer purely by score (a 3rd page of a busy site can sit below a lower-scoring page
  of another site). Setting `beatgoogle.search.max-per-site` (0 = off).
- **Budget counts a search before sending it** (Stage 3): a SerpApi timeout still counts,
  because SerpApi may have billed it. Real check: our counter 26, SerpApi's 23 (we also count
  searches SerpApi served free from its 1-hour cache). Over-counting is the safe direction.
- **Eval collector skips failed queries and retries them next run** (Stage 3 real check): one
  SerpApi timeout had stopped the whole run; a missing key or empty budget still stops it.
- **Replay mode** (`beatgoogle.search.provider=file`, Stage 3): runs searches from the saved
  files, without a key or quota (useful for the report and if the quota runs out).
- **No word-splitting library for related terms** (Stage 4, user decision). `jieba-analysis`
  1.0.2 was tried on real sentences: 台積電法說會 → 台積 / 電法 / 說 / 會, 政大資管系 → 政大資 /
  管系, 機器學習 → 機器 / 學習 (its 2015 mainland dictionary does not know Taiwan terms; a
  Simplified copy did not help). Instead the top pages define the words: every 2–6-character
  Chinese string and English word is counted (`HashMap`); strings in ≥ 2 of the 5 top pages
  are kept; a fragment is dropped when a longer string containing it is almost as frequent
  (台積 inside 台積電). A prototype on cached pages gave 毛利, 製程, 資本支出, 股價 for
  `台積電 法說會` and leetcode, tree, queue, graph, 排序 for `資料結構 演算法`.
- **Background corpus for TF-IDF, stored as a file** (Stage 4): without it, generic words won
  (使用, 工具, 我們, these, https). Counting the background on every search would be slow, so
  `--build-background` builds a table of terms found in ≥ 2 of the cached pages
  (`background-terms.json`, ~2 MB for ~300 pages); unknown terms count as rare.
- **A site's Google result always keeps one of its 2 places** (Stage 4 test with `jev`, user
  decision). Two pages found *through* Vercel's Google result (73 and 39 points) took Vercel's
  2 places, so the Google result itself (35) dropped to 12th, below pages scoring 3. Removing
  the per-site rule was compared: fine for `jev` (5 sites in the top 10), but for `ai agent` the
  top 10 became 6 × solulab.com and only 3 sites. Kept the rule and changed which pages keep
  a site's places: its best search result first, then its best other page. Result: `jev`
  Vercel's Google result 5th (7 sites, 7 Google results in the top 10); `ai agent` solulab's
  Google result 2nd (6 sites).
- **Stage 5 decisions (user):** English page; the site is for the team's demo, so protection
  is one simple daily limit for the whole site (20 new searches/day, no per-person tracking)
  plus the existing monthly limit and demo reserve (unlocked on demo day by setting
  `BEATGOOGLE_SEARCH_DEMO_RESERVE=0`); Swagger API docs (springdoc-openapi 3.1.1, the line for
  Spring Boot 4); `/api/pages` and `/api/sites` on locally, off online (they would let anyone
  make our server download any address); Render free plan from a private GitHub repository
  (GitHub Pages cannot run a Java server).
- **Time limit per search, 40 s** (Stage 5): a few slow sites made first searches take up to
  60 s; pages not loaded in time are scored from Google's snippet.
- **Saved evaluation searches are free** (Stage 5): checked before paying, so they also survive
  Render's disk being wiped on restart.
- **Input limits:** at most 5 keywords and 100 characters per query (Stage 5).
- **Container check** (Stage 5): `docker build` → 351 MB image; run with a 512 MB limit (as on
  Render's free plan): started in 2 s, page and Swagger 200, `/api/pages` and `/api/sites` 404
  and not in the API docs, `ai agent` answered from the saved evaluation search (free, empty
  cache), 362 MB memory used after a search.
- **Stage 4 parameters** (Stage 4): top 5 pages (one per site), terms on ≥ 2 of them and
  3+ times, fragment ratio 0.8, k = 5 related terms, related weight 0.5 (typed keywords 1.0),
  coverage on typed keywords only, extra search uses the top 2 terms. Chosen to keep the
  method simple and safe: related terms can re-order on-topic pages but never bring in pages
  without the user's words.
- **Keywords cut out of the page text before counting** (Stage 4 real check): 積電法說
  (臺積電 + 法說會) and 會毛利率 came out as "related terms"; patching each straddle case was
  not enough, cutting the keywords out removes all of them.
- **English plurals of keywords dropped, singular/plural pairs counted once** (Stage 4 real
  check): `agents` was the top term for `ai agent` and pushed agent-heavy pages up; `task`
  and `tasks` took two slots.
- **One page per site for learning** (Stage 4 real check): for `binary search tree`, menus
  repeated on several pages of one site gave "drag", "brian", "holt".
- **Google's "related searches" stored for comparison** (Stage 4): SerpApi returns them in the
  same response at no extra cost; they are Google's analysis, not ours, so they are only
  used to compare against our terms in the report.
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

---

## Stage 3 verification report

**What was built** (`src/main/java/tw/edu/nccu/beatgoogle/search/` unless noted)
- `SearchProvider` with `SerpApiProvider` (real Google via SerpApi; Taiwan or English
  locale; clear errors; the query is sent exactly as typed) and `FileSearchProvider` (saved
  results; replay mode).
- `SearchService`: cache in `cache/search/` keyed by the sorted, normalized keywords;
  `QueryBudget`: monthly counter in `cache/budget.json` (240; development stops at 180, the
  last 60 are for the Stage 5 demo page).
- `GoogleReranker`: Google's results → small tree per result (result page + 5 best same-site
  links, best-first with the heap) → **one flat list** of all pages (each once, hash map by
  URL) → score = own score × keyword coverage (`PageScorer.coverage`) → merge sort. Blocked or
  empty Google results are scored from Google's title + snippet.
- `web/SearchController`: `GET /api/search`; search errors → 503 / 429 / 502 with a message.
- `EvalCollector` (+ `--collect-eval`): Google's results for the 20 frozen evaluation queries,
  saved in `eval/search_results/serpapi/`.
- `Keyword.display`: keywords and counts are shown as typed (郁方 stays 郁方).

**Commands to run** (restart the app first so the new code loads)
```bash
./mvnw test
./mvnw spring-boot:run

for q in "郁方 政大" "ai agent"; do
curl -s -G http://localhost:8080/api/search --data-urlencode "q=$q" | python3 -c "
import json,sys; d=json.load(sys.stdin); print(d['query'], d['locale'], '| from cache:', d['fromCache'], '| searches left:', d['searchesLeft'])
for r in d['results'][:10]: print(r['rank'], round(r['score'],1), '=', r['ownScore'], 'x', r['coverage'], ('Google #%d (%+d)' % (r['googleRank'], r['rankChange'])) if r['googleRank'] else 'found via #' + str(r['foundVia']), r['title'][:36], '(snippet)' if r['usedSnippet'] else '')"
done

# same keywords, other order, full-width comma -> fromCache: True
curl -s -G http://localhost:8080/api/search --data-urlencode "q=政大，郁方" | python3 -c "import json,sys; print(json.load(sys.stdin)['fromCache'])"

# offline replay of a saved evaluation query (no key, no quota)
./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --beatgoogle.search.provider=file"
curl -s -G http://localhost:8081/api/search --data-urlencode "q=jaguar"
```
Both queries are already cached on this machine (no quota). A new query costs 1 search and
takes about 10–30 s; a cached one about a second.

**Expected output** (2026-10-01; Google's results and the pages change over time)

`郁方 政大` (ZH_TW; 8 Google results, 15 pages listed):
| rank | score | = own × coverage | source | page |
|---|---|---|---|---|
| 1 | 49.0 | 49 × 1 | found via Google #3 | 郁方 \| 資管系 (faculty profile; Google did not list it) |
| 2 | 10.0 | 10 × 1 | Google #1 (−1) | 政大教學大綱 (郁方 ×7) |
| 3 | 8.0 | 8 × 1 | Google #7 (+4) | 政大資管科技組面試分享 |
| 4 | 7.0 | 7 × 1 | found via Google #8 | 郁方 2020 paper page |
| 5 | 6.5 | 13 × ½ | found via Google #3, #8 | 資管系首頁 (政大 only) |
| 6 | 5.0 | 5 × 1 | Google #4 (−2) | 政大機構典藏 (snippet) |

(with the per-site rule, mis2.nccu.edu.tw's 3rd page, the homepage at 6.5, moves to 8th,
below other sites' pages)

`ai agent` (EN; 8 Google results, 28 pages listed; at most 2 pages per site first):
| rank | score | site | source |
|---|---|---|---|
| 1 | 318.0 | solulab.com | found via Google #8 |
| 2 | 183.0 | solulab.com | found via Google #8 |
| 3 | 102.0 | impactive-ai.com | found via Google #7 |
| 4 | 97.0 | impactive-ai.com | Google #7 (+3) |
| 5 | 78.0 | artificialintelligence-news.com | Google #5 (0) |
| 6 | 58.0 | artificialintelligence-news.com | found via Google #5 |
| 7 | 45.0 | airia.com | Google #4 (−3) |
| 8 | 32.0 | airia.com | found via Google #4 |
| 9 | 9.0 | linkedin.com | Google #1 (−8, snippet: robots.txt) |
| 10 | 7.0 | reddit.com | Google #2 (−8, snippet: HTTP 403) |
Without the rule, 6 of these 10 were solulab.com pages.

**Checked by hand / against SerpApi**
- Scores in the `郁方 政大` table: e.g. the homepage 政大 ×13 (title 0, body 13) → own 13,
  1 of 2 keywords → 6.5; the profile title 郁方 ×1 (3) + body 郁方 ×43, 政大 ×3 → 49.
- Re-runs and `政大，郁方` came from the cache (`fromCache: true`), budget unchanged.
- SerpApi's account page: 23 searches used when our counter said 26 (we count on the safe side).
- `Boyer-Moore 演算法`: Google (google.com.tw) returned dictionary and law pages about 法;
  SerpApi confirms it received the query unchanged. Our scores gave every result 0, which
  correctly shows Google's results were off-topic (a good example for the Stage 6 report).
- Replay mode answered `jaguar` from `eval/search_results/serpapi/en08.json`; an unsaved
  query gives `no saved results for ...`.

**Test results:** 248 passed, 0 failed (`./mvnw test`, offline; SerpApi tests use saved JSON
responses on a local test server).

| Test class | Tests | Covers |
|---|---|---|
| SerpApiProviderTest | 9 | parsing, English and Taiwan parameters, no results, missing key (no request sent), invalid key, out of searches, server error, unreachable |
| QueryBudgetTest | 5 | development stops at the demo reserve, demo uses all, kept across restarts, new month, damaged file |
| SearchServiceTest | 7 | cache hit is free, equivalent queries share one entry, survives restart, locale, query sent exactly as typed (incl. 郁方), budget exhausted → no call, saved file replayable |
| FileSearchProviderTest | 3 | equivalent query matches, unknown query error |
| GoogleRerankerTest | 14 | at most 2 pages per site (incl. `www.`, 0 = off); one flat list (hand-computed scores; a found page beats Google's results), Google rank and change, score × coverage, ≤ 5 sub-pages, duplicates listed once, shared page with both sources, Google result that is also a sub-page, blocked and empty pages → snippet, broken/zero sub-pages left out, cache, no hits |
| PageScorerTest | +2 | coverage (all / half / none, weighted keywords) |
| EvalCollectorTest | 3 | one file per query, skip existing, failed query retried next run, missing key stops |
| SearchControllerTest | 2 | Chinese query JSON (scores, coverage, Google ranks, found via, cache), missing key → 503, bad input → 400 |
| Earlier stages | 203 | SiteRanker uses the shared TreeScorer; keywords shown as typed (郁方) |

**Search quota used while building Stage 3:** 30 by our count: 20 evaluation queries,
2 re-collected as typed, 1 timed-out attempt, 7 test queries (SerpApi counted 23 of the
first 26).

**`郁方 政大` after the fix** (sent to Google as typed, shown as typed):
| rank | Google | change | score | result |
|---|---|---|---|---|
| 1 | #3 | +2 | 51.2 | 學術成果 – 政大資管系 (own 3; a sub-page scores higher, see open decision) |
| 2 | #8 | +6 | 14.7 | 研討會論文 – 政大 |
| 3 | #1 | −2 | 10.0 | 政大教學大綱 (郁方 ×7) |
| 4 | #7 | +3 | 8.0 | 政大資管面試分享 |
| 5 | #4 | −1 | 5.0 | 政大機構典藏 (snippet: TLS error on an IP-address URL) |
| … | | | | |

**Known limitations**
- Snippet-scored results get small scores (title + one or two lines), so pages that block us
  usually end up below pages we could read, even when they are relevant (LinkedIn, Google's
  #1 for `ai agent`, ends low). Open decision below.
- Language versions of one page (`/zh_tw/`, `/zh_cn/`, `/en/`) are different URLs and can
  each be listed.
- Our score rewards pages that repeat the keywords; long listing pages (tag pages, news
  indexes) can beat a focused article.
- A new search takes 10–30 s (slow or timing-out sites); cached searches are instant.
- Google returns 6–9 regular results per search on the first page (not always 10).
- The budget counts by calendar month; SerpApi's free plan renews per account month.

**Open decisions for you**
- Snippet-scored results (pages that block crawlers) get small scores, so they end up low
  even when relevant. I'd keep it and measure in Stage 6.

---

## Stage 4 verification report

**What was built**
- `dsa/TopK`: top-k with the min-heap (O(n log k)).
- `expand/TermCounter`: 2–6-character Chinese strings and English words of 3+ letters.
- `expand/BackgroundCorpus`: how many of N ordinary pages contain each term; built from the
  page cache with `--build-background` into `src/main/resources/background-terms.json`
  (433 pages, 240,519 terms, 3.9 MB).
- `expand/KeywordExpander`: keywords cut out, filters (≥ 2 pages, 3+ times, stopwords,
  plurals, grammar-character edges, fragments), TF-IDF score, top 5 by heap, overlaps merged.
- `search/GoogleReranker`: `expand` (learn from the top 5 pages, one per site; re-score with
  related terms at 0.5, coverage on typed keywords; `rankBefore`) and `extraSearch` (typed
  query + top 2 terms; new pages with `extraRank`).
- Providers return Google's related searches too (`ProviderResult`), stored with each search.
- `GET /api/search?expand=true&extraSearch=true`; README explains the new fields.
- Stopword lists `stopwords_zh.txt`, `stopwords_en.txt` (incl. web boilerplate).

**Commands to run** (restart the app first)
```bash
./mvnw test
./mvnw spring-boot:run

for q in "台積電 法說會" "機器學習 入門" "ai agent" "郁方 政大"; do
curl -s -G http://localhost:8080/api/search --data-urlencode "q=$q" --data-urlencode "expand=true" | python3 -c "
import json,sys; d=json.load(sys.stdin); print(d['query'], '| related:', ', '.join(t['term'] for t in d['relatedTerms']))
for r in d['results'][:5]: print('  ', r['rank'], '(was %s)' % r['rankBefore'], round(r['score'],1), r['title'][:40])"
done

# extra search (1 search the first time; already done on this machine, so free here)
curl -s -G http://localhost:8080/api/search --data-urlencode "q=資料結構 演算法" --data-urlencode "extraSearch=true" \
  | python3 -c "import json,sys; d=json.load(sys.stdin); print(d['extraQuery']); [print(r['rank'], r['extraRank'], r['title'][:40]) for r in d['results'][:10]]"

# rebuild the background after caching more pages
./mvnw spring-boot:run -Dspring-boot.run.arguments="--build-background --spring.main.web-application-type=none"
```

**Expected output** (2026-10-01; from cached searches and pages)
| query | related terms |
|---|---|
| 台積電 法說會 | 製程, 毛利率, 產能, 先進, 展望 |
| 資料結構 演算法 | leetcode, tree, queue, binary, graph |
| 機器學習 入門 | tensorflow, 深度學習, 實作, python, numpy |
| ai agent | execution, actions, logic, autonomous, enterprise |
| 郁方 政大 | 課程, 教授, acm, 通訊作者, 老師 |
| binary search tree | course, complete, avl, computer, science |

Effect on the ranking is moderate (by design: related terms count half): e.g. for `郁方 政大`
the 研討會論文 page moves from 11th to 4th; for `資料結構 演算法` an alrightchiu archive page from
11th to 5th. With `extraSearch=true`, `資料結構 演算法` sent `資料結構 演算法 leetcode tree` and
4 new pages entered the top 10 (iThome "[Day 15] 從LeetCode學演算法" 3rd, a HackMD LeetCode
note 6th, two DSA courses).

**Checked by hand**
- Every expanded score: e.g. in the test fixture, t1 = 2 (keywords) + 0.5 × (毛利率 1 + 資本支出 1)
  = 3, moving from 3rd to 2nd; a page with only related terms scores 0.
- The extra search costs 1 search (budget 30 → 31); repeating it costs 0.

**Test results:** 286 passed, 0 failed (`./mvnw test`, offline).

| Test class | Tests | Covers |
|---|---|---|
| TopKTest | 5 | largest first, k > n, k = 0, ties, 300 random runs vs sorting |
| TermCounterTest | 6 | 2–6-character Chinese strings, repeats, punctuation splits runs, English words, mixed text |
| BackgroundCorpusTest | 5 | document frequency (≥ 2 pages), rarity weight, save/load, build from the page cache (Simplified + Traditional together), bundled file |
| KeywordExpanderTest | 11 | topic words beat generic words, no fragments / keywords / single characters / grammar edges, ≥ 2 pages and 3+ times, scores, English, k, too few pages, half-weight keywords, straddling pieces (積電法說), 深度學習 kept, English plurals and singular/plural pairs |
| GoogleRerankerTest | +8 (22) | a site's Google result keeps one of its 2 places;  related terms learned, rank before and after (hand-computed), related terms alone score 0, no change without expansion, extra search (query, extra ranks, 1 more search), repeated extra search free, one page per site for learning |
| SerpApiProviderTest, SearchServiceTest, SearchControllerTest | +3 | Google's related searches parsed and cached; `expand=true` JSON |
| Earlier stages | 248 | unchanged, all passing |

**Test with `jev` after restarting the app** (9 requests, 2 searches):
| request | result |
|---|---|
| `q=jev` | 7 Google results + sub-pages → 21 pages; 31 s first time, 0.1 s cached |
| `expand=true` | related: typesafe, confidence, threshold, fallback, probability; free |
| `extraSearch=true` | sent `jev typesafe confidence`; 9 new pages, two "What is Jev?" explainers at #2 and #3 |
| `refresh=true` | pages downloaded again, no search used |
| `q=JEV` | same cached search, keyword shown as `JEV` |
| `expand=maybe`, `q= ，` | HTTP 400 with a clear message |

**Search quota:** 3 searches used in Stage 4 (2 extra searches + 1 new query); 33 used this
month by our count.
Filling the page cache with the pages of the 20 evaluation searches used no quota.

**Known limitations**
- Related terms are only as good as the top pages: off-topic or one-sided top pages teach
  off-topic or one-sided terms (topic drift; e.g. the law pages Google returned for
  `Boyer-Moore 演算法`). Stage 6 measures whether expansion helps on average.
- Short generic words still slip through sometimes (course, computer, science for
  `binary search tree`); a bigger background table helps (rebuild after caching more pages).
- The background table is built from our own searches, so it leans toward their topics
  (e.g. 臺積電 is on 59 of 433 pages).
- Chinese candidates are character strings, not dictionary words, so a term can be a
  common phrase rather than a word (先進 instead of 先進製程 when both are frequent).
- Searches cached before Stage 4 have no Google related searches stored.
- The first run of a new search can take up to ~60 s when result sites are slow.


---

## Change request: site topic 職涯 (2026-10-27)

**Decisions**
- The professor asked for a site about one specific topic; the topic is **職涯** (user). One topic keyword is added to every search instead of a separate topic filter: it reuses the scoring, coverage, cache key and crawl priority unchanged.
- English-only queries get `career` instead of 職涯, so they still go to google.com and stay English (user).
- The topic is sent to Google, not only used in our scoring: otherwise Google returns off-topic pages that we can only rank low.
- The topic counts for coverage (weight 1.0, `beatgoogle.topic.weight`): a page without it gets at most half its score on a one-word query.
- Not added when already typed (Chinese: contained in a keyword, so 職涯規劃 counts; English: whole word only); not counted toward the 5-keyword limit.
- The 20 saved evaluation searches were made without the topic, so they are no longer used as free answers (`seed-dir` empty, not copied into Docker); not collected again (user). The files stay in git.
- Chinese in `application.properties` is written as `職涯`: Spring reads `.properties` files as ISO-8859-1 (found by a failing test that read 職涯 as mojibake).

**Verification**
- Commands: `./mvnw test`; `./mvnw spring-boot:run`, then
  `curl -G http://localhost:8080/api/search --data-urlencode "q=軟體工程師"` (Chinese) and
  `curl -G http://localhost:8080/api/search --data-urlencode "q=software engineer"` (English).
- Expected: `"query": "軟體工程師 職涯"`, `"topic": "職涯"`; English: `"query": "software engineer career"`, `"topic": "career"`, `"locale": "EN"`. The page shows "Topic 職涯 is added to every search: Google was asked …".
- Tests: 314 run, 0 failures (new: `TopicTest` 7, `SearchTopicTest` 5; existing controller tests run with the topic off).
- Real check (1 search): `軟體工程師` → 9 Google results; the top 8 pages are all career pages (104職場力, 104職涯診所, ExplainThis, 動區); a page without 職涯 had coverage 0.5.

**Known limitations**
- One topic word: pages about careers that never write 職涯 (e.g. only 求職, 轉職) get half their score.
- A topic word in a page title gets the ×3 title bonus like any keyword, so site names such as 「104職涯診所」 are lifted; lower `beatgoogle.topic.weight` if that is too strong.
- Stage 6 evaluation queries and saved Google results were made before the topic; open for the team.

## Change request: faster search, 3 pages per site (2026-12-03)

**Decisions (user)**
- **3 pages per site first** (`max-per-site` 2 → 3): for `Nvidia` (+ topic career), nvidia.com had 13 pages; with 2 places, its 75.5-point homepage sat at rank 7 below three 2.0-point unreadable pages, which looked like a bug.
- **3 sub-pages per Google result** (`sub-pages` 5 → 3): the `Nvidia` search took ~14 s, mostly 12 pages of one host fetched one after another; most extra pages (app, privacy policy) were off-topic.
- **Politeness delay 0.25 s** (0.5 s → 0.25 s; CLAUDE.md rule 6 updated): still one request at a time per host; saves ~3 s on a search with 12 pages of one site. Faster still risks HTTP 429 or blocks.
- Every setting in `application.properties` has a comment line above it (a comment after a value on the same line would become part of the value).

**Known limitations**
- Fewer sub-pages: less chance to find a good page Google did not list.
- `Nvidia`: related terms were `entity, active, value, pcs, description` (script/data words from the jobs site), so "Search again with them" would waste a search there.

## Change request: Traditional Chinese page, tech dashboard style (2026-12-09)

**Decisions (user)**
- The search page is in **Traditional Chinese** (it was English since Stage 5); technical labels such as `Google #3` and `↑2` stay as they are.
- **Dark "tech dashboard" style**: dark navy background with a grid, neon cyan/violet accents, monospace numbers, results as glowing cards with a score bar (score relative to the best result). No new files or libraries: all CSS is in `index.html`.
- Empty fields (no note, no rank before) are left out of the page; before, empty tags were written, which the new note icon (⚠) would have shown on every result.
- **No display conversion of Simplified Chinese** (user decision, 2026-12-09). A first version (commit `5d4610a`) showed Simplified titles, snippets, keyword counts and Google suggestions in Traditional characters; it was removed in the next commit. Page text is shown as written, and keywords as typed (Stage 3 decision). Matching is unaffected either way: `TextNormalizer.normalize` still converts pages and keywords to Traditional with Taiwan terms before counting.

**Verification**
- `./mvnw test`: all tests pass (new page test: empty fields left out).
- Offline preview without quota: `./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --beatgoogle.search.provider=file --beatgoogle.topic.zh= --beatgoogle.topic.en="`, then `http://localhost:8081/?q=ai agent`.

**Known limitations**
- Results from Simplified Chinese pages are shown in Simplified characters.
- `docs/HOW_IT_WORKS.md` still shows the English page labels.

## Decision: site score stays `best` (2026-12-10)
- **A "branch" site score was tried and dropped** (user decision). Formula: each page = own + 0.1 × its child branches, site = the home page's value. On the real `AI 代理` check it made the home page dominate (AWS: 220 of 289.6 points from the start page) and pages two levels down almost worthless (iThome: 10 pages, own scores 335 in total, added 3.4). A site whose best page sits deeper loses to a site with a better home page (home 5 → 10 → 100 scored 7.5, against 34 for a flat site with a 30-point home page; `best` gives 102 vs 34). `/api/sites` keeps `best` (default) and `sum`; search (`/api/search`) ranks single pages and never used a site score.

## Bug fix: 面 became 麵 (2026-12-10)
- **Cause**: `ZhTwConverterUtil.toTraditional` reads 面 as Simplified for 麵 (noodle) unless it is part of a Simplified phrase it knows (面试 → 面試 works), so Traditional text changed: 面試 → 麵試, 面議 → 麵議, 畫面 → 畫麵, 見面 → 見麵. Matching still worked (pages and keywords went through the same change), but related terms were shown as 麵議 / 麵試 on the page.
- **Fix**: `TextNormalizer` hides 面 behind a private-use character during the conversion and puts it back. Regression tests in `TextNormalizerTest` (軟體工程師面試, 待遇面議, 畫面, 見面; Simplified 面试 still → 面試; 牛肉麵 stays). 321 tests pass.
- **Background table**: `background-terms.json` was built with the old conversion, so its 868 terms with 麵/麪 were merged into 面 (counts added, capped at the 433 pages). It was not rebuilt from the page cache: the cache now holds today's career searches (604 pages), which would make career words look common (數據分析師 0 → 14 pages) and weaken related terms. Limitation: a real noodle word (牛肉麵) is now stored as 牛肉面, so its background count reads 0.
- **Check**: `資料分析師` (cached search, no quota) gives the same ranking and related-term scores as before; the term now reads 面議 (62.5).

## Merged teammate commits: job pages first, topic alone scores 0 (2026-12-21)
Two commits pushed to `origin/main` by a teammate and merged locally in `d323ec0` (no conflicts; 335 tests pass).
- **`61e80a3` Company job pages first.** New `search/JobPageDetector` (Boyer-Moore through `WordCounter`). A search counts as a company search when it has one typed keyword, one name plus a company suffix (`永豐 金控`), or a job word (`永豐金控 職缺`). A page is a job match when it names the company or its group root (永豐金控 → 永豐) and has a job word in its title or URL (or ≥ 3 different job words in its body, 1 in a snippet). `GoogleReranker.ORDER` sorts job matches before all other pages, then by score; the 3-pages-per-site rule runs inside each group. `RerankedResult` gained `jobMatch`; the page shows a green 職缺優先 tag.
- **`a944e1f` The topic alone scores 0.** A page with none of the typed keywords scores 0 even if it has the topic 職涯 / career (before: half its score through coverage). Link priority in the crawl also uses only the typed keywords.
- **Check** (`資料分析師`, cached search, no quota): the three 職涯博覽會 / 職涯探索 sub-pages of Google #1 are gone; its sub-pages are now the 面試作品集 article (priority 2) and, with priority 0, the home page and `/jobs`. Ranking with related terms: Yourator article (Google #1) 72.5, 面試作品集 61.5, 104職場力 (Google #7) 59. 11 of 12 results are job matches, so the order is the same as by score. Docs updated: `docs/HOW_IT_WORKS.md`, `docs/DECK_OUTLINE.md`, `docs/ALGORITHMS_IN_CODE.md`.
- **Open questions found**: any one-word search turned on job priority, so a job title such as `資料分析師` was treated as a company name and almost every career page got the tag (resolved in the next section); a job match outranks any score; when no link has a typed word, the crawler spends sub-pages on the first links (home page, menu).

## Decision: company search needs a suffix or a job word; Google's order inside the job group (2026-12-21)
**Problem (demo)**: `永豐金控` showed 104 and career pages first (職涯 counted in score and crawl), with no official recruiting page near the top. The merged teammate fix (version B) still ranked 104 first: it contains 永豐金控, and 17 of its 22 points come from 職涯.

**Decisions (user, after the benchmark)**
- A search is a company search only with one name plus a company suffix (`永豐金控`, `國泰金控`, `永豐 金控`, `SinoPac Holdings`) or with a job word (`台積電 職缺`). One word without a suffix (`資料分析師`, `台積電`) no longer counts.
- Inside the job group, Google's own results keep Google's order; job pages we found (sub-pages) follow by score. Reason: the official recruiting sites are JavaScript pages we read as empty (`bankrecruit.sinopac.com`, `recruit.cathayholdings.com/iMatch`), so they score 0, while job boards repeat the name (104's 永豐 page: 永豐 ×21).
- Rejected: "pin job pages only when they are under half of the results": job matches were 78 % (永豐) and 85 % (國泰) of the results, so the rule would have turned the pin off for the demo searches.

**Benchmark** (2 SerpApi searches; then the same cached search results and pages for every version; A = `ff7483a` before the merge, B = `d323ec0` teammate version, C = this change). Labels fixed before scoring: *official* = the company's or its group's own recruiting pages (careers.sinopac.com, bankrecruit.sinopac.com, 永豐 MA pages, recruit.cathayholdings.com, cathayholdings.com/holdings/career, toucherfb 國泰 recruit pages, 國泰人才樹 FB); *job board* = 104 / Yourator / 政大職涯平台 company or job pages; *other* = news, home pages, articles, career fairs.

| query | version | 1st official rank | official in top 3 | official + job board in top 5 | other in top 5 |
|---|---|---|---|---|---|
| 永豐金控 | Google | 1 | 2 | 4 | 1 |
| 永豐金控 | A | 15 | 0 | 1 | 4 |
| 永豐金控 | B | 7 | 0 | 3 | 2 |
| 永豐金控 | C | 1 | 2 | 4 | 1 |
| 國泰金控 | Google | 1 | 3 | 5 | 0 |
| 國泰金控 | A | 8 | 0 | 3 | 2 |
| 國泰金控 | B | 6 | 0 | 3 | 2 |
| 國泰金控 | C | 1 | 3 | 5 | 0 |

- `資料分析師` (regression check): B and C give the same order with and without related terms; job tags 11 of 12 (B) → 0 (C).
- 337 tests pass (new: job-title search not pinned; suffix rule; Google's order inside the job group; per-site limit inside the job group).

**Known limitations**
- For company searches C's top 5 equals Google's top 5: we match Google there, we do not beat it. Our gain is only the extra sub-pages below (e.g. 永豐 recruiting FAQ, SinoPac LIFE).
- `台積電` or `Google` alone no longer turn on job priority; type `台積電 職缺`.
- A page with ≥ 3 different job words in its body is a job match even if it is news (永豐's 2022 news page, Google #4, stays 4th).
