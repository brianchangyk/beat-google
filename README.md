# beat-google

A staged mini search engine for the NCCU Data Structures & Algorithms course project
"Let's Beat Google!". It ranks web pages and whole sites by keyword appearances,
re-ranks real Google results (via SerpApi), finds related keywords, and runs as a
Spring Boot web application. The core logic is built from the course's data structures
(Boyer-Moore, merge sort, trees and traversals, best-first search with a heap, hash maps).

Traditional Chinese, Simplified Chinese, English and mixed queries are supported.

> Status: **Stage 2 (site ranking)**. See `TODO.md` for progress and `PLAN.md` for the specs.

## Requirements
- Java 17+ (the Maven wrapper downloads Maven itself)

## Build, test, run
```bash
./mvnw test                 # all tests run offline
./mvnw spring-boot:run      # http://localhost:8080
```

## Usage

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
slow the first time (0.5 s between pages of one site); it is cached afterwards.
```bash
# compare the two site score modes
curl -G http://localhost:8080/api/sites --data-urlencode "keywords=AI 代理" \
  --data-urlencode "urls=https://aws.amazon.com/tw/what-is/ai-agents/,https://www.ithome.com.tw/" \
  --data-urlencode "siteScore=sum"
```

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
