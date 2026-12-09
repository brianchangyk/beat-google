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
- [x] **[D]** Word splitting: `jieba-analysis` tried and rejected (splits Taiwan terms and names badly); dictionary-free term discovery instead (PLAN Stage 4)
- [x] `dsa.TopK` (top-k with `MinHeap`) **[T]**
- [x] `expand.TermCounter`: 2–6-character Chinese strings + English words per page **[T]**
- [x] Stopword files `stopwords_zh.txt`, `stopwords_en.txt` (incl. web boilerplate)
- [x] `expand.BackgroundCorpus`: build from the page cache, save/load, `--build-background` **[T]**
- [x] `expand.KeywordExpander`: filters (≥ 2 of 5 pages, 3+ times, stopwords, keywords, grammar-character edges, fragments), TF-IDF score, top 5 by heap, overlapping terms merged **[T]** (English + Chinese fixtures)
- [x] Re-scoring with related terms (weight 0.5, coverage on typed keywords only), `rankBefore` **[T]**
- [x] Optional extra search (typed query + top 2 terms), ≤ 2 API calls **[T]**
- [x] `/api/search?expand=true&extraSearch=true` **[T]**
- [x] Store Google's "related searches" from SerpApi with each saved search (for comparison in Stage 6) **[T]**
- [x] **[M]** Fetch the pages of the 20 evaluation queries (cached searches, no quota) and build the background from them
- [x] **[M]** Try 3 cached queries (≥ 1 Chinese); check the related terms make sense
- [x] Per-site rule: a site's Google result always keeps one of its 2 places (real check with `jev`) **[T]**
- [x] Regressions from the real check: keywords cut out of the text before counting (no 積電法說), English plurals of keywords dropped (no `agents`), one page per site for learning (no "brian holt drag") **[T]**
- [x] **[D]** Record k, thresholds, weights

### 🛑 Gate 4 — Semantic Analysis

## Phase 5 — Stage 5: Publish
- [x] **[D]** Decisions (user): English page; team demo, so one simple **daily limit for the whole site** (20 new searches/day) on top of the monthly limit and demo reserve, no per-person tracking; Swagger API docs; URL APIs (`/api/pages`, `/api/sites`) on locally, off online; Render free plan deploying from a private GitHub repo
- [x] `QueryBudget` daily limit (+ "searches left today") **[T]**
- [x] Input limits: at most 5 keywords and 100 characters per query **[T]**
- [x] Time limit per search (pages not loaded in time are scored from Google's snippet) **[T]**
- [x] Saved evaluation searches are used before paying (they stay free after a server restart) **[T]**
- [x] `beatgoogle.web.url-apis-enabled` (true locally, false in Docker) **[T]**
- [x] Swagger UI (springdoc-openapi) with descriptions for every endpoint, parameter and field **[T]**
- [x] Search page (Thymeleaf, English): search box, related-terms and extra-search options, searches left today/this month, results with source and rank change, related terms, "searching…" indicator, phone layout, Chinese input **[T]**
- [x] `Dockerfile`, `.dockerignore`, `render.yaml` (Render blueprint)
- [x] **[M]** Container tested locally (512 MB limit: page and Swagger 200, URL APIs 404, saved search free, 362 MB used)
- [x] README: run, Swagger, page, settings (daily limit, demo reserve, URL APIs), deploy steps
- [x] **[M]** User: push to GitHub (private repo), create the Render web service, set `SERPAPI_API_KEY`; URL in README (https://beat-google.onrender.com)
- [ ] **[M]** Test the deployed page from a clean browser and a phone with random English and Chinese keywords

### 🛑 Gate 5 — Publish

## Change request — Site topic (職涯)
- [x] **[D]** Decisions (user): topic 職涯, English-only queries get `career`; saved evaluation searches no longer used as free answers and not collected again
- [x] `search.Topic`: adds the topic to keywords and query, not twice, language from the typed keywords, weight **[T]** (incl. Simplified 职涯, English whole word)
- [x] Settings `beatgoogle.topic.zh/en/weight` (Chinese as `\u` escapes: the properties file is read as ISO-8859-1) **[T]**
- [x] `/api/search` and the page add the topic and show it; topic not counted toward the 5-keyword limit **[T]**
- [x] Seed of saved searches off (`seed-dir` empty; Dockerfile no longer copies them)
- [x] **[M]** Real search `軟體工程師` → Google asked `軟體工程師 職涯`; top 8 are career pages (104職場力, 104職涯診所, ExplainThis)
- [ ] **[M]** User: test the deployed site after Render redeploys

## Change request — Faster search, 3 pages per site (2026-12-03)
- [x] **[D]** Decisions (user): `max-per-site` 2 → 3, `sub-pages` 5 → 3, politeness delay 0.5 s → 0.25 s
- [x] Settings changed; `BeatGooglePropertiesTest` updated **[T]**; comment above every setting in `application.properties`
- [x] PLAN, README, HOW_IT_WORKS, CLAUDE.md rule 6 and the `/api/search` description updated
- [ ] **[M]** User: run a new search and check the speed and ranking

## Change request — Traditional Chinese page, tech dashboard style (2026-12-09)
- [x] **[D]** Decisions (user): page text in Traditional Chinese; dark "tech dashboard" style (neon, grid, glowing cards); Simplified Chinese from results shown in Traditional
- [x] `TextNormalizer.toTraditional` for display: Simplified text only, characters only (no Taiwan terms), Traditional text unchanged (郁, 台) **[T]**
- [x] Page: titles, snippets, keyword counts and Google suggestions shown in Traditional; score bar; empty fields left out **[T]**
- [x] README updated
- [ ] **[M]** User: check the page on a computer and a phone

## Phase 6 — Stage 6: LLM Comparison
> **On hold: the team is reviewing the draft plan (PLAN.md, Stage 6, section 6.5 lists the
> open decisions).** The tasks below are the proposal and may change.

- [ ] **[D]** Team decisions: by hand or API, models, plain baseline, related terms as-is, top 5 or 10, iterative search
- [ ] (optional) Iterative related-terms search (repeat learn → search again, at most 2–3 rounds) **[T]**
- [ ] Prompt generator: all 20 prompts (Chinese / English templates, our related terms) + answer templates in `eval/llm/` **[T]**
- [ ] **[M]** Team: ask ChatGPT, Gemini, DeepSeek; paste the answers (with model and date)
- [ ] Run our systems on the 20 queries (Google order, Stage 3, + related terms, + search again)
- [ ] URL check for the LLM answers (do they exist?) **[T]**
- [ ] Labeling spreadsheet of all unique top-k URLs **[T]**
- [ ] **[M]** Team: label each URL relevant (1) or not (0)
- [ ] `EvalRunner`: precision@k, overlap, URL validity, by language → `eval/results.csv` **[T]**
- [ ] Charts and the report: method, results, discussion, limitations

### 🛑 Gate 6 — LLM Comparison

## Phase 7 — Polish
- [ ] README: overview, architecture, DSA map, install, usage, deployment, results
- [ ] Final test run; no secrets in git history
- [ ] Demo plan
