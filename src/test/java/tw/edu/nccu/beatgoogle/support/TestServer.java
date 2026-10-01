package tw.edu.nccu.beatgoogle.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** A tiny local HTTP server for fetcher tests. Unknown paths return 404. */
public final class TestServer implements AutoCloseable {

    /** What to answer for one path. */
    public record Route(int status, String contentType, byte[] body, Map<String, String> headers,
            long delayMillis) {
    }

    private final HttpServer server;
    private boolean closed;
    private final Map<String, Route> routes = new ConcurrentHashMap<>();
    private final List<String> requestedPaths = new CopyOnWriteArrayList<>();
    private final List<String> requestedQueries = new CopyOnWriteArrayList<>();
    private final List<Map<String, List<String>>> requestHeaders = new CopyOnWriteArrayList<>();

    public TestServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public TestServer html(String path, String html) {
        return route(path, new Route(200, "text/html; charset=utf-8",
                html.getBytes(StandardCharsets.UTF_8), Map.of(), 0));
    }

    public TestServer route(String path, Route route) {
        routes.put(path, route);
        return this;
    }

    public TestServer redirect(String path, String location) {
        return route(path, new Route(302, "text/html", new byte[0], Map.of("Location", location), 0));
    }

    /** How many times {@code rawPath} (percent-encoded, as sent) was requested. */
    public long count(String rawPath) {
        return requestedPaths.stream().filter(rawPath::equals).count();
    }

    /** The raw (percent-encoded) query strings of all requests, in order. */
    public List<String> requestedQueries() {
        return requestedQueries;
    }

    public List<Map<String, List<String>>> requestHeaders() {
        return requestHeaders;
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getRawPath();
        requestedPaths.add(path);
        String query = exchange.getRequestURI().getRawQuery();
        requestedQueries.add(query == null ? "" : query);
        requestHeaders.add(Map.copyOf(exchange.getRequestHeaders()));
        Route route = routes.getOrDefault(path,
                new Route(404, "text/html", "not found".getBytes(StandardCharsets.UTF_8), Map.of(), 0));
        try {
            Thread.sleep(route.delayMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        route.headers().forEach((k, v) -> exchange.getResponseHeaders().add(k, v));
        if (route.contentType() != null) {
            exchange.getResponseHeaders().add("Content-Type", route.contentType());
        }
        byte[] body = route.body();
        exchange.sendResponseHeaders(route.status(), body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        } catch (IOException ignored) {
            // the client gave up (timeout test)
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            server.stop(0);
        }
    }
}
