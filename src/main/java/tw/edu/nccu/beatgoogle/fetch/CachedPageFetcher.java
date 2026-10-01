package tw.edu.nccu.beatgoogle.fetch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.model.WebPage;

/**
 * Wraps another {@link PageFetcher} and keeps pages as JSON files, so running the same
 * request again makes no network requests. One file per URL and language;
 * {@code FetchOptions.refresh} downloads again. A damaged file counts as missing.
 *
 * <p>Definite answers are cached, including failures such as HTTP 404 or a robots.txt
 * block. Network errors (timeouts, refused connections) are not: they are often
 * temporary, so the next request tries again.
 */
public class CachedPageFetcher implements PageFetcher {

    private static final Logger log = LoggerFactory.getLogger(CachedPageFetcher.class);

    private final PageFetcher delegate;
    private final Path dir;
    private final JsonMapper json = JsonMapper.builder().build();

    public CachedPageFetcher(PageFetcher delegate, Path dir) {
        this.delegate = delegate;
        this.dir = dir;
    }

    @Override
    public WebPage fetch(String url, FetchOptions options) {
        Path file = dir.resolve(key(url, options) + ".json");
        if (!options.refresh() && Files.exists(file)) {
            try {
                WebPage page = json.readValue(file.toFile(), WebPage.class);
                log.debug("cache hit: {}", url);
                return page;
            } catch (RuntimeException e) {
                log.warn("ignoring damaged cache file {}: {}", file, e.getMessage());
            }
        }
        WebPage page = delegate.fetch(url, options);
        if (isDefinite(page)) {
            save(file, page);
        }
        return page;
    }

    /** {@code false} for network errors: no HTTP answer was received (status 0), and not blocked by robots.txt. */
    private static boolean isDefinite(WebPage page) {
        return page.isOk() || page.status() > 0 || JsoupPageFetcher.BLOCKED.equals(page.error());
    }

    private void save(Path file, WebPage page) {
        try {
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, "page", ".tmp");
            json.writeValue(tmp.toFile(), page);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            log.warn("could not cache {}: {}", page.url(), e.getMessage());
        }
    }

    private static String key(String url, FetchOptions options) {
        String normalized = UrlNormalizer.normalize(url);
        String text = (normalized != null ? normalized : url) + "\n" + options.primaryLanguage();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
