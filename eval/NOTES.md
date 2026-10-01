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
