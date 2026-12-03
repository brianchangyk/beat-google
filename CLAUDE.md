# CLAUDE.md — BeatGoogle project

A staged mini search engine for the NCCU sophomore Data Structures & Algorithms course
project "Let's Beat Google!". It ranks web pages and sites by keyword appearances,
re-ranks real Google results, finds related keywords, runs as a Spring Boot web
service, and is finally compared against LLM chatbots.

**Course requirements (from the professor):** the backend is **Java + Spring Boot**, and
the core logic is built from **data structures and algorithms taught in the course**
(see `PLAN.md` §1 "DSA map"). Keep the code simple and readable for a sophomore course.

Read `PLAN.md` for specs and `TODO.md` for the task list before starting any work.

## Stack
- Java 17, Maven (use the wrapper `./mvnw`), Spring Boot 4.1 (Spring Web MVC, Thymeleaf)
- `jsoup` (HTTP fetching + HTML parsing, charset detection incl. Big5/GBK)
- `opencc4j` (Simplified → Traditional Chinese with Taiwan phrases: `ZhTwConverterUtil`); no word-splitting library (Stage 4 finds terms from the pages themselves)
- Jackson (JSON, comes with Spring Boot)
- JUnit 5 + AssertJ + Spring `MockMvc` (all in `spring-boot-starter-test`)
- No database: caches are plain files under `cache/` (gitignored)

## Layout
```
beat-google/
├── pom.xml, mvnw
├── src/main/java/tw/edu/nccu/beatgoogle/
│   ├── BeatGoogleApplication.java
│   ├── dsa/        # hand-written course structures: BoyerMooreMatcher, MergeSort, MinHeap
│   ├── model/      # Keyword, WebPage, WebNode, WebTree, RankedPage, RankedSite, SearchHit
│   ├── text/       # TextNormalizer (NFKC, case, Traditional Chinese), QueryParser
│   ├── fetch/      # PageFetcher interface, JsoupPageFetcher, CachedPageFetcher, RobotsRules
│   ├── rank/       # WordCounter, PageScorer, PageRanker (Stage 1), SiteCrawler, SiteRanker (Stage 2)
│   ├── search/     # SearchProvider, SerpApiProvider, FileSearchProvider, QueryBudget (Stage 3)
│   ├── expand/     # TermCounter, BackgroundCorpus, KeywordExpander (Stage 4)
│   └── web/        # REST controllers + Thymeleaf page controller (Stage 5)
├── src/main/resources/    # application.properties, templates/, static/, stopwords, background-terms.json
├── src/test/java/...      # JUnit tests, mirrors main packages
├── src/test/resources/fixtures/   # saved HTML (en, zh-Hant, zh-Hans, Big5) and search JSON
├── eval/                  # NOTES.md, queries, saved search results, LLM answers, results
├── PLAN.md, TODO.md, README.md
```

## Commands
```
./mvnw test                         # run all tests (offline)
./mvnw spring-boot:run              # start the app on http://localhost:8080
./mvnw package                      # build target/beat-google-*.jar
curl "http://localhost:8080/api/pages?keywords=ai%20agent&urls=https://example.com"
curl -G http://localhost:8080/api/search --data-urlencode "q=AI 代理"     # uses 1 SerpApi search unless cached
./mvnw spring-boot:run -Dspring-boot.run.arguments="--beatgoogle.search.provider=file"   # replay saved results, no quota
./mvnw spring-boot:run -Dspring-boot.run.arguments="--collect-eval --spring.main.web-application-type=none"
```

## Rules (follow these every time)
1. **One stage at a time, with a human gate after each.** Do not start Stage N+1 until the
   user has verified Stage N and told you to continue (see "Stage gate protocol").
   Tick boxes in `TODO.md` as tasks complete. **Never run `git commit`, `git tag` or
   `git push` unless the user explicitly asks.**
2. **Tests first.** For each class: write the JUnit test (and fixtures) first, then the
   code, then run `./mvnw test` and fix every failure before reporting.
3. **Course DSA are hand-written.** The structures in `PLAN.md` §1 (Boyer-Moore matching, merge
   sort, min-heap and top-k, the web tree and its traversals, best-first/BFS crawl) are implemented in
   the project, not replaced by library calls (`Collections.sort`, `PriorityQueue`,
   `String.indexOf` for keyword counting). Ordinary `ArrayList`, `HashMap`, `HashSet`,
   `ArrayDeque` from `java.util` are fine. Each hand-written structure has its own tests.
4. **Keep it simple.** Small classes, plain Java, no frameworks beyond the stack above.
   Prefer the smaller design and write the limitation in `eval/NOTES.md`. Follow SOLID:
   depend on interfaces (`PageFetcher`, `SearchProvider`) so tests can use fakes.
5. **Tests run offline.** Use files in `src/test/resources/fixtures/` and fake
   implementations; a local `com.sun.net.httpserver.HttpServer` is allowed for fetcher
   tests. Never call a real site or the real search API in a test.
6. **Be a polite crawler:** obey robots.txt, send a clear User-Agent, wait 0.25 s between
   requests to the same host, use timeouts, cap page size, depth and page count.
7. **Never scrape or browser-automate Google.** Search goes through `SearchProvider`:
   `SerpApiProvider` (real Google results; key in env var `SERPAPI_API_KEY`) and
   `FileSearchProvider` (tests, saved results). Free plan = 250 searches/month, so every
   search goes through the file cache and `QueryBudget` (PLAN §3.2). Do not fake results.
8. **Secrets** live in environment variables or `.env` (gitignored). Never commit keys.
9. **Failures are data, not crashes.** A dead URL becomes a result with `error` set and
   score 0, and the run continues.
10. **Chinese works everywhere.** Traditional Chinese, Simplified Chinese, English and
    mixed pages/queries all work (PLAN §2). Normalize pages and keywords the same way
    before matching. Never split Chinese text on spaces. Every stage has at least one
    Chinese test. All I/O is UTF-8.
11. **Javadoc** on public classes and methods (one or two lines is enough).
12. **Ask before** adding a dependency not listed above or changing a model in `model/`.
13. After each stage, add design decisions to `eval/NOTES.md` (one line each). It feeds
    the final report.

## Stage gate protocol
At the end of every stage:
1. All items in that stage's TODO phase are ticked, and `./mvnw test` passes.
2. Write a **"Stage N verification report"** in `eval/NOTES.md`: what was built, the exact
   commands to run (with an English and a Chinese example), the expected output, test
   results, known limitations, and open decisions for the user.
3. **Stop.** Do not commit, tag, push or start the next stage. Tell the user the stage is
   ready for verification.
4. The user tests it, commits and tags it (`stage-N`), then says when to continue. If they
   find a problem, fix it inside the current stage (add a regression test), update the
   report, and stop again.

## Definition of done (per task)
Test written first and passing (including a Chinese case wherever text is processed),
`TODO.md` ticked, and a one-line note in `eval/NOTES.md` if a design decision was made.
