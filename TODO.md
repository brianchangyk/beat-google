# TODO.md

**Workflow:** one stage at a time, tests first. At each **🛑 gate**, Claude Code writes the
"Stage N verification report" in `eval/NOTES.md` and stops. The user runs `./mvnw test`
and the manual checks, then commits, tags `stage-N` and says "continue". Fixes found
during verification are made inside the stage with a regression test.

Legend: **[T]** test first, **[M]** manual check, **[D]** decision to record in `eval/NOTES.md`

---

## Phase 0 — Setup
- [x] Spring Boot project (Maven wrapper, Java 17, Spring Web, Thymeleaf, test starter), package `tw.edu.nccu.beatgoogle`
- [x] Add `jsoup`, `opencc4j` (check Simplified → Traditional and Taiwan phrases), `.gitignore` (`cache/`, `.env`, `target/`)
- [x] `.env.example` with `SERPAPI_API_KEY`; `application.properties` (title bonus, depth/page limits, delay, budget)
- [x] Models in `model/` (PLAN §2.1)
- [x] `eval/NOTES.md`, README skeleton
- [x] `./mvnw test` passes with a context-loads test
- [ ] **[M]** User: sign up at serpapi.com (free plan) — needed from Stage 3

### 🛑 Gate 0 — Setup

## Phase 1 — Stage 1: Page Ranking
- [x] `dsa.BoyerMooreMatcher` **[T]** (compare with brute force, overlapping matches, Chinese, pattern longer than text)
- [x] `dsa.MergeSort` **[T]** (stable, edge cases)
- [x] `text.TextNormalizer` **[T]** (full-width, case, `机器学习` → `機器學習`)
- [x] `text.QueryParser` **[T]** (`AI 代理`, full-width space/comma, `、`, quotes, weights `ai:2`)
- [x] HTML fixtures: English, Traditional, Simplified, Big5, mixed, empty, nav-heavy
- [x] `fetch.HtmlParser` **[T]** (title, body without nav/footer/scripts, links, Big5)
- [x] `fetch.RobotsRules` **[T]**
- [x] `fetch.JsoupPageFetcher` **[T]** with a local test server (timeout, 404, PDF, redirect, size cap, delay)
- [x] `fetch.CachedPageFetcher` **[T]** (second run = no requests, refresh)
- [x] `rank.WordCounter` **[T]** (English boundaries, `AI代理`, Chinese substring, title/body)
- [x] `rank.PageScorer` + `rank.PageRanker` **[T]** (hand-computed scores, errors last, ties)
- [x] `GET/POST /api/pages` **[T]** (MockMvc)
- [x] **[M]** Run on 10 real URLs (≥ 4 Chinese); check the ranking makes sense
- [x] **[D]** Record the title bonus and why

### 🛑 Gate 1 — Page Ranking

## Phase 2 — Stage 2: Site Ranking
- [x] `model.WebTree`: post-order `computeScores`, pre-order `print` **[T]** (hand-checked small tree)
- [x] `rank.SiteCrawler`: BFS with queue + visited set, same host, depth/page limits **[T]** (fake site with a cycle, duplicates, relative/off-site/PDF links)
- [x] `dsa.MinHeap` **[T]** (random inputs vs sorting, max-heap via reversed comparator)
- [x] Link text kept on pages (`model.Link`); `rank.LinkPriority` (2 × hits in link text + hits in URL) **[T]**
- [x] Best-first crawling: frontier is a `MinHeap`, most promising link first, BFS order on ties **[T]**
- [x] Site score modes: `best` (best page + 0.1 × rest, default) and `sum`; `siteScore` API parameter **[T]**
- [x] Politeness delay 1 s → 0.5 s (`beatgoogle.crawl.delay-millis`)
- [x] Chinese fake site (Chinese paths, Big5 page) **[T]**
- [x] `rank.SiteRanker` (merge sort of sites) **[T]**
- [x] `GET /api/sites` with JSON tree + printed tree **[T]**
- [x] **[M]** Crawl 3 real small sites (≥ 1 Chinese); check a few node counts by hand
- [x] **[D]** Record depth/page limits, delay, link priority formula, site score mode

### 🛑 Gate 2 — Site Ranking

## Phase 3 — Stage 3: Refine Google
- [x] **[D]** First: write `eval/queries.json` (~20 queries, zh/en/mixed); frozen from now on
- [x] `search.SearchProvider`, `FileSearchProvider` **[T]**
- [x] `search.SerpApiProvider` **[T]** (saved JSON responses, error response, missing key, Chinese locale params)
- [x] `search.QueryBudget` + search cache **[T]** (cache hits free, monthly limit, demo reserve)
- [x] Re-ranking pipeline: hits → small trees → merge sort → original vs new rank **[T]**
- [x] `GET /api/search?q=...` **[T]**
- [x] Blocked or empty result pages are scored from Google's title + snippet **[T]**
- [x] Replay mode `beatgoogle.search.provider=file` (saved results, no quota) **[T]**
- [x] Eval collector (`--collect-eval`): resumable, one failed query doesn't stop the run **[T]**
- [x] Google gets the query exactly as typed; results show the keywords as typed (`Keyword.display`) **[T]**
- [x] One flat list of pages (Google's results + pages found through them, each once), score = own score × keyword coverage **[T]**
- [x] At most 2 pages per site before other sites' pages (`beatgoogle.search.max-per-site`) **[T]**
- [x] **[M]** Fetch and save Google results for the ~20 eval queries; try 5 more (≥ 2 Chinese)

### 🛑 Gate 3 — Refine Google

## Phase 4 — Stage 4: Semantic Analysis
- [ ] Top-k with `dsa.MinHeap` (built in Stage 2) **[T]**
- [ ] Add `jieba-analysis`; stopword files (zh + en)
- [ ] `expand.KeywordExpander`: candidate terms, HashMap counts, "≥ 2 of 5 pages" filter, top-5 by heap **[T]** (English + Chinese fixtures)
- [ ] Weighted re-ranking (originals 1.0, related 0.5) + optional 1 extra search **[T]**
- [ ] `/api/search?expand=true` **[T]**
- [ ] **[M]** Try 3 queries (≥ 1 Chinese); check the related terms make sense
- [ ] **[D]** Record k, m, weights

### 🛑 Gate 4 — Semantic Analysis

## Phase 5 — Stage 5: Publish
- [ ] Thymeleaf search page: form, results table with rank change, related terms, collapsible trees, remaining searches
- [ ] Chinese input (full-width comma/space), CJK fonts, phone layout
- [ ] Limits (keywords, results, timeout) **[T]**
- [ ] `Dockerfile`; deploy to Render; URL in README
- [ ] **[M]** Test from a clean browser and a phone with random English and Chinese keywords

### 🛑 Gate 5 — Publish

## Phase 6 — Stage 6: LLM Comparison
- [ ] Prompt template (en + zh); paste LLM answers into `eval/llm/<model>/<query>.json`
- [ ] Relevance labels CSV for all unique top-10 URLs (user labels 0/1)
- [ ] `EvalRunner`: precision@10, overlap, LLM URL validity → `eval/results.csv` **[T]**
- [ ] Charts (spreadsheet) and the report: method, results, discussion, limitations

### 🛑 Gate 6 — LLM Comparison

## Phase 7 — Polish
- [ ] README: overview, architecture, DSA map, install, usage, deployment, results
- [ ] Final test run; no secrets in git history
- [ ] Demo plan
