package tw.edu.nccu.beatgoogle.expand;

import java.io.IOException;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.config.BeatGoogleProperties;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * {@code ./mvnw spring-boot:run -Dspring-boot.run.arguments="--build-background --spring.main.web-application-type=none"}
 * rebuilds {@code src/main/resources/background-terms.json} from the cached pages and exits.
 */
@Component
public class BackgroundBuilderRunner implements ApplicationRunner {

    static final Path OUTPUT = Path.of("src/main/resources/background-terms.json");
    private static final Logger log = LoggerFactory.getLogger(BackgroundBuilderRunner.class);

    private final BeatGoogleProperties properties;
    private final TextNormalizer normalizer;
    private final ConfigurableApplicationContext context;

    public BackgroundBuilderRunner(BeatGoogleProperties properties, TextNormalizer normalizer,
            ConfigurableApplicationContext context) {
        this.properties = properties;
        this.normalizer = normalizer;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (!args.containsOption("build-background")) {
            return;
        }
        BackgroundCorpus background = BackgroundCorpus.fromPageCache(Path.of(properties.cacheDir(), "pages"), normalizer);
        background.save(OUTPUT);
        log.info("background built from {} cached pages, saved to {}", background.pages(), OUTPUT);
        System.exit(SpringApplication.exit(context, () -> 0));
    }
}
