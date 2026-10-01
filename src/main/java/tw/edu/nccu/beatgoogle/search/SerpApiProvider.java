package tw.edu.nccu.beatgoogle.search;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tw.edu.nccu.beatgoogle.model.SearchHit;

/**
 * Real Google results through SerpApi's Google Search API
 * ({@code GET https://serpapi.com/search.json?engine=google&q=...&api_key=...}).
 * Taiwan searches use {@code google.com.tw}, {@code gl=tw}, {@code hl=zh-tw}; English searches
 * use {@code google.com}, {@code gl=us}, {@code hl=en}. Results come from {@code organic_results};
 * Google's "related searches" from {@code related_searches} (kept for comparison only).
 * We never scrape Google ourselves.
 */
public class SerpApiProvider implements SearchProvider {

    private final String apiKey;
    private final String endpoint;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final JsonMapper json = JsonMapper.builder().build();

    /**
     * @param apiKey   the SerpApi key (from {@code SERPAPI_API_KEY}); may be blank, then every search fails
     *                 with a setup message
     * @param endpoint normally {@code https://serpapi.com/search.json}
     */
    public SerpApiProvider(String apiKey, String endpoint) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.endpoint = endpoint;
    }

    @Override
    public String name() {
        return "serpapi";
    }

    @Override
    public ProviderResult search(String query, SearchLocale locale) {
        if (apiKey.isEmpty()) {
            throw new SearchException(SearchException.Kind.NOT_CONFIGURED,
                    "SerpApi key missing: put SERPAPI_API_KEY=... in .env");
        }
        HttpResponse<String> response;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + "?" + parameters(query, locale)))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new SearchException(SearchException.Kind.FAILED, "could not reach SerpApi: " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SearchException(SearchException.Kind.FAILED, "interrupted while searching", e);
        }
        return parse(response.statusCode(), response.body());
    }

    private String parameters(String query, SearchLocale locale) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("engine", "google");
        params.put("q", query);
        if (locale == SearchLocale.ZH_TW) {
            params.put("google_domain", "google.com.tw");
            params.put("gl", "tw");
            params.put("hl", "zh-tw");
        } else {
            params.put("google_domain", "google.com");
            params.put("gl", "us");
            params.put("hl", "en");
        }
        params.put("api_key", apiKey);
        StringJoiner joined = new StringJoiner("&");
        params.forEach((k, v) -> joined.add(k + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
        return joined.toString();
    }

    private ProviderResult parse(int status, String body) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (RuntimeException e) {
            throw new SearchException(SearchException.Kind.FAILED, "SerpApi returned HTTP " + status);
        }
        String error = root.path("error").asString("");
        if (status == 401 || status == 403 || error.contains("Invalid API key")) {
            throw new SearchException(SearchException.Kind.NOT_CONFIGURED, "SerpApi: " + error);
        }
        if (status == 429 || error.contains("run out of searches")) {
            throw new SearchException(SearchException.Kind.BUDGET,
                    "SerpApi: " + (error.isEmpty() ? "too many requests" : error));
        }
        if (status >= 400) {
            throw new SearchException(SearchException.Kind.FAILED,
                    "SerpApi returned HTTP " + status + (error.isEmpty() ? "" : ": " + error));
        }
        JsonNode results = root.path("organic_results");
        if (!results.isArray()) {
            if (error.isEmpty() || error.contains("hasn't returned any results")) {
                return ProviderResult.of(List.of()); // Google found nothing
            }
            throw new SearchException(SearchException.Kind.FAILED, "SerpApi: " + error);
        }
        List<SearchHit> hits = new ArrayList<>();
        int index = 0;
        for (JsonNode result : results) {
            index++;
            String link = result.path("link").asString("");
            if (!link.startsWith("http://") && !link.startsWith("https://")) {
                continue;
            }
            int position = result.path("position").asInt(index);
            hits.add(new SearchHit(position, link, result.path("title").asString(""),
                    result.path("snippet").asString("")));
        }
        List<String> related = new ArrayList<>();
        for (JsonNode search : root.path("related_searches")) {
            String text = search.path("query").asString("");
            if (!text.isBlank()) {
                related.add(text);
            }
        }
        return new ProviderResult(hits, related);
    }
}
