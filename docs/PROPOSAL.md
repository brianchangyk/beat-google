# BeatGoogle 專題提案

> 資料結構與演算法 期末專題「Let's Beat Google!」 · 提案截止：2026/11/5
> 組員：張彥寬、王聖崴、楊惠姍、周哲永、陳怡意 · 主題：職涯（英文查詢：career）

---

## 1. 簡介：主題與動機

**主題：** BeatGoogle 是一個以 **職涯** 為主題的小型搜尋引擎。每次搜尋都會自動加上主題詞「職涯」（純英文查詢加「career」），先取得 Google 的前幾名結果，再依「關鍵字在網頁及其子網頁中出現的次數」重新排序。

**動機：**
- **Google 的排名是黑盒子。** 我們想做一個每個分數都能被解釋的排名方式。
- **Google 常常漏掉網站裡最好的那一頁。** 例如教授的個人介紹頁。從每個結果往下爬幾個連結，就有機會找到它。
- **台灣使用者常混用繁體、簡體與英文。** 我們希望用同一套比對規則，讓 机器学习、機器學習 和台灣用語都被視為同一個關鍵字；第 6 階段會實際測試這樣做是否比 Google 與 LLM 更好。

**目標：** 在 20 個固定的測試查詢（中文、英文、混合）上贏過 Google 的排序，最後再與 ChatGPT、Gemini、DeepSeek 比較。

---

## 2. 搜尋技巧：評分公式

**文字正規化（網頁與關鍵字用同一套規則）**
- 全形轉半形（ＡＩ → AI）、英文轉小寫
- 簡體轉台灣繁體，含台灣用語：机器学习 → 機器學習、人工智能 → 人工智慧、软件 → 軟體
- 中文關鍵字每次出現都算（中文詞之間沒有空格）；英文關鍵字只算完整單字（`ai` 不算在 `said` 裡，但算在 `AI代理` 裡）

**主題關鍵字（職涯）**
- 每次搜尋都自動加上主題關鍵字：中文與混合查詢加「職涯」，純英文查詢加「career」（可在設定中修改）。
- 主題關鍵字會送給 Google，也和使用者的關鍵字一樣計分、計入涵蓋率，所以結果都會圍繞職涯主題。
- 使用者已經輸入（例如「职涯」或「職涯規劃」）就不重複加上；英文只比對完整單字（`career fair` 不再加，`careers` 仍會加上 `career`）。
- 例子：輸入「軟體工程師」→ Google 收到「軟體工程師 職涯」；輸入 `resume tips` → Google 收到 `resume tips career`。
- 主題詞不算在 5 個關鍵字的上限內。

**網頁分數**

```
score = Σ weight_k × (3 × 標題出現次數_k + 內文出現次數_k)
```
- 關鍵字出現在標題，比出現在內文重要 3 倍。

**關鍵字涵蓋率**

```
最終分數 = score × 涵蓋率（網頁包含的關鍵字比例，依權重計算）
```
- 只包含一半關鍵字的網頁，分數只算一半。

**網站分數**

```
網站分數 = 最佳網頁分數 + 0.1 × （其他網頁分數總和）
```
- 一個非常好的網頁勝過很多普通的網頁；其他網頁只用來打破平手。

**爬蟲優先順序**

```
priority = Σ weight × (2 × 連結文字中的關鍵字數 + 網址路徑中的關鍵字數)
```
- 最有希望的連結先抓；分數相同時依發現順序（等同 BFS）。

**結果多樣性**
- 同一個網站在前面最多出現 2 個網頁。

**相關詞（TF-IDF）**

```
相關詞分數 = 出現的網頁數 × ln(1 + 次數) × ln(N / (1 + 背景網頁數))
```
- 從前 5 名網頁中找出相關詞，以權重 0.5 加入重新評分。
- 涵蓋率只計算使用者輸入的關鍵字，所以相關詞永遠不會蓋過使用者自己的關鍵字。

---

## 3. 系統設計：類別圖

**課程資料結構（全部自己實作，不使用函式庫）**

| 課程主題 | 類別 | 用途 |
|---|---|---|
| 字串比對：Boyer-Moore | `BoyerMooreMatcher` | 計算關鍵字出現次數 |
| 排序：合併排序（穩定） | `MergeSort` | 排名網頁與網站 |
| 堆積 / 優先佇列 | `MinHeap`、`TopK` | 爬蟲的待抓清單、前 k 個相關詞 |
| 樹與走訪（後序、前序） | `WebTree`、`WebNode` | 後序計算網站分數、前序印出網站樹 |
| 圖的搜尋：最佳優先 / BFS | `SiteCrawler` | 爬網站並建立網站樹 |
| 雜湊表 | `HashMap`、`HashSet` | 已拜訪網址、關鍵字次數、詞頻 |

**圖 1：系統架構**

```mermaid
flowchart TD
    User["使用者<br/>網頁 / REST API"] --> Web["web<br/>Controller"]
    Web --> Topic["Topic<br/>加上主題詞 職涯 / career"]
    Topic --> Search["search<br/>GoogleReranker、SearchService"]
    Search --> SerpApi[("SerpApi<br/>Google 搜尋結果")]
    Search --> Rank["rank<br/>SiteCrawler、PageScorer"]
    Search --> Expand["expand<br/>KeywordExpander"]
    Rank --> Fetch["fetch<br/>PageFetcher"]
    Fetch --> Sites[("網頁")]
    Rank --> DSA["dsa（自己實作）<br/>Boyer-Moore、MergeSort、MinHeap"]
    Expand --> DSA
```

**圖 2a：類別圖：主要類別**

```mermaid
classDiagram
    direction TB
    class Topic {
        -職涯 / career
        +apply(keywords, query) 加上主題
    }
    class GoogleReranker {
        +rerank(keywords) 排名結果
    }
    class SearchProvider {
        <<interface>>
        +search(query) List~SearchHit~
    }
    class SiteCrawler {
        +crawl(url, keywords) WebTree
    }
    class PageScorer {
        +score(page, keywords) double
    }
    class KeywordExpander {
        +relatedTerms(pages) 相關詞
    }
    class PageFetcher {
        <<interface>>
        +fetch(url) WebPage
    }
    class WebTree {
        +computeScores() 後序
        +print() 前序
    }
    class WebNode {
        ownScore
        children
    }
    Topic ..> GoogleReranker : 主題關鍵字
    GoogleReranker --> SearchProvider
    GoogleReranker --> SiteCrawler
    GoogleReranker --> PageScorer
    GoogleReranker --> KeywordExpander
    SiteCrawler --> PageFetcher
    SiteCrawler ..> WebTree : 建立
    WebTree *-- WebNode
    WebNode *-- WebNode : children
```

**圖 2b：類別圖：介面實作與課程資料結構（dsa 為自己實作）**

```mermaid
classDiagram
    direction LR
    class SearchProvider {
        <<interface>>
    }
    class PageFetcher {
        <<interface>>
    }
    SearchProvider <|.. SerpApiProvider
    SearchProvider <|.. FileSearchProvider
    PageFetcher <|.. JsoupPageFetcher
    PageFetcher <|.. CachedPageFetcher

    class MergeSort {
        <<dsa>>
    }
    class MinHeap {
        <<dsa>>
    }
    class TopK {
        <<dsa>>
    }
    class BoyerMooreMatcher {
        <<dsa>>
    }
    GoogleReranker ..> MergeSort : 排序
    SiteCrawler ..> MinHeap : 待抓清單
    PageScorer ..> BoyerMooreMatcher : 計數
    KeywordExpander ..> TopK : 前 k 個
    TopK --> MinHeap
```

- **SOLID：** 程式依賴介面 `PageFetcher` 與 `SearchProvider`，測試時可換成假的實作，不需要連網。
- `CachedPageFetcher` 包住任何 `PageFetcher`（裝飾者模式），第二次執行不再重新下載。

**圖 3：一次搜尋的流程**

```mermaid
sequenceDiagram
    actor U as 使用者
    participant T as Topic
    participant R as GoogleReranker
    participant S as SearchService
    participant W as SiteCrawler
    participant E as KeywordExpander

    U->>T: 查詢「軟體工程師」
    T->>R: 「軟體工程師 職涯」（加上主題詞）
    R->>S: 搜尋（先查快取，再用 SerpApi）
    S-->>R: Google 前幾名結果
    loop 每個 Google 結果
        R->>W: 爬 5 個最有希望的子網頁
        W-->>R: 網站樹
    end
    R->>R: 評分 × 涵蓋率、合併排序、每站最多 2 頁
    opt 使用相關詞
        R->>E: 從前 5 名網頁找相關詞
        E-->>R: 相關詞（TF-IDF、TopK）
        R->>R: 重新評分與排序
    end
    R-->>U: 新排名（附 Google 原排名與變化）
```

---

## 4. 時程

| 階段 | 內容 | 成績 | 時間 | 狀態 |
|---|---|---|---|---|
| 1 | 網頁排名（Boyer-Moore、合併排序） | 30% | 9 月底 – 10/1 | 完成 |
| 2 | 網站排名（網站樹、最佳優先爬蟲） | 50% | 10/1 | 完成 |
| 3 | 重新排序 Google 結果（SerpApi） | 70% | 10/1 | 完成 |
| 4 | 相關詞（TF-IDF、TopK） | 80% | 10/1 | 完成 |
| 5 | 網頁介面、REST / Swagger、部署到 Render | 90% | 10/1 – 11 月初 | 完成；部署網址待最後確認 |
| 6 | 與 LLM 比較（precision@5、虛構網址比例） | 100% | 11 月 – 12 月 | 規劃中 |

**每個階段的做法：**
- 先寫測試（JUnit，含中文測試案例），再寫程式，全部測試通過才算完成。
- 每個階段結束時人工檢查真實網頁（至少一個中文案例），確認後才進入下一階段。

---

## 5. 挑戰：需要自學的技術

- **中文文字處理：** 中文詞之間沒有空格、Big5 / GBK 等編碼、簡繁與兩岸用語差異。斷詞函式庫（jieba）在台灣用語上效果不好，所以相關詞改從網頁本身找出。
- **有禮貌的爬蟲：** 遵守 robots.txt、限制請求速度、處理擋爬蟲的網站，以及只能用 JavaScript 顯示內容的網頁。
- **合法取得 Google 結果：** 不能直接爬 Google。SerpApi 免費方案每月只有 250 次搜尋，所以每次搜尋都要快取並控管額度。
- **Spring Boot、REST API 與部署（Docker、Render）：** 課堂上沒有教。
- **公平地與 LLM 比較：** 人工標註哪些結果相關，並偵測 LLM 自己編造的網址。

**已知限制：**
- 關鍵字也會比對到較長的詞裡：`大學` 也算在 `大學生` 中。
- 沒有處理英文複數：`agent` 不等於 `agents`。
- 簡繁轉換偶爾出錯：姓氏「郁」在比對時會變成「鬱」，因為「郁」也是「鬱」的簡體字。
- 只用一個主題詞：談職涯但沒寫出「職涯」兩字的網頁（例如只寫求職、轉職），或英文頁面只寫 job 沒寫 career，分數會減半。
