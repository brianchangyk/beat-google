package tw.edu.nccu.beatgoogle.model;

/** How the page scores of a site tree are combined into one site score. */
public enum SiteScoreMode {
    /** All pages added up: sites with many on-topic pages win. */
    SUM,
    /** The best page, plus a small share of the other pages: one excellent page wins. */
    BEST
}
