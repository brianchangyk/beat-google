package tw.edu.nccu.beatgoogle.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import tw.edu.nccu.beatgoogle.fetch.HtmlParser;
import tw.edu.nccu.beatgoogle.model.WebPage;

/** Loads files from {@code src/test/resources/fixtures}. */
public final class Fixtures {

    private Fixtures() {
    }

    public static byte[] bytes(String name) {
        try (InputStream in = Fixtures.class.getResourceAsStream("/fixtures/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("no fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Parses a fixture as if it had been fetched from {@code url}. */
    public static WebPage page(String name, String url) {
        return new HtmlParser().parse(url, url, 200, bytes(name), "text/html");
    }
}
