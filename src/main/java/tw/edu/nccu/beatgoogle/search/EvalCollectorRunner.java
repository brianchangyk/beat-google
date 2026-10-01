package tw.edu.nccu.beatgoogle.search;

import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;

/**
 * {@code ./mvnw spring-boot:run -Dspring-boot.run.arguments=--collect-eval} saves Google's
 * results for the evaluation queries into {@code eval/search_results/serpapi/} and exits.
 */
@Component
public class EvalCollectorRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvalCollectorRunner.class);

    private final EvalCollector collector;
    private final BeatGoogleProperties properties;
    private final ConfigurableApplicationContext context;

    public EvalCollectorRunner(EvalCollector collector, BeatGoogleProperties properties,
            ConfigurableApplicationContext context) {
        this.collector = collector;
        this.properties = properties;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption("collect-eval")) {
            return;
        }
        int written = collector.collect(Path.of("eval/queries.json"), Path.of(properties.search().savedDir()));
        log.info("saved results for {} evaluation queries in {}", written, properties.search().savedDir());
        System.exit(SpringApplication.exit(context, () -> 0));
    }
}
