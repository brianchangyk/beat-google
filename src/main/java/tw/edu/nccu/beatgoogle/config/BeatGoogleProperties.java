package tw.edu.nccu.beatgoogle.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings from {@code application.properties} (prefix {@code beatgoogle}).
 *
 * @param cacheDir folder for cached pages, search results and the search budget
 * @param score    scoring settings
 * @param crawl    fetching and crawling settings
 * @param search   search engine settings
 * @param web      web settings
 * @param topic    the site's topic, added to every search
 */
@ConfigurationProperties("beatgoogle")
public record BeatGoogleProperties(String cacheDir, Score score, Crawl crawl, Search search, Web web,
        Topic topic) {

    /**
     * @param titleBonus       how much more a title appearance counts than a body appearance
     * @param siteMode         how page scores are combined into a site score (BEST or SUM)
     * @param otherPagesWeight in BEST mode, the share of the other pages' scores that is added
     */
    public record Score(double titleBonus, tw.edu.nccu.beatgoogle.model.SiteScoreMode siteMode,
            double otherPagesWeight) {
    }

    /**
     * @param userAgent     User-Agent header sent with every request
     * @param timeoutMillis connect + read timeout
     * @param maxBytes      largest page body that is read
     * @param delayMillis   pause between two requests to the same host
     * @param respectRobots whether robots.txt is obeyed
     * @param maxDepth      deepest level crawled below a site's start page
     * @param maxPages      most pages crawled per site
     */
    public record Crawl(String userAgent, int timeoutMillis, int maxBytes, long delayMillis,
            boolean respectRobots, int maxDepth, int maxPages) {
    }

    /**
     * @param apiKey       SerpApi key (from the {@code SERPAPI_API_KEY} environment variable)
     * @param results      results per search (10 = one API call)
     * @param monthlyLimit most paid searches per month
     * @param demoReserve  searches kept for the live demo (only the web page may use them)
     * @param provider     {@code serpapi} (real Google) or {@code file} (replay saved results)
     * @param serpapiUrl   SerpApi endpoint
     * @param savedDir     folder of saved results (evaluation queries; the {@code file} provider)
     * @param subPages     same-site pages added below each Google result when re-ranking
     * @param maxPerSite   pages of one site allowed before other sites' pages (0 = no limit)
     * @param dailyLimit   most paid searches per day for the whole site (0 = no daily limit)
     * @param timeLimitSeconds how long one search may take; pages not loaded by then are scored
     *                     from Google's snippet
     * @param seedDir      saved searches used before paying (empty = none)
     */
    public record Search(String apiKey, int results, int monthlyLimit, int demoReserve, String provider,
            String serpapiUrl, String savedDir, int subPages, int maxPerSite, int dailyLimit,
            int timeLimitSeconds, String seedDir) {
    }

    /**
     * @param urlApisEnabled whether {@code /api/pages} and {@code /api/sites} exist. They download any
     *                       address they are given, so the online version turns them off.
     */
    public record Web(boolean urlApisEnabled) {
    }

    /**
     * @param zh     topic keyword for Chinese and mixed queries (empty = none)
     * @param en     topic keyword for English-only queries (empty = none)
     * @param weight the topic's weight in scoring (typed keywords have 1.0)
     */
    public record Topic(String zh, String en, double weight) {
    }
}
