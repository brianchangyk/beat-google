package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.model.WebPage;
import tw.edu.nccu.beatgoogle.rank.WordCounter;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class JobPageDetectorTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final QueryParser parser = new QueryParser(normalizer);
    private final JobPageDetector detector = new JobPageDetector(new WordCounter(normalizer), normalizer);
    private final Keyword zhTopic = new Keyword("職涯", 1.0, "職涯");
    private final Keyword enTopic = new Keyword("career", 1.0, "career");

    private static WebPage page(String url, String title, String body) {
        return new WebPage(url, url, 200, title, body, List.of(), null);
    }

    @Test
    void companyNameWithSuffixEnablesJobPriorityIgnoringTopic() {
        List<Keyword> withTopic = List.of(new Keyword("永豐金控", 1.0, "永豐金控"), zhTopic);
        assertThat(detector.isJobPriorityQuery(withTopic, zhTopic)).isTrue();
        assertThat(detector.isJobPriorityQuery(parser.parse("國泰金控"), null)).isTrue();
        assertThat(detector.isJobPriorityQuery(parser.parse("鴻海集團"), zhTopic)).isTrue();
    }

    @Test
    void singleKeywordWithoutSuffixOrJobWordDoesNotEnableJobPriority() {
        // A job title is not a company: on a career site almost every page would be tagged.
        assertThat(detector.isJobPriorityQuery(parser.parse("資料分析師"), zhTopic)).isFalse();
        // Limitation: a bare brand name needs a job word, e.g. "台積電 職缺".
        assertThat(detector.isJobPriorityQuery(parser.parse("台積電"), null)).isFalse();
        assertThat(detector.isJobPriorityQuery(List.of(new Keyword("google", 1.0, "Google"), enTopic), enTopic)).isFalse();
    }

    @Test
    void queryWithJobTermOrCorporateSuffixEnablesJobPriority() {
        assertThat(detector.isJobPriorityQuery(parser.parse("永豐金控 職缺"), zhTopic)).isTrue();
        assertThat(detector.isJobPriorityQuery(parser.parse("台積電 儲備幹部"), zhTopic)).isTrue();
        assertThat(detector.isJobPriorityQuery(parser.parse("SinoPac Holdings"), enTopic)).isTrue();
        assertThat(detector.isJobPriorityQuery(parser.parse("永豐 金控"), zhTopic)).isTrue();
    }

    @Test
    void nonCompanyNonJobMultiKeywordQueryDoesNotEnableJobPriority() {
        assertThat(detector.isJobPriorityQuery(parser.parse("台積電 法說會"), zhTopic)).isFalse();
        assertThat(detector.isJobPriorityQuery(parser.parse("永豐金控 面試"), zhTopic)).isFalse();
        assertThat(detector.isJobPriorityQuery(parser.parse("ai agent"), enTopic)).isFalse();
        assertThat(detector.isJobPriorityQuery(parser.parse("軟體工程師 面試"), zhTopic)).isFalse();
    }

    @Test
    void matchesExactCompanyAndSubsidiaryJobPages() {
        List<Keyword> keywords = List.of(new Keyword("永豐金控", 1.0, "永豐金控"), zhTopic);

        // exact company with job word in title
        WebPage parent = page("https://sinopac.example/ma", "永豐金控 2026 儲備幹部招募", "歡迎投遞履歷");
        assertThat(detector.matches(parent.url(), parent.title(), parent, false, keywords, zhTopic)).isTrue();

        // subsidiary (永豐銀行 / 永豐金證券 / 永豐商業銀行) with job word in title or URL
        WebPage bank = page("https://bank.example/recruit", "永豐銀行 人才招募", "查看最新工作機會");
        assertThat(detector.matches(bank.url(), bank.title(), bank, false, keywords, zhTopic)).isTrue();

        WebPage sec = page("https://sec.example/jobs/123", "永豐金證券－資訊工程師", "負責系統開發與維護");
        assertThat(detector.matches(sec.url(), sec.title(), sec, false, keywords, zhTopic)).isTrue();

        // subsidiary with job words only in body (>= 2 hits)
        WebPage bodyOnly = page("https://sinopac.example/role/99", "永豐商業銀行 數據分析師",
                "職缺說明：分析金融資料。應徵方式：請線上投遞履歷。");
        assertThat(detector.matches(bodyOnly.url(), bodyOnly.title(), bodyOnly, false, keywords, zhTopic)).isTrue();
    }

    @Test
    void rejectsNonJobPagesAndOtherCompanies() {
        List<Keyword> keywords = List.of(new Keyword("永豐金控", 1.0, "永豐金控"), zhTopic);

        // company page mentioning 招募 once in passing
        WebPage news = page("https://news.example/esg", "永豐金控 永續報告書", "本公司今年持續推動永續與人才招募計畫。");
        assertThat(detector.matches(news.url(), news.title(), news, false, keywords, zhTopic)).isFalse();

        // other company's job page
        WebPage other = page("https://cathay.example/careers", "國泰金控 職缺列表", "歡迎應徵儲備幹部與工程師職缺。");
        assertThat(detector.matches(other.url(), other.title(), other, false, keywords, zhTopic)).isFalse();
    }

    @Test
    void worksGenericallyForOtherChineseAndEnglishCompanies() {
        List<Keyword> fubon = List.of(new Keyword("富邦金控", 1.0, "富邦金控"), zhTopic);
        WebPage fubonBank = page("https://fubon.example/careers", "台北富邦銀行 職缺", "歡迎應徵");
        assertThat(detector.matches(fubonBank.url(), fubonBank.title(), fubonBank, false, fubon, zhTopic)).isTrue();

        List<Keyword> tsmc = List.of(new Keyword("台積電", 1.0, "台積電"), new Keyword("職缺", 1.0, "職缺"), zhTopic);
        WebPage tsmcJob = page("https://tsmc.example/job_openings", "台積電 工程師", "工作內容包含製程開發");
        assertThat(detector.matches(tsmcJob.url(), tsmcJob.title(), tsmcJob, false, tsmc, zhTopic)).isTrue();

        List<Keyword> sinopac = List.of(new Keyword("sinopac", 1.0, "SinoPac"), new Keyword("holdings", 1.0, "Holdings"), enTopic);
        WebPage bankSinopac = page("https://careers.sinopac.example/roles", "Bank SinoPac Opportunities", "Join our team");
        assertThat(detector.matches(bankSinopac.url(), bankSinopac.title(), bankSinopac, false, sinopac, enTopic)).isTrue();
    }

    @Test
    void matchesSimplifiedChineseAndPercentEncodedUrlsAndSnippets() {
        List<Keyword> keywords = List.of(new Keyword("永豐金控", 1.0, "永豐金控"), zhTopic);

        WebPage hans = page("https://hans.example/about", "永丰金控", "最新招聘职位与简历投递说明");
        assertThat(detector.matches(hans.url(), hans.title(), hans, false, keywords, zhTopic)).isTrue();

        WebPage encoded = page("https://sinopac.example/%E8%81%B7%E7%BC%BA/1", "永豐金控 金融科技", "產品開發");
        assertThat(detector.matches(encoded.url(), encoded.title(), encoded, false, keywords, zhTopic)).isTrue();

        // snippet fallback accepts a single job term in the snippet
        WebPage snippet = page("https://104.example/company/xyz", "永豐金控", "現正徵才中，歡迎查看最新資訊");
        assertThat(detector.matches(snippet.url(), snippet.title(), snippet, true, keywords, zhTopic)).isTrue();
    }

    @Test
    void detectsRecruitmentAnnouncementNewsPage() {
        List<Keyword> keywords = List.of(new Keyword("永豐金控", 1.0, "永豐金控"), zhTopic);
        WebPage news = page("https://sinopac.example/News/2022/2024.html",
                "永豐金控 SinoPac Holdings (2890)",
                "今年將招募二大類策略人才，儲備幹部(MA)以碩士(含)以上畢業為主；金融科技力的專業人才(PA)則鎖定國內、外學士。");
        assertThat(detector.matches(news.url(), news.title(), news, false, keywords, zhTopic)).isTrue();
    }

    @Test
    void doesNotStripGenericTwoCharPrefixes() {
        assertThat(detector.companyTerms(parser.parse("台灣金控"), zhTopic))
                .containsExactly("臺灣金控")
                .doesNotContain("臺灣", "台灣");
        assertThat(detector.companyTerms(parser.parse("第一金控"), zhTopic))
                .containsExactly("第一金控")
                .doesNotContain("第一");
        assertThat(detector.companyTerms(parser.parse("永豐金控"), zhTopic))
                .containsExactlyInAnyOrder("永豐金控", "永豐");
    }
}
