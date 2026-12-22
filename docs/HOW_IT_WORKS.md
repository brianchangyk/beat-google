# How BeatGoogle works

BeatGoogle takes your keywords, gets Google's results for them, also looks at a few pages
each result links to, and ranks all those pages by **how much each page is about your
keywords**. Optionally it learns **related terms** from the best pages and uses them to rank
again or to search once more. Everything is built on the course's data structures
(Boyer-Moore, merge sort, trees, heaps, hash maps).

Contents: [1. Using it](#1-using-the-search-page) · [2. Reading a result](#2-reading-a-result) ·
[3. The whole flow](#3-the-whole-flow) · [4. Getting Google's results](#4-getting-googles-results-and-protecting-the-quota) ·
[5. Fetching pages](#5-fetching-the-pages-best-first-crawl) · [6. Scoring and order](#6-scoring-and-order) ·
[7. Related terms](#7-related-terms-stage-4) · [8. Parameters](#8-parameters-and-settings) ·
[9. Why it is designed like this](#9-why-it-is-designed-like-this) · [10. Course data structures](#10-course-data-structures) ·
[11. Local-only APIs](#11-local-only-apis-stages-1-and-2)

---

## 1. Using the search page

Open the site (online, or `http://localhost:8080/` locally).

```
┌──────────────────────────────────────────────────────────────┐
│  BeatGoogle   [ 郁方 政大                         ] [Search]  │
│  ☐ Use related terms (free)   ☐ Search again with them (uses 1 more search)
│  Searches left today: 19 · this month: 179                   │
└──────────────────────────────────────────────────────────────┘
```

| element | what it does |
|---|---|
| **search box** | your keywords. Separate them with spaces (also the full-width space) or `,` `，` `、`. `"quotes"` keep a phrase together; `word:2` makes a keyword count double. At most 5 keywords and 100 characters. Simplified and Traditional Chinese both work. |
| **Use related terms** (`expand`) | after the normal ranking, learns about 5 **related terms** from the best pages and ranks the same pages again with them. **Free**: no extra Google search. |
| **Search again with them** (`extraSearch`) | also asks Google **once more** with your keywords + the top 2 related terms, and adds the new pages to the list. **Costs 1 more search.** Ticking it also turns on "Use related terms". |
| **Searches left today / this month** | new (paid) searches still allowed for the whole site. Searches made before are free and do not count. |
| **Searching…** | appears while a new search runs (10–60 s: it downloads about 40 pages). A search made before is instant. |
| **Related terms** (chips) | shown with "Use related terms"; hover a chip to see on how many top pages and how often it appeared. |
| **Google suggests** (chips) | Google's own "related searches"; clicking one starts that search. Shown for comparison, not used for ranking. |
| **Also searched: …** | with "Search again with them": the second query that was sent to Google. |
| **API documentation (Swagger)** | link at the bottom: every API endpoint, parameter and field, with "Try it out". |

---

## 2. Reading a result

```
2   政大教學大綱                                            ← title, a link to the page
    newdoc.nccu.edu.tw/teaschm/1132/schmPrv.jsp-yy=113&…   ← the address (Chinese shown readable)
    score 10.0   Google #1 ↓1   was #4   郁方 ×7 · 政大 ×1  ← the "meta" line
    郁 方老師，教授主題：「AI+資安」…                        ← Google's snippet
    Scored from Google's title and snippet (page: HTTP 403) ← only when the page could not be read
```

| part | meaning |
|---|---|
| **number on the left** | our rank (1 = best) |
| **score 10.0** | what the list is sorted by: *keyword score × coverage* (section 6) |
| **職缺優先** (green tag) | a job page of the company you searched for; these pages are listed before all others (section 6) |
| **Google #1** | the page is Google's 1st result |
| **Found via Google #3** (instead) | Google did not list this page; we found it as a link on Google's 3rd result |
| **Extra search #2** (instead) | the page came from the second search ("Search again with them") |
| **↑3 green / ↓1 red / = grey** | our rank compared with Google's: ↑ we moved it up, ↓ down, = same. Only for Google's results. |
| **was #4** | only with related terms: the rank before the related terms were used |
| **郁方 ×7 · 政大 ×1** | how often each keyword (and related term) appears on the page, title + body |
| **grey text** | Google's snippet (only for pages Google returned) |
| **orange note** | the page could not be read (blocked by the site, HTTP error, empty JavaScript page, or too slow), so Google's title and snippet were scored instead |

---

## 3. The whole flow

```mermaid
flowchart TD
    U["You type keywords<br/>(page or /api/search)"] --> P["Parse keywords<br/>split, normalize Chinese, check limits,<br/>add the topic 職涯 / career"]
    P --> S["Get Google's results<br/>(cache → budget → SerpApi)"]
    S --> H["Google's results<br/>usually 6–9 pages"]
    H --> C["For each result, in parallel:<br/>fetch the page + its 5 most promising<br/>same-site links (best-first, heap)"]
    C --> B{"page readable?"}
    B -- "no: blocked / error /<br/>empty / too slow" --> SN["use Google's title + snippet"]
    B -- yes --> L
    SN --> L["One flat list of all pages<br/>(each page once, hash map by URL)"]
    L --> SC["Score each page<br/>keyword score × coverage<br/>(0 without a word you typed);<br/>mark company job pages"]
    SC --> O["Merge sort: job pages first, then by score;<br/>at most 3 pages per site first"]
    O --> E{"Use related terms?"}
    E -- no --> R["Show results"]
    E -- yes --> T["Learn 5 related terms<br/>from the top 5 pages (one per site)"]
    T --> X{"Search again with them?"}
    X -- no --> RS["Score again with the related terms<br/>(weight 0.5), sort again"]
    X -- "yes (1 more search)" --> X2["Search Google: your query + top 2 terms,<br/>add the new pages"] --> RS
    RS --> R
```

---

## 4. Getting Google's results and protecting the quota

Google's results come from **SerpApi** (real Google results through an official API; we never
scrape Google). The free plan allows **250 searches a month**, so every search goes through
several free checks first:

```mermaid
flowchart LR
    Q["keywords"] --> K{"searched before?<br/>(same keywords,<br/>any order, 简/繁)"}
    K -- yes --> FREE1["cache: free, instant"]
    K -- no --> BUD{"budget left?<br/>today ≤ 20<br/>month ≤ 180 (+60 reserve)"}
    BUD -- no --> NO["friendly message<br/>(HTTP 429)"]
    BUD -- yes --> API["SerpApi → Google<br/>google.com.tw for Chinese,<br/>google.com for English"]
    API --> SAVE["save in the cache"]
```

- **Exactly what you typed, plus the topic** (職涯, or career for English) is sent to Google
  (only spaces at the ends removed). Earlier
  versions converted the text first, which turned the surname 郁 into 鬱.
- **One search = Google's first page** of regular results (usually 6–9; ads, videos and
  "People also ask" are not included).
- **Locale:** if any keyword contains Chinese, Taiwan Google (`google.com.tw`, Traditional
  Chinese); otherwise English Google (`google.com`).
- **Budget:** 240 a month in total; development and normal use stop at 180, the last 60 are
  kept for the demo day (unlock them by setting `BEATGOOGLE_SEARCH_DEMO_RESERVE=0`); at most
  20 new searches a day for the whole site, so one person playing cannot use up the month.

---

## 5. Fetching the pages (best-first crawl)

For **each** Google result we build a small tree: the result page (layer 0) and up to **3**
pages it links to on the **same site** (layer 1). Which 3? The crawler guesses the value of
every link **before** downloading it and keeps the links in a **heap** (priority queue):

```
link priority = 2 × (keyword hits in the link text) + (keyword hits in the URL)
```

Only the keywords **you typed** count here, not the added topic 職涯 / career (since commit
`a944e1f`). Otherwise every career link on a career site gets a high priority: for
`資料分析師`, the three sub-pages chosen were 職涯博覽會 / 職涯探索 links that had little to do with
data analysts. If no link contains your words, the links found first are taken (often the
site's home page and menu).

```mermaid
flowchart TD
    A["fetch the Google result page"] --> B["read its links<br/>(same site, not PDF/images,<br/>not seen before)"]
    B --> C["put each link in the heap<br/>with its priority"]
    C --> D{"3 sub-pages fetched<br/>or heap empty?"}
    D -- no --> E["take the most promising link<br/>(ties: the one found first)"]
    E --> F["fetch it"] --> G{"same text as a page<br/>we already have?"}
    G -- "yes: skip<br/>(e.g. another tracking URL)" --> D
    G -- no --> H["add it to the tree"] --> D
    D -- yes --> Z["done: result page + ≤ 3 sub-pages"]
```

Every download is **polite and cached**:

- reads the site's `robots.txt` first and never fetches pages it forbids (Facebook forbids
  everything; library sites forbid their listing pages);
- waits 0.25 s between two requests to the same site (different sites run in parallel, 5 at a time);
- 10 s timeout, at most 2 MB, HTML only (PDFs etc. are skipped);
- every page is saved in `cache/pages/`, so the same search later downloads nothing;
  temporary network errors are *not* saved, so they are retried next time;
- the whole search has a **40 s time limit**: pages not loaded by then are scored from
  Google's snippet instead of making you wait.

---

## 6. Scoring and order

**Counting.** Page text and keywords are normalized the same way (full-width → half-width,
lowercase, Simplified → Traditional with Taiwan terms, so 机器学习 = 機器學習 and
人工智能 = 人工智慧). Keywords are found with **Boyer-Moore** string matching. An English
keyword must be a whole word (`ai` counts in `AI代理`, not in `said`); a Chinese keyword
counts wherever it appears.

**Score of one page:**

```
keyword score = Σ over keywords:  weight × (3 × count in title + count in body)
coverage      = share of your keywords that appear on the page at least once
score         = keyword score × coverage
```

Example (`郁方 政大`, 郁方's faculty profile): 郁方 = 3 × 1 + 43 = 46, 政大 = 3 × 0 + 3 = 3 →
keyword score 49; both keywords present → coverage 1 → **score 49**. A page with only one of
two keywords gets half (the department homepage: 政大 ×13, no 郁方 → 13 × ½ = 6.5).

**The topic alone scores 0** (since commit `a944e1f`). The topic 職涯 / career is added to every
search, so a page that has only the topic and none of your words would otherwise still get half
its score. Now such a page scores 0. Example (`資料分析師`): the Threads post (Google #5) has
職涯 (3 × 1 + 2 = 5) but no 資料分析師 → before 5 × ½ = 2.5, now **0**.

**Company job pages** (since commit `61e80a3`, class `search/JobPageDetector`). A page is a
*job match* when both hold:

1. the search looks like a company search: one company name with a company suffix (`永豐金控`,
   `國泰金控`, `鴻海集團`, `永豐 金控`, `SinoPac Holdings`), or any keyword with a job word
   (`永豐金控 職缺`, `台積電 職缺`). A single word without a suffix (`資料分析師`, `台積電`) does
   **not** count: on a career site a job title would mark almost every page (11 of 12 for
   `資料分析師`);
2. the page names that company (or its group: 永豐金控 → 永豐, so 永豐銀行 counts) **and** looks like
   a job page: a job word (職缺, 招募, 履歷, careers, jobs, …) in its title or URL, or at least 3
   different job words in its body (1 if only Google's snippet could be read).

Both checks use the same Boyer-Moore counting as the score.

**Order:**

```mermaid
flowchart LR
    A["all pages,<br/>each once"] --> B["score each page"]
    B --> C["merge sort:<br/>job matches first<br/>(Google's ones in Google's order,<br/>then the rest by score);<br/>other pages by score;<br/>ties: Google's results first,<br/>in Google's order"]
    C --> D["at most 3 pages per site first,<br/>inside the job group and inside the rest;<br/>a site's Google result always<br/>keeps one of the 3 places;<br/>its other pages move down"]
    D --> E["number 1, 2, 3 …"]
```

- A job match is listed **before every other page, whatever its score**: a job page with
  score 3 is above an article with score 70.
- Inside the job group, **Google's own results keep Google's order**, and job pages we found
  ourselves follow by score. Reason: the company's own recruiting site is often a JavaScript page
  we cannot read (`bankrecruit.sinopac.com` has no text for us), so it scores 0, while job boards
  repeat the name (104's 永豐 page: 永豐 ×21). Google's #1 was the official recruiting site for both
  `永豐金控` and `國泰金控`.
- Google's own results are **always listed** (even with score 0), so you can always compare
  with Google. Pages *found through* a result are listed only if their score is above 0 or
  they are job matches.
- A page reached from several results (e.g. a site's homepage) appears **once**, with all
  the results it was found through.

---

## 7. Related terms (Stage 4)

Used when "Use related terms" is ticked. No dictionary or word splitter is used (the
`jieba` splitter was tried and broke Taiwan terms: 台積電法說會 → 台積 / 電法 / 說 / 會).
The pages themselves define the words:

```mermaid
flowchart TD
    A["top 5 readable pages<br/>(one per site)"] --> B["cut your keywords out of the text<br/>臺積電法說會毛利率 → | | 毛利率"]
    B --> C["count every 2–6-character Chinese string<br/>and every English word (hash map)"]
    C --> D["keep terms on ≥ 2 of the 5 pages, ≥ 3 times;<br/>drop stopwords, plurals of your keywords,<br/>pieces of longer terms (台積 inside 台積電)"]
    D --> E["score = pages × ln(1 + count) × rarity<br/>(rarity from a table of 433 ordinary pages:<br/>common words like 使用 / these score low)"]
    E --> F["top 5 with a min-heap (top-k)"]
    F --> G["score all pages again:<br/>your keywords weight 1.0,<br/>related terms weight 0.5,<br/>coverage = your keywords only"]
```

- Your keywords always count twice as much as a related term, and a page **without your
  words still scores 0**, so related terms can re-order on-topic pages but never bring in
  off-topic ones.
- "**was #k**" on a result shows its rank before this step.
- Examples: 台積電 法說會 → 製程, 毛利率, 產能, 先進, 展望; 機器學習 入門 → tensorflow,
  深度學習, 實作, python, numpy; ai agent → execution, actions, logic, autonomous, enterprise.
- **Search again with them** sends e.g. `資料結構 演算法 leetcode tree`; its new pages are
  scored the same way and mixed into the list ("Extra search #n").

---

## 8. Parameters and settings

**Request parameters** (page checkboxes and `/api/search`):

| parameter | default | effect | cost |
|---|---|---|---|
| `q` | – | your keywords | 1 search the first time, then free |
| `expand` | false | learn related terms and rank again | free |
| `extraSearch` | false | search again with your query + top 2 related terms (turns `expand` on) | 1 more search, then free |
| `refresh` | false | API only: download the pages again instead of using the page cache | no search |

**Settings** (`application.properties`; online as environment variables in Render):

| setting | value | why |
|---|---|---|
| title bonus | 3 | a keyword in the title says more about the page than one more mention in the body |
| sub-pages per Google result | 3 | enough context; 5 made a new search slow when most pages are on one site |
| pages per site before other sites | 3 | one site cannot fill the top 10 |
| daily / monthly limit, demo reserve | 20 / 240 / 60 | the free SerpApi plan has 250 a month |
| time limit per search | 40 s | slow sites must not block the answer |
| delay between requests to one site | 0.25 s | polite crawling, without long waits on one big site |
| URL APIs (`/api/pages`, `/api/sites`) | on locally, off online | they download any address they are given |

---

## 9. Why it is designed like this

| design | reason (what we saw) |
|---|---|
| **SerpApi** instead of Google's own API or scraping | Google's Custom Search API is closed to new customers; scraping Google breaks its rules and gets blocked |
| **Look at 3 sub-pages per result** | Stage 3 asks to apply the site ranking to the search results; sub-pages also find better pages Google did not list (郁方's faculty profile, found via Google #3, ranks 1st) |
| **One flat list of pages** instead of one score per site | with one combined score per site, results from one site were lifted by the same shared homepage and tied |
| **× coverage** | a page with only one of your keywords (the 政大 homepage for `郁方 政大`) must not win |
| **3 pages per site, Google's result keeps a place** | for `ai agent`, 6 of the top 10 were from one company site; for `jev`, a site's sub-pages pushed its own Google result to 12th |
| **Snippet when a page cannot be read** | LinkedIn, Reddit, Facebook, Wikipedia block crawlers; scoring them 0 would push Google's #1 to the bottom only because we could not read it |
| **Send Google exactly what you typed** | converting 郁 → 鬱 changed the search for a person's name |
| **No word splitter for related terms** | jieba split Taiwan terms and names into pieces |
| **Related terms count half, coverage only on your words** | related terms help on-topic pages but cannot bring in off-topic ones |
| **The added topic counts for nothing alone** (score and link priority use your words) | for `資料分析師`, the 2027 職涯博覽會 page (職涯 ×28, 資料分析師 ×1) ranked 1st, and the crawler spent all 3 sub-pages of Google #1 on 職涯 links |
| **Company job pages first, Google's order inside them** | `永豐金控` before: 104 first (22 points, 17 of them from 職涯), the official recruiting site 15th; now the official sites are 1st and 2nd (benchmark in `eval/NOTES.md`) |
| **A company search needs a company suffix or a job word** | with "any single keyword", `資料分析師` tagged 11 of 12 pages as job pages; now none. `台積電` alone no longer counts: type `台積電 職缺` |
| **Cache, saved searches, daily limit** | 250 free searches a month; a team demo should not run out |
| **robots.txt, delays, time limits** | be a polite crawler and keep searches under a minute |

---

## 10. Course data structures

| data structure / algorithm | where |
|---|---|
| **Boyer-Moore** string matching | counting keywords on a page (`dsa/BoyerMooreMatcher`) |
| **Merge sort** (stable) | ranking pages and sites (`dsa/MergeSort`) |
| **Min-heap / priority queue** | the crawler's frontier: most promising link first; top-5 related terms (`dsa/MinHeap`, `dsa/TopK`) |
| **Tree** + pre-order / post-order traversal | a site as a tree of pages; post-order adds the scores up, pre-order prints it (`model/WebTree`) |
| **Graph search** (best-first, BFS on ties) with a visited set | crawling a site whose links form cycles (`rank/SiteCrawler`) |
| **Hash tables** | visited pages, duplicate pages, keyword and term counts, the background table |

---

## 11. Local-only APIs (Stages 1 and 2)

These rank pages or sites **you** give (no Google search, no quota). They are on locally and
off online.

- `GET /api/pages?keywords=ai agent&urls=URL1,URL2`: downloads each URL and ranks it by the
  keyword score (Stage 1).
- `GET /api/sites?keywords=AI 代理&urls=SITE1,SITE2&siteScore=best|sum`: crawls each site
  (best-first, depth 2, up to 20 pages) into a tree and combines the page scores by a
  post-order traversal (Stage 2). `best`: best page + 0.1 × the other pages (one excellent
  page wins); `sum`: all pages added up (many on-topic pages win).

```mermaid
flowchart TD
    R["/ (start page) own 2"] --> A["/a own 3"]
    R --> B["/b own 0"]
    A --> A1["/a/1 own 1"]
    A1 -. "post-order: children first" .-> A
    A -. "/a total = 3 + 1 = 4" .-> R
    B -. "/b total = 0" .-> R
    R -. "site total = 2 + 4 + 0 = 6<br/>best page = 3" .-> S["site score (best mode):<br/>3 + 0.1 × (6 − 3) = 3.3"]
```

More detail: `PLAN.md` (specifications), `eval/NOTES.md` (design decisions and the
verification report of every stage), `README.md` (running, settings, deployment).
