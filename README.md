# beat-google

A staged mini search engine for the NCCU Data Structures & Algorithms course project
"Let's Beat Google!". It ranks web pages and whole sites by keyword appearances,
re-ranks real Google results (via SerpApi), finds related keywords, and runs as a
Spring Boot web application. The core logic is built from the course's data structures
(Boyer-Moore, merge sort, trees and traversals, best-first search with a heap, hash maps).

Traditional Chinese, Simplified Chinese, English and mixed queries are supported.

> **Live:** https://beat-google.onrender.com
>
> Status: **Stage 5 (web page and deployment)**. See `TODO.md` for progress and `PLAN.md` for the specs.
>
> **How everything works** (with diagrams): [`docs/HOW_IT_WORKS.md`](docs/HOW_IT_WORKS.md)

## Requirements
- Java 17+ (the Maven wrapper downloads Maven itself)

## Build, test, run
```bash
./mvnw test                 # all tests run offline
./mvnw spring-boot:run      # http://localhost:8080
```

## Usage

### The search page (Stage 5)
Start the app (`./mvnw spring-boot:run`) and open **http://localhost:8080/**: type keywords,
optionally tick 「使用相關詞」 (free) or 「用相關詞再搜一次」 (1 more search), and press 搜尋.
Each result shows its score with a bar, where it came from (Google #n with ↑/↓, or 「經由 Google
#n 找到」), and how often your keywords appear. The page shows how many new searches are left
today and this month. The page is in Traditional Chinese with a dark "tech dashboard" style;
Simplified Chinese titles, snippets and Google suggestions are shown in Traditional characters
(the links and the JSON API are unchanged).

**Topic:** every search is kept on the site's topic, **職涯** (career). The topic is added to
the query sent to Google (`軟體工程師` → `軟體工程師 職涯`; English-only queries get `career`) and
counts like one of your keywords, so a page without it gets at most half its score. It is not
added again if you already typed it (also as 职涯 or inside a word like 職涯規劃).

### API documentation (Swagger)
**http://localhost:8080/swagger-ui.html** lists every endpoint, parameter and response field,
with a "Try it out" button. The OpenAPI document is at `/v3/api-docs` (importable into Postman).

### Rank a list of pages (Stage 1)
Start the app (`./mvnw spring-boot:run`), then:
```bash
curl -G http://localhost:8080/api/pages \
  --data-urlencode "keywords=ai agent" \
  --data-urlencode "urls=https://aws.amazon.com/what-is/ai-agents/,https://example.com/"

curl -G http://localhost:8080/api/pages \
  --data-urlencode "keywords=机器学习，代理" \
  --data-urlencode "urls=$(paste -sd, - < eval/urls_zh.txt)"
```
- Keywords are split on spaces, full-width spaces, `,` `，` `、`; quotes keep a phrase
  (`"ai agent"`); `ai:2` gives a keyword weight 2.
- Simplified and Traditional Chinese match each other (`机器学习` = `機器學習`, `人工智能` = `人工智慧`).
- score = Σ weight × (3 × title count + body count). Failed pages get score 0 and an `error`.
- Pages are cached in `cache/pages/`; a second run makes no network requests. Add `&refresh=true` to re-download.

### Rank whole sites (Stage 2)
Each site is crawled into a tree (same site only, depth 2, at most 20 pages). The crawler
fetches the most promising links first (keywords in the link text or URL), using a heap.
The site score is the best page's score plus 10% of the other pages (post-order traversal);
add `siteScore=sum` to add up all pages instead.
```bash
curl -G http://localhost:8080/api/sites \
  --data-urlencode "keywords=AI 代理" \
  --data-urlencode "urls=https://www.ithome.com.tw/,https://example.com/" | python3 -m json.tool
```
The response has the nested `tree` and a `printedTree` text you can read directly. Crawling is
slow the first time (0.25 s between pages of one site); it is cached afterwards.
```bash
# compare the two site score modes
curl -G http://localhost:8080/api/sites --data-urlencode "keywords=AI 代理" \
  --data-urlencode "urls=https://aws.amazon.com/tw/what-is/ai-agents/,https://www.ithome.com.tw/" \
  --data-urlencode "siteScore=sum"
```

### Re-rank Google's results (Stage 3)
Needs `SERPAPI_API_KEY` in `.env`. Each new search uses 1 of the 250 free SerpApi searches
per month; the same keywords (any order, Simplified or Traditional) come from the cache for free.
```bash
curl -s -G http://localhost:8080/api/search --data-urlencode "q=郁方 政大" | python3 -c "
import json,sys; d=json.load(sys.stdin); print(d['query'], '| from cache:', d['fromCache'], '| searches left:', d['searchesLeft'])
for r in d['results']: print(r['rank'], round(r['score'],1), ('Google #%d (%+d)' % (r['googleRank'], r['rankChange'])) if r['googleRank'] else 'found via #' + str(r['foundVia']), r['title'][:40])"
```
For each Google result we also fetch its 5 most promising same-site pages. All pages go into
one list (each page once), scored by keyword counts × the share of your keywords on the page,
so a page Google did not list can come first. At most 3 pages of one site come before other
sites' pages, and if Google listed a page of that site, that page is always one of the three. Pages that block crawlers (or show no text) are scored from Google's title and
snippet instead.

#### `/api/search` response fields
Top level:

| field | meaning |
|---|---|
| `query` | what was sent to Google, exactly as typed |
| `keywords` | your keywords: `display` = as typed, `text` = internal matching form, `weight` |
| `locale` | `ZH_TW` (google.com.tw, any keyword with Chinese) or `EN` (google.com) |
| `fromCache` | `true` = no SerpApi search was used (same keywords searched before) |
| `searchesLeft` | development searches left this month (the last 60 are kept for the demo) |
| `googleResults` | how many different pages Google returned |
| `results` | the ranked pages, best first (below) |

Each entry in `results` (example: 郁方's faculty profile for `郁方 政大`, found through Google's #3):
```json
{ "rank": 1,
  "url": "https://mis2.nccu.edu.tw/zh_tw/Faculty/%E7%89%B9%E8%81%98%E6%95%99%E6%8E%88/%E9%83%81%E6%96%B9-33653605",
  "title": "郁方 | 政治大學商學院-資訊管理學系",
  "score": 49, "ownScore": 49, "coverage": 1,
  "counts": { "郁方": {"title": 1, "body": 43}, "政大": {"title": 0, "body": 3} },
  "googleRank": null, "rankChange": null, "foundVia": [3],
  "snippet": "", "usedSnippet": false, "fetchError": null }
```

| field | meaning |
|---|---|
| `rank` | our position (1 = best) |
| `url` | the page; Chinese is percent-encoded (`%E9%83%81%E6%96%B9` = 郁方) |
| `title` | the page title (Google's title if we could not read the page) |
| `score` | what the list is sorted by: `ownScore × coverage` |
| `ownScore` | Σ weight × (3 × title count + body count) over the keywords |
| `coverage` | share of the keywords that appear on the page at least once (1 = all, 0.5 = half) |
| `counts` | per keyword (as typed): appearances in the title and in the body |
| `googleRank` | Google's position if the page is one of Google's results; `null` = found through one |
| `rankChange` | `googleRank − rank` for Google results (positive = we moved it up); otherwise `null` |
| `foundVia` | the Google results whose pages led us here (their Google ranks) |
| `snippet` | Google's summary text (Google results only) |
| `usedSnippet` | `true` = the page was blocked, broken or empty, so Google's title + snippet were scored |
| `fetchError` | why the page could not be read (e.g. `HTTP 403`, `blocked by robots.txt`), else `null` |

How the example's 49 is computed: 郁方 = 3 × 1 (title) + 43 (body) = 46; 政大 = 3 × 0 + 3 = 3;
own score 49; both keywords present → coverage 1 → score 49. Matching is exact: 「政治大學」
does not contain 「政大」, so it does not count for 政大. At most 3 pages per site come before
other sites' pages, so the list is not always strictly by score.

### Related terms (Stage 4)
Add `expand=true` to learn **related terms** from the best pages of the search and rank again
with them (no extra search). Add `extraSearch=true` to also ask Google once more with your
query plus the top 2 related terms (1 more search; free when repeated).
```bash
curl -s -G http://localhost:8080/api/search --data-urlencode "q=台積電 法說會" \
  --data-urlencode "expand=true" | python3 -c "
import json,sys; d=json.load(sys.stdin)
print('related:', ', '.join(t['term'] for t in d['relatedTerms']), '| extra query:', d['extraQuery'])
for r in d['results'][:10]: print(r['rank'], '(was %s)' % r['rankBefore'], round(r['score'],1), r['title'][:40])"
```
How related terms are found (no dictionary or word splitter): your keywords are cut out of the
top 5 pages (one per site); every 2–6-character Chinese string and English word is counted;
a term must appear on at least 2 of those pages, 3+ times, and not be a stopword or a piece of
a longer term (台積 inside 台積電); terms common on ordinary pages (使用, these) are weighted
down using a stored background table; the best 5 are picked with a min-heap. They count half
as much as your keywords, and a page still needs your own keywords to score at all.

| request parameter | default | effect |
|---|---|---|
| `expand` | `false` | learn related terms and rank again (no extra search) |
| `extraSearch` | `false` | also search Google with your query + the top 2 related terms (1 more search; turns `expand` on) |

| response field | meaning |
|---|---|
| `relatedTerms` | `[{term, pages, count, score}]`: on how many of the top pages, how often, and the score |
| `extraQuery` | the second query sent to Google, or `null` |
| `googleRelatedSearches` | Google's own "related searches" (stored for comparison, not used for ranking) |
| `results[].rankBefore` | the rank before expansion (`null` without `expand`, or for pages only the extra search found) |
| `results[].extraRank` | the page's position in the extra search, or `null` |

Offline replay of the saved evaluation searches (no quota):
`./mvnw spring-boot:run -Dspring-boot.run.arguments="--beatgoogle.search.provider=file"`

## Settings
All settings are in `src/main/resources/application.properties`. Each can be changed without
code: locally with `--name=value` (e.g. `./mvnw spring-boot:run -Dspring-boot.run.arguments="--beatgoogle.search.daily-limit=50"`),
online with an environment variable in Render (dots and dashes become `_`, uppercase).

| setting | environment variable | default | meaning |
|---|---|---|---|
| `beatgoogle.search.daily-limit` | `BEATGOOGLE_SEARCH_DAILY_LIMIT` | 20 | new (paid) searches per day for the whole site; 0 = no daily limit |
| `beatgoogle.search.monthly-limit` | `BEATGOOGLE_SEARCH_MONTHLY_LIMIT` | 240 | paid searches per month (SerpApi free plan: 250) |
| `beatgoogle.search.demo-reserve` | `BEATGOOGLE_SEARCH_DEMO_RESERVE` | 60 | the last searches of the month kept for the demo; **set it to 0 on demo day** to use them |
| `beatgoogle.search.time-limit-seconds` | `BEATGOOGLE_SEARCH_TIME_LIMIT_SECONDS` | 40 | pages not loaded by then are scored from Google's snippet |
| `beatgoogle.topic.zh` | `BEATGOOGLE_TOPIC_ZH` | 職涯 | topic added to Chinese and mixed queries; empty = no topic |
| `beatgoogle.topic.en` | `BEATGOOGLE_TOPIC_EN` | career | topic added to English-only queries; empty = no topic |
| `beatgoogle.topic.weight` | `BEATGOOGLE_TOPIC_WEIGHT` | 1.0 | the topic's weight in scoring (typed keywords have 1.0) |
| `beatgoogle.web.url-apis-enabled` | `BEATGOOGLE_WEB_URL_APIS_ENABLED` | true locally, **false in Docker** | whether `/api/pages` and `/api/sites` exist |
| – | `SERPAPI_API_KEY` | – | the SerpApi key (`.env` locally, a secret online) |

**URL APIs (`/api/pages`, `/api/sites`)** download any address they are given, so the online
version turns them off: the `Dockerfile` sets `BEATGOOGLE_WEB_URL_APIS_ENABLED=false`, and
locally they are on. To turn them off locally:
`./mvnw spring-boot:run -Dspring-boot.run.arguments="--beatgoogle.web.url-apis-enabled=false"`.
To turn them on online (not recommended): set `BEATGOOGLE_WEB_URL_APIS_ENABLED=true` in Render
→ Environment and redeploy. When off, they answer 404 and are not listed in Swagger.

Searches made before are free and do not count toward the limits. The 20 saved evaluation
searches (`eval/search_results/serpapi/`) are no longer used for free answers
(`beatgoogle.search.seed-dir` is empty): they were made without the topic, so they match no query.

## Run with Docker
```bash
docker build -t beat-google .
docker run --rm -p 8080:8080 -e SERPAPI_API_KEY=your-key beat-google
# open http://localhost:8080/  (the URL APIs are off, as online)
```

## Deploy (Render free plan, private GitHub repository)
The repository can stay **private**; only the website is public.
1. Push this repository to GitHub (private is fine).
2. Sign in at https://render.com with GitHub and allow Render to access this repository.
3. **New → Blueprint**, pick the repository: Render reads `render.yaml` (a free Docker web
   service). When asked, enter `SERPAPI_API_KEY`. (Or **New → Web Service**, runtime Docker,
   instance type Free, and add `SERPAPI_API_KEY` under Environment.)
4. Wait for the build (about 5 minutes the first time); the site is at
   `https://<service-name>.onrender.com`.
5. Every push to the main branch deploys again.

Free-plan notes: the service sleeps after 15 minutes without visitors (the first visit then
takes about a minute; open it before a demo), and its disk is wiped on every restart (cached
searches are lost; saved evaluation searches stay free).

**Public URL:** https://beat-google.onrender.com (API docs: https://beat-google.onrender.com/swagger-ui.html)

## Configuration
Copy `.env.example` to `.env` and fill in `SERPAPI_API_KEY` (needed from Stage 3).
Never commit `.env`. Other settings are in `src/main/resources/application.properties`.

## Project layout
```
src/main/java/tw/edu/nccu/beatgoogle/
  dsa/      hand-written course data structures
  model/    pages, keywords, site trees, ranked results
  text/     Chinese/English normalization and query parsing
  fetch/    polite, cached page fetching
  rank/     page and site ranking
  search/   Google results via SerpApi
  expand/   related keywords
  web/      REST API and web page
eval/       notes, queries, results
```
