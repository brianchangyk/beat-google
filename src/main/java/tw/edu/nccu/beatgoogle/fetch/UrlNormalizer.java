package tw.edu.nccu.beatgoogle.fetch;

import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts http(s) URLs into one canonical form, so the same page is fetched, cached and
 * counted once: lowercase scheme and host, Chinese domain names as punycode, no default
 * port, no {@code #fragment}, {@code /} for an empty path, and non-ASCII characters
 * percent-encoded (so {@code /機器} and {@code /%E6%A9%9F%E5%99%A8} are the same URL).
 */
public final class UrlNormalizer {

    private static final Pattern URL =
            Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*)://([^/?#]*)([^?#]*)(?:\\?([^#]*))?(?:#.*)?$");
    private static final Pattern AUTHORITY = Pattern.compile("^(?:[^@]*@)?(\\[[^]]+]|[^:]*)(?::(\\d*))?$");
    private static final Pattern ESCAPE = Pattern.compile("%[0-9a-fA-F]{2}");
    private static final String UNSAFE_ASCII = " \"<>\\^`{|}";

    private UrlNormalizer() {
    }

    /** The canonical form of {@code url}, or {@code null} if it is not a valid http(s) URL. */
    public static String normalize(String url) {
        if (url == null) {
            return null;
        }
        Matcher m = URL.matcher(url.strip());
        if (!m.matches()) {
            return null;
        }
        String scheme = m.group(1).toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return null;
        }
        Matcher a = AUTHORITY.matcher(m.group(2));
        if (!a.matches() || a.group(1).isEmpty()) {
            return null;
        }
        String host;
        try {
            host = IDN.toASCII(a.group(1).toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
        String port = a.group(2);
        boolean defaultPort = port == null || port.isEmpty()
                || (scheme.equals("http") && port.equals("80"))
                || (scheme.equals("https") && port.equals("443"));
        String path = encode(m.group(3));
        String query = m.group(4) == null || m.group(4).isEmpty() ? "" : "?" + encode(m.group(4));
        return scheme + "://" + host + (defaultPort ? "" : ":" + port)
                + (path.isEmpty() ? "/" : path) + query;
    }

    /** The lowercase host of {@code url}, or {@code null} if it is not a valid http(s) URL. */
    public static String host(String url) {
        String normalized = normalize(url);
        if (normalized == null) {
            return null;
        }
        String rest = normalized.substring(normalized.indexOf("://") + 3);
        String authority = rest.substring(0, rest.indexOf('/'));
        int colon = authority.lastIndexOf(':');
        return colon > 0 && !authority.endsWith("]") ? authority.substring(0, colon) : authority;
    }

    /** Percent-encodes non-ASCII and unsafe characters and uppercases existing escapes. */
    private static String encode(String part) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < part.length(); ) {
            int cp = part.codePointAt(i);
            if (cp > 127 || UNSAFE_ASCII.indexOf(cp) >= 0) {
                for (byte b : new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8)) {
                    sb.append('%').append(String.format("%02X", b & 0xff));
                }
            } else {
                sb.append((char) cp);
            }
            i += Character.charCount(cp);
        }
        return ESCAPE.matcher(sb).replaceAll(r -> r.group().toUpperCase(Locale.ROOT));
    }
}
