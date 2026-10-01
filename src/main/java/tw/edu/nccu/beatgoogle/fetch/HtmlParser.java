package tw.edu.nccu.beatgoogle.fetch;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import tw.edu.nccu.beatgoogle.model.Link;
import tw.edu.nccu.beatgoogle.model.WebPage;

/**
 * Turns HTML bytes into a {@link WebPage}: title, visible body text and links.
 * Links are collected first; then scripts, styles, navigation and footers are removed
 * from the text. Old Chinese encodings (Big5, GBK) are decoded with the Java charsets
 * that cover the most characters.
 */
@Component
public class HtmlParser {

    private static final Pattern HEADER_CHARSET = Pattern.compile("charset\\s*=\\s*[\"']?([\\w.:-]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern META_CHARSET = Pattern.compile("<meta[^>]+charset\\s*=\\s*[\"']?\\s*([\\w.:-]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Map<String, String> CHARSET_ALIASES = Map.of(
            "big5", "MS950", "big-5", "MS950", "x-big5", "MS950", "cp950", "MS950",
            "big5-hkscs", "Big5-HKSCS", "gb2312", "GB18030", "gbk", "GB18030",
            "x-gbk", "GB18030", "euc-cn", "GB18030", "gb_2312-80", "GB18030");
    private static final String NOT_TEXT = "script, style, noscript, template, svg, iframe, nav, footer";

    /** Parses a fetched page. {@code contentType} is the HTTP header (may be {@code null}). */
    public WebPage parse(String url, String finalUrl, int status, byte[] body, String contentType) {
        String base = finalUrl != null ? finalUrl : url;
        Document doc;
        try {
            doc = Jsoup.parse(new ByteArrayInputStream(body), charset(body, contentType), base);
        } catch (IOException e) {
            throw new UncheckedIOException(e); // reading from a byte array does not fail
        }
        List<Link> links = links(doc, base);
        doc.select(NOT_TEXT).remove();
        Element bodyElement = doc.body();
        String text = bodyElement == null ? "" : bodyElement.text();
        return new WebPage(url, finalUrl, status, doc.title(), text, links, null);
    }

    /** The charset to decode with: HTTP header, then {@code <meta>}; {@code null} lets jsoup guess. */
    private static String charset(byte[] body, String contentType) {
        String declared = null;
        if (contentType != null) {
            Matcher m = HEADER_CHARSET.matcher(contentType);
            if (m.find()) {
                declared = m.group(1);
            }
        }
        if (declared == null) {
            String head = new String(body, 0, Math.min(body.length, 4096), StandardCharsets.ISO_8859_1);
            Matcher m = META_CHARSET.matcher(head);
            if (m.find()) {
                declared = m.group(1);
            }
        }
        if (declared == null) {
            return null;
        }
        String name = CHARSET_ALIASES.getOrDefault(declared.toLowerCase(Locale.ROOT), declared);
        try {
            return Charset.isSupported(name) ? name : null;
        } catch (IllegalArgumentException e) { // malformed charset name in the page
            return null;
        }
    }

    /**
     * Absolute, normalized http(s) links with their text, without duplicates or self-links.
     * A duplicate keeps the first non-empty text (e.g. an image link followed by a text link).
     */
    private static List<Link> links(Document doc, String base) {
        String self = UrlNormalizer.normalize(base);
        Map<String, String> links = new LinkedHashMap<>(); // url -> text
        for (Element a : doc.select("a[href]")) {
            String url = UrlNormalizer.normalize(a.absUrl("href"));
            if (url != null && !url.equals(self)) {
                String text = a.text();
                if (links.getOrDefault(url, "").isEmpty()) {
                    links.put(url, text);
                }
            }
        }
        List<Link> out = new ArrayList<>();
        links.forEach((url, text) -> out.add(new Link(url, text)));
        return out;
    }
}
