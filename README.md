# beat-google

A staged mini search engine for the NCCU Data Structures & Algorithms course project
"Let's Beat Google!". It ranks web pages and whole sites by keyword appearances,
re-ranks real Google results (via SerpApi), finds related keywords, and runs as a
Spring Boot web application. The core logic is built from the course's data structures
(Boyer-Moore, merge sort, trees, BFS, hash maps, heaps).

Traditional Chinese, Simplified Chinese, English and mixed queries are supported.

> Status: **Stage 0 (setup)**. See `TODO.md` for progress and `PLAN.md` for the specs.

## Requirements
- Java 17+ (the Maven wrapper downloads Maven itself)

## Build, test, run
```bash
./mvnw test                 # all tests run offline
./mvnw spring-boot:run      # http://localhost:8080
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
