# 簡報的演算法在程式碼的哪裡

對照簡報（[DECK_OUTLINE.md](DECK_OUTLINE.md)）第 3–7 張投影片：每一步講到的演算法／資料結構，
對應到哪個檔案、哪幾行，附上關鍵程式碼片段。行號以 commit `d323ec0`（合併組員的職缺優先、主題不單獨計分兩個 commit 之後）加上 2026-12-21 的職缺排序修改（公司搜尋要有公司字尾、職缺組依 Google 順序）為準。

路徑都在 `src/main/java/tw/edu/nccu/beatgoogle/` 底下（下面簡寫為 `…/`）。

## 總表

| 投影片 | 演算法／資料結構 | 檔案:行 | 誰呼叫它 |
|---|---|---|---|
| 3 步驟 1 搜尋 | 加上主題關鍵字「職涯」 | `search/Topic.java:45-57` | `web/SearchController.java:118`、`web/SearchPageController.java:105` |
| 3 步驟 1 搜尋 | 搜尋結果檔案快取 | `search/SearchService.java:61-85` | `GoogleReranker.java:159` |
| 3 步驟 1 搜尋 | 額度控管（每月／每天） | `search/QueryBudget.java:53-67` | `SearchService.java:78` |
| 4 步驟 2 抓頁面 | 連結優先度 | `rank/LinkPriority.java:27-36` | `SiteCrawler.java:138` |
| 4 步驟 2 抓頁面 | Best-first 搜尋 | `rank/SiteCrawler.java:72-97` | `GoogleReranker.java:424`（只用使用者打的關鍵字，第 162 行） |
| 4 步驟 2 抓頁面 | Min-heap（手寫） | `dsa/MinHeap.java:28-88` | `SiteCrawler.java:102` |
| 4 步驟 2 抓頁面 | HashSet visited | `rank/SiteCrawler.java:103, 134-137` | |
| 5 步驟 3 計分 | 前序走訪（攤平） | `model/WebTree.java:73-84` | `GoogleReranker.java:213` |
| 5 步驟 3 計分 | 同一網址只列一次（HashMap） | `search/GoogleReranker.java:191-227` | |
| 5 步驟 3 計分 | Boyer-Moore（手寫） | `dsa/BoyerMooreMatcher.java:25-56` | `WordCounter.java:40` |
| 5 步驟 3 計分 | 數標題／內文次數 | `rank/WordCounter.java:30-71` | `TreeScorer.java:63` |
| 5 步驟 3 計分 | 分數 × 覆蓋率 | `rank/PageScorer.java:30-54`、`GoogleReranker.java:280-283` | |
| 5 步驟 3 計分 | 只有主題、沒有使用者的字 → 0 分 | `search/GoogleReranker.java:282-283, 311-322` | |
| 5 步驟 3 計分 | 公司職缺頁判斷（Boyer-Moore） | `search/JobPageDetector.java:72-125` | `GoogleReranker.java:284` |
| 6 步驟 4 排序 | Merge sort（手寫） | `dsa/MergeSort.java:18-49` | `GoogleReranker.java:290` |
| 6 步驟 4 排序 | 排序規則（職缺優先，再比分數，同分規則） | `search/GoogleReranker.java:67-74` | |
| 6 步驟 4 排序 | 同一網站最多 3 頁（職缺組、其他組各自算） | `search/GoogleReranker.java:328-377` | |
| 7 步驟 5 相關詞 | 候選詞計數（HashMap） | `expand/TermCounter.java:25-44`、`expand/KeywordExpander.java:66-76` | `GoogleReranker.java:178` |
| 7 步驟 5 相關詞 | TF-IDF | `expand/KeywordExpander.java:88`、`expand/BackgroundCorpus.java:119-124` | |
| 7 步驟 5 相關詞 | Min-heap Top-k（手寫） | `dsa/TopK.java:19-38` | `KeywordExpander.java:97` |
| 7 步驟 5 相關詞 | 權重 0.5 加回、再排一次 | `expand/KeywordExpander.java:106-112`、`GoogleReranker.java:186` | |

手寫的課程資料結構都在 `dsa/`，各有自己的測試：`src/test/java/tw/edu/nccu/beatgoogle/dsa/`
（`BoyerMooreMatcherTest`、`MergeSortTest`、`MinHeapTest`、`TopKTest`）。

---

## 投影片 3：步驟 1 搜尋 — 快取、額度控管

### 加上主題「職涯」
`…/search/Topic.java:45-57`：使用者打「資料分析師」，自動加上「職涯」（使用者已經打了就不加），
送給 Google 的查詢變成 `資料分析師 職涯`。

```java
List<Keyword> withTopic = new ArrayList<>(keywords);
withTopic.add(topic);
...
return new Applied(withTopic, typed.isEmpty() ? text : typed + " " + text, topic);
```

### 搜尋結果快取
`…/search/SearchService.java:61-85`：快取檔名 = 關鍵字的 SHA-256。檔案存在就直接回傳，
不經過額度；不存在才扣一次額度、呼叫 SerpApi、存檔。

```java
Path file = cacheDir.resolve(hash(provider.name() + "\n" + locale + "\n" + SearchKeys.keywordKey(keywords)) + ".json");
SavedSearch cached = read(file);
if (cached != null) {                       // 同一查詢第二次：不花額度
    return new SearchOutcome(...cached.hits(), true, ...);
}
...
budget.acquire(purpose);                    // 第 78 行：真的要付費才扣額度
ProviderResult result = provider.search(query, locale);
save(outcome, file);
```

### 額度控管
`…/search/QueryBudget.java:53-67`：每月和每天的用量存在 `cache/budget.json`。

```java
public synchronized void acquire(Purpose purpose) {
    int used = used();
    if (used >= limitFor(purpose)) { throw new SearchException(BUDGET, ...); }   // 每月上限
    if (remainingToday() <= 0)     { throw new SearchException(BUDGET, ...); }   // 每天上限
    save(new Usage(month(), used + 1, today(), usedToday() + 1));
}

private int limitFor(Purpose purpose) {                                          // 99-101
    return purpose == Purpose.DEMO ? monthlyLimit : monthlyLimit - demoReserve;
}
```

設定在 `src/main/resources/application.properties:52-67`：`monthly-limit=240`、`demo-reserve=60`、
`daily-limit=20`。

> 注意：簡報說「每月 250 次」，那是 SerpApi 免費方案的上限；程式實際設 **240**，留 10 次安全餘量
> （properties 第 51 行註解）。開發可用 240 − 60 = 180 次，demo 可用全部 240 次。被問到時可以這樣說明。

---

## 投影片 4：步驟 2 抓頁面 — Best-first、Min-heap、HashSet

### 連結優先度
`…/rank/LinkPriority.java:27-36`：`優先度 = Σ 權重 × (2 × 連結文字含關鍵字次數 + 網址含關鍵字次數)`。
網址先做 percent-decode（第 39-53 行），所以中文網址 `category[]=職涯觀點` 也比對得到。

只用**使用者打的**關鍵字算優先度，自動加上的主題「職涯」不算（`…/search/GoogleReranker.java:162`，
`typedKeywords` 在第 311-322 行）：

```java
List<Keyword> crawlKeywords = typedKeywords(keywords, topic);
Map<String, Entry> pages = collectPages(results, crawlAll(results, crawlKeywords, options, deadline));
```

```java
for (Keyword keyword : keywords) {
    int inText = counter.occurrences(link.text(), keyword.text());
    int inUrl = counter.occurrences(path, keyword.text());
    priority += keyword.weight() * (2 * inText + inUrl);
}
```

例：連結文字「數據分析師（Data Analyst）面試作品集準備 3 大原則，成為面試官眼中最亮眼的資料分析師！」
含「資料分析師」1 次、網址 `/articles/96` 0 次 → 1 × (2 × 1 + 0) = **2**。

### Best-first 搜尋
`…/rank/SiteCrawler.java`。heap 的比較規則（第 50-52 行）：優先度高的先出來；同分時 `order`
小的（先找到的）先出來。

```java
private static final Comparator<Candidate> MOST_PROMISING_FIRST = Comparator
        .comparingDouble(Candidate::priority).reversed()
        .thenComparingLong(Candidate::order);
```

主迴圈（第 83-95 行）：每次從 heap 取出最有希望的連結，抓它，掛到樹上，再把它的連結放進 heap。

```java
int fetched = 1;
while (!crawl.frontier.isEmpty() && fetched < maxPages) {
    Candidate next = crawl.frontier.poll(); // the most promising link
    WebPage page = fetcher.fetch(next.url(), options);
    fetched++;
    ...
    WebNode child = new WebNode(page, next.parent().getDepth() + 1);
    next.parent().addChild(child);
    crawl.queueLinks(child);
}
```

「取 3 個子頁就停」：`…/search/GoogleReranker.java:120` 建立爬蟲時，深度 1、最多 `subPages + 1`
= 4 頁（Google 結果本身 + 3 個子頁）；`subPages=3` 在 `application.properties:62`。

```java
this.crawler = new SiteCrawler(fetcher, linkPriority, 1, subPages + 1);
```

### HashSet visited
`…/rank/SiteCrawler.java:103` 宣告，`128-140` 使用：放進 heap 之前就標記 visited，
所以同一網址只會排隊一次，循環連結不會繞圈；第一個連到它的頁面成為它的父節點，圖就變成樹。

```java
final MinHeap<Candidate> frontier = new MinHeap<>(MOST_PROMISING_FIRST);   // 102
final Set<String> visited = new HashSet<>();                               // 103
...
if (url == null || visited.contains(url) || !siteHosts.contains(siteHost(url)) || !isHtml(url)) {
    continue;
}
visited.add(url); // queued once, under the first page that links to it
frontier.add(new Candidate(url, node, linkPriority.of(link, keywords), order++));
```

### Min-heap（手寫）
`…/dsa/MinHeap.java`：用 `ArrayList` 存，節點 `i` 的子節點在 `2i+1`、`2i+2`。
`add` 放到最後再往上換（up-heap），`poll` 把最後一個搬到頂端再往下換（down-heap），都是 O(log n)。

```java
public void add(T element) {                 // 28-31
    heap.add(element);
    upHeap(heap.size() - 1);
}

public T poll() {                            // 34-42
    T top = peek();
    T last = heap.remove(heap.size() - 1);
    if (!heap.isEmpty()) {
        heap.set(0, last);
        downHeap(0);
    }
    return top;
}

private void upHeap(int i) {                 // 60-69
    while (i > 0) {
        int parent = (i - 1) / 2;
        if (comparator.compare(heap.get(i), heap.get(parent)) >= 0) return;
        swap(i, parent);
        i = parent;
    }
}
```

爬蟲用「優先度反向」的比較器，所以這個 min-heap 實際上每次取出優先度**最高**的連結。

---

## 投影片 5：步驟 3 計分 — 前序走訪、Boyer-Moore

### 前序走訪（攤平）
`…/model/WebTree.java:73-84`：先放自己，再遞迴放每個子節點。

```java
private static void preOrder(WebNode node, List<WebNode> out) {
    out.add(node);
    for (WebNode child : node.getChildren()) {
        preOrder(child, out);
    }
}
```

`…/search/GoogleReranker.java:191-227` 把 8 棵樹攤平成一張清單。用 `LinkedHashMap`（以正規化後的網址當 key）
保證同一網址只列一次；分兩輪，先放 Google 的結果，再放子頁，所以某個 Google 結果剛好也是別人的子頁時，
它保留 Google 名次。

```java
for (WebNode node : trees.get(result.getKey()).preOrder()) {     // 213
    String url = UrlNormalizer.normalize(node.getPage().url());
    if (node.getDepth() == 0 || url == null || unusable(node.getPage()) != null) continue;
    Entry entry = pages.computeIfAbsent(url, Entry::new);         // 已存在就沿用，不重複
    entry.foundVia.add(via);
    ...
}
```

### Boyer-Moore（手寫）
`…/dsa/BoyerMooreMatcher.java`。最後出現位置表用 `HashMap<Character, Integer>`（第 22 行），
因為中文字太多，課本用陣列（以字元碼當索引）的做法放不下。

建表（第 31-33 行）：同一個字後面的位置會蓋掉前面的。

```java
for (int k = 0; k < pattern.length(); k++) {
    lastOccurrence.put(pattern.charAt(k), k); // later positions overwrite earlier ones
}
```

比對（第 37-56 行）：從關鍵字最後一字往前比；不同時依 `last` 跳。

```java
int i = from + m - 1; // index into text
int k = m - 1;        // index into pattern
while (i < n) {
    if (text.charAt(i) == pattern.charAt(k)) {
        if (k == 0) return i; // whole pattern matched
        i--; k--;
    } else {
        int last = lastOccurrence.getOrDefault(text.charAt(i), -1);
        i += m - Math.min(k, 1 + last); // jump
        k = m - 1;
    }
}
return -1;
```

對照投影片的例子（關鍵字「資料分析師」，m = 5）：第 ① 次比到「據」≠「料」時 k = 1，「據」不在表中
（last = −1），`i += 5 − min(1, 0) = 5`——對齊位置從 0 移到 2，就是投影片上的「跳 2 格」。

### 數標題、內文次數
`…/rank/WordCounter.java:30-44`：標題和內文先正規化（NFKC、大小寫、繁體），每個關鍵字建一個
`BoyerMooreMatcher`，分別數標題和內文。

```java
BoyerMooreMatcher matcher = new BoyerMooreMatcher(pattern);
counts.put(keyword.display(), new KeywordCount(countIn(title, matcher), countIn(body, matcher)));
```

`countIn`（第 53-71 行）重複呼叫 `indexOf`，從上一個符合的結尾繼續找；英文關鍵字另外檢查前後不是字母
（`ai` 不算在 `said` 裡），中文不檢查。

### 分數 × 覆蓋率
`…/rank/PageScorer.java:30-37`：`Σ 權重 × (3 × 標題次數 + 內文次數)`（`title-bonus=3`，
`application.properties:22`）。

```java
score += keyword.weight() * (titleBonus * count.title() + count.body());
```

`…/rank/PageScorer.java:44-54`：覆蓋率 = 有出現的關鍵字權重 ÷ 全部權重。

```java
total += keyword.weight();
if (counts.getOrDefault(keyword.display(), KeywordCount.ZERO).total() > 0) {
    found += keyword.weight();
}
...
return total == 0 ? 0 : found / total;
```

`…/search/GoogleReranker.java:279-284` 把兩者相乘；但如果頁面上一個使用者打的字都沒有（只有主題「職涯」），分數直接是 0：

```java
PageScore page = scorer.scorePage(e.page, scoring);
double coverage = PageScorer.coverage(page.counts(), keywords);
double typedCoverage = PageScorer.coverage(page.counts(), typed);   // 不含主題
double score = typedCoverage == 0 ? 0.0 : page.ownScore() * coverage;
boolean jobMatch = jobDetector.matches(e.url, e.title, e.page, e.fetchError != null, keywords, topic);
```

例：面試作品集文章 = 資料分析師 (3 × 1 + 11) + 職涯 (3 × 1 + 7) = 24，覆蓋率 1 → **24**。
Threads 貼文（Google #5）只有職涯 (3 × 1 + 2 = 5)、沒有資料分析師 → 以前 5 × ½ = 2.5，現在 **0**。

### 公司職缺頁判斷
`…/search/JobPageDetector.java`。兩個條件都成立才算職缺頁（`jobMatch`）：

1. `isJobPriorityQuery`（第 72-88 行，字尾判斷在第 90-99 行）：一個公司名稱帶公司字尾（`永豐金控`、`國泰金控`、
   `永豐 金控`、`SinoPac Holdings`），或任何關鍵字含職缺詞（`永豐金控 職缺`、`台積電 職缺`）。
   只打一個沒有字尾的詞（`資料分析師`、`台積電`）**不算**，否則職涯網站上幾乎每一頁都會被標成職缺頁。
2. `matches`（第 106-125 行）：頁面的標題、網址或內文提到該公司或集團名（`永豐金控` 去掉字尾得到 `永豐`），
   而且標題或網址有職缺詞（職缺、招募、履歷、careers、jobs…），或內文有 3 個以上不同的職缺詞
   （只讀得到 Google 摘要時 1 個就夠）。

比對都用 `WordCounter`（Boyer-Moore）。

---

## 投影片 6：步驟 4 排序 — Merge sort

### Merge sort（手寫）
`…/dsa/MergeSort.java:18-49`：拆兩半、遞迴排好、合併。合併時同分取左邊（`<= 0`），所以是穩定排序。

```java
public static <T> List<T> sort(List<T> list, Comparator<? super T> comparator) {
    if (list.size() <= 1) return new ArrayList<>(list);
    int middle = list.size() / 2;
    List<T> left = sort(list.subList(0, middle), comparator);
    List<T> right = sort(list.subList(middle, list.size()), comparator);
    return merge(left, right, comparator);
}

// merge, 34-41
while (i < left.size() && j < right.size()) {
    // "<= 0" takes from the left half on ties, which keeps the sort stable
    if (comparator.compare(left.get(i), right.get(j)) <= 0) {
        merged.add(left.get(i++));
    } else {
        merged.add(right.get(j++));
    }
}
```

呼叫處 `…/search/GoogleReranker.java:290`：

```java
List<RerankedResult> sorted = limitPerSiteByTier(MergeSort.sort(unsorted, ORDER));
```

### 排序規則
`…/search/GoogleReranker.java:67-74`：公司職缺頁（`jobMatch`）先排，不管分數；職缺組裡 Google 的結果照 Google 名次排在前面
（`googleOrderInJobGroup`，第 301-308 行），子頁再依分數；非職缺頁依分數，同分時 Google 的結果在子頁前面，再依 Google 名次。

```java
private static final Comparator<RerankedResult> ORDER = Comparator
        .comparing(RerankedResult::jobMatch, Comparator.reverseOrder())     // company job pages first
        .thenComparingInt(GoogleReranker::googleOrderInJobGroup)            // there: Google's results in its order
        .thenComparing(Comparator.comparingDouble(RerankedResult::score).reversed())
        .thenComparing(r -> r.googleRank() == null)                         // Google results first
        .thenComparingInt(r -> r.googleRank() == null ? Integer.MAX_VALUE : r.googleRank())
        .thenComparingInt(r -> r.extraRank() == null ? Integer.MAX_VALUE : r.extraRank())
        .thenComparing(RerankedResult::url);
```

例：104 職缺（Google #2）和 104 AI 職涯平台（子頁）都是 20 分 → `googleRank() == null` 為 false
的排前面，所以職缺列表第 3、AI 平台第 4。

### 同一網站最多 3 頁
`…/search/GoogleReranker.java:328-343`（`limitPerSiteByTier`）先把清單分成職缺組和其他組，各自套用下面的規則，
再把職缺組接在前面，所以職缺頁一定在所有非職缺頁之前。

`…/search/GoogleReranker.java:352-377`（`limitPerSite`）：依網站分組；每個網站先保留它的 Google 結果，再依分數補到 3 頁；
其餘頁面不刪除，而是移到所有網站的頁面之後（仍依分數排）。

```java
for (List<RerankedResult> pagesOfSite : bySite.values()) {
    pagesOfSite.stream().filter(GoogleReranker::isSearchResult).findFirst().ifPresent(keep::add);
    for (RerankedResult result : pagesOfSite) {
        if (keep.stream().filter(k -> site(k.url()).equals(site(result.url()))).count() >= maxPerSite) break;
        keep.add(result);
    }
}
...
first.addAll(later);
```

`max-per-site=3` 在 `application.properties:65`。

---

## 投影片 7：步驟 5 相關詞 — HashMap、TF-IDF、Min-heap Top-k

### 選前 5 頁（每個網站一頁）
`…/search/GoogleReranker.java:171-178`：用 `HashSet` 記已選過的網站，避免同一網站的選單重複被當成「好幾頁」。

```java
for (RerankedResult r : before) {
    if (topPages.size() < EXPANSION_PAGES && r.fetchError() == null && sites.add(site(r.url()))) {
        topPages.add(pages.get(UrlNormalizer.normalize(r.url())).page);
    }
}
List<RelatedTerm> related = expander.expandPages(topPages, keywords, RELATED_TERMS);
```

### 候選詞計數（HashMap）
`…/expand/TermCounter.java:25-44`：每段連續的中文字，切出所有 2–6 字的子字串，用 `HashMap` 數次數
（英文是 3 個字母以上的單字）。不需要斷詞字典。

```java
Matcher run = CHINESE_RUN.matcher(text);
while (run.find()) {
    String chars = run.group();
    for (int n = MIN_CHINESE; n <= MAX_CHINESE; n++) {
        for (int i = 0; i + n <= chars.length(); i++) {
            counts.merge(chars.substring(i, i + n), 1, Integer::sum);
        }
    }
}
```

`…/expand/KeywordExpander.java:66-76`：兩個 `HashMap` 分別累計「出現在幾頁」和「總共幾次」。
先把使用者的關鍵字從文字裡挖掉（`withoutKeywords`，第 118-128 行），所以候選詞不會包含「資料分析師」本身。

```java
Map<String, Integer> pages = new HashMap<>();
Map<String, Integer> counts = new HashMap<>();
for (String text : pageTexts) {
    Map<String, Integer> pageCounts = TermCounter.count(withoutKeywords(text, keywordTexts));
    pageCounts.forEach((term, n) -> {
        pages.merge(term, 1, Integer::sum);
        counts.merge(term, n, Integer::sum);
    });
}
```

接著第 77-84 行過濾：至少 2 頁、至少 3 次、不是停用詞、不以「的了是…」開頭或結尾，並去掉片段
（`removeFragments`，第 157-170 行：「台積」幾乎都出現在「台積電」裡就刪掉「台積」）。

### TF-IDF
`…/expand/KeywordExpander.java:88`：`出現頁數 × ln(1 + 次數) × 稀有度`。

```java
double score = pages.get(term) * Math.log(1 + counts.get(term)) * background.idf(term);
```

稀有度在 `…/expand/BackgroundCorpus.java:119-124`：`ln(N ÷ (1 + 背景中含它的頁數))`，N = 433。
背景表是 `src/main/resources/background-terms.json`。

```java
public double idf(String term) {
    if (pages == 0) return 1.0;
    return Math.max(0.0, Math.log((double) pages / (1 + pagesContaining(term))));
}
```

例：數據分析師 = 3 × ln(1 + 94) × ln(433 ÷ 1) = 3 × 4.55 × 6.07 = **82.9**。

### Min-heap Top-k（手寫）
`…/dsa/TopK.java:19-38`：heap 只放 k 個，堆頂是目前第 k 名；新的項目比堆頂大才換進來。O(n log k)。

```java
MinHeap<T> heap = new MinHeap<>(order);
for (T item : items) {
    if (heap.size() < k) {
        heap.add(item);
    } else if (order.compare(item, heap.peek()) > 0) {
        heap.poll();     // drop the smallest of the current top k
        heap.add(item);
    }
}
```

呼叫處 `…/expand/KeywordExpander.java:97-101`：

```java
for (RelatedTerm candidate : TopK.largest(scored, 3 * k, better)) {
    if (best.size() < k && best.stream().noneMatch(t -> overlaps(t.term(), candidate.term()))) {
        best.add(candidate);
    }
}
```

> 跟投影片的細微差別：簡報說「heap 只放 5 個」。程式實際上 heap 放 **3 × 5 = 15** 個，再依序挑出
> 互不重疊的前 5 個（示意：若「數據分析」和「數據分析師」都入選，只留分數高的那個）。演算法一樣是 Top-k，只是 k = 15。
> 被問到時可以這樣補充。

### 權重 0.5 加回、再排一次
`…/expand/KeywordExpander.java:106-112`：相關詞以權重 0.5（`RELATED_WEIGHT`，第 43 行）加在原關鍵字後面。

```java
List<Keyword> all = new ArrayList<>(keywords);
for (RelatedTerm term : related) {
    all.add(new Keyword(term.term(), RELATED_WEIGHT, term.term()));
}
```

`…/search/GoogleReranker.java:186`：用新的關鍵字清單重新計分、再 merge sort 一次。覆蓋率仍然只看使用者打的
關鍵字（`rank` 的第三個參數 `keywords`，第 280 行），所以相關詞只能加分，不會讓缺少原關鍵字的頁面變成覆蓋率 1。

```java
List<RerankedResult> after = rank(pages, KeywordExpander.withRelated(keywords, related), keywords, rankBefore, topic);
```

例：Yourator 文章（Google #1）= 19 + 0.5 × (數據分析師 49 + analyst 18 + 新鮮人 2 + 履歷 30 + 面試 8) = 19 + 53.5 = **72.5**。

---

## 附錄：程式裡有、簡報已拿掉的演算法

| 演算法 | 檔案:行 | 用途 |
|---|---|---|
| 後序走訪 | `…/model/WebTree.java:41-56`、`87-98` | Stage 2 網站排名（`/api/sites`）：子節點先算完，父節點 = 自己 + 子節點總分 |
| 網站分數 SUM / BEST | `…/model/WebTree.java:66-70` | 同上 |

簡報第 2 張以後拿掉了 Stage 2 網站排名，因為 demo 的搜尋是一頁一頁排，不用網站分數（見 DECK_OUTLINE.md「已移除的投影片」）。
