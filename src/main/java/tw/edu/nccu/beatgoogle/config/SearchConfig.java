package tw.edu.nccu.beatgoogle.config;

import java.nio.file.Path;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tw.edu.nccu.beatgoogle.expand.BackgroundCorpus;
import tw.edu.nccu.beatgoogle.expand.KeywordExpander;
import tw.edu.nccu.beatgoogle.fetch.PageFetcher;
import tw.edu.nccu.beatgoogle.rank.LinkPriority;
import tw.edu.nccu.beatgoogle.rank.TreeScorer;
import tw.edu.nccu.beatgoogle.search.EvalCollector;
import tw.edu.nccu.beatgoogle.search.FileSearchProvider;
import tw.edu.nccu.beatgoogle.search.GoogleReranker;
import tw.edu.nccu.beatgoogle.search.JobPageDetector;
import tw.edu.nccu.beatgoogle.search.QueryBudget;
import tw.edu.nccu.beatgoogle.search.SearchProvider;
import tw.edu.nccu.beatgoogle.search.SearchService;
import tw.edu.nccu.beatgoogle.search.SerpApiProvider;
import tw.edu.nccu.beatgoogle.search.Topic;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/** Wires the search: provider (SerpApi or saved files), budget, cache and re-ranker. */
@Configuration
public class SearchConfig {

    @Bean
    SearchProvider searchProvider(BeatGoogleProperties properties, QueryParser parser) {
        BeatGoogleProperties.Search search = properties.search();
        if ("file".equalsIgnoreCase(search.provider())) {
            return new FileSearchProvider(Path.of(search.savedDir()), parser);
        }
        return new SerpApiProvider(search.apiKey(), search.serpapiUrl());
    }

    @Bean
    QueryBudget queryBudget(BeatGoogleProperties properties) {
        BeatGoogleProperties.Search search = properties.search();
        return new QueryBudget(Path.of(properties.cacheDir(), "budget.json"), search.monthlyLimit(),
                search.demoReserve(), search.dailyLimit(), Clock.systemDefaultZone());
    }

    @Bean
    SearchService searchService(SearchProvider provider, QueryBudget budget, BeatGoogleProperties properties,
            QueryParser parser) {
        String seedDir = properties.search().seedDir();
        FileSearchProvider seed = seedDir == null || seedDir.isBlank() ? null : new FileSearchProvider(Path.of(seedDir), parser);
        return new SearchService(provider, budget, Path.of(properties.cacheDir(), "search"), Clock.systemUTC(), seed);
    }

    @Bean
    Topic topic(BeatGoogleProperties properties, TextNormalizer normalizer) {
        BeatGoogleProperties.Topic topic = properties.topic();
        return topic == null ? Topic.none() : new Topic(topic.zh(), topic.en(), topic.weight(), normalizer);
    }

    @Bean
    KeywordExpander keywordExpander() {
        return new KeywordExpander(BackgroundCorpus.bundled());
    }

    @Bean
    GoogleReranker googleReranker(SearchService search, PageFetcher fetcher, LinkPriority linkPriority,
            TreeScorer scorer, KeywordExpander expander, JobPageDetector jobDetector, BeatGoogleProperties properties) {
        return new GoogleReranker(search, fetcher, linkPriority, scorer, expander, jobDetector,
                properties.search().subPages(), properties.search().maxPerSite(),
                java.time.Duration.ofSeconds(properties.search().timeLimitSeconds()));
    }

    @Bean
    EvalCollector evalCollector(SearchService search, QueryParser parser) {
        return new EvalCollector(search, parser);
    }
}
