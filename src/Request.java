import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Request {
    private final HttpExchange exchange;
    private final String method;
    private final List<String> segments;
    private Map<String, String> query;
    private Map<String, String> form;
    private String body;

    public Request(HttpExchange exchange) throws IOException {
        this.exchange = exchange;
        this.method = exchange.getRequestMethod();
        URI uri = exchange.getRequestURI();
        String rawPath = uri.getPath();
        String relative = rawPath.length() >= 4 ? rawPath.substring(4) : "";
        this.segments = Collections.unmodifiableList(splitSegments(relative));
    }

    public String method() { return method; }
    public HttpExchange exchange() { return exchange; }

    public List<String> segments() { return segments; }

    public Map<String, String> query() {
        if (query == null) query = Utils.parseForm(exchange.getRequestURI().getRawQuery());
        return query;
    }

    public Map<String, String> form() throws IOException {
        if (form == null) {
            form = new LinkedHashMap<>(query());
            String ctype = exchange.getRequestHeaders().getFirst("Content-Type");
            if (ctype != null && ctype.startsWith("application/x-www-form-urlencoded")) {
                form.putAll(Utils.parseForm(body()));
            } else if (ctype != null && ctype.startsWith("application/json")) {
                try {
                    Map<String, Object> json = Json.parseObject(body());
                    form.putAll(jsonToForm(json));
                } catch (ClientException ignored) {
                    // fall back
                }
            }
        }
        return form;
    }

    public String body() throws IOException {
        if (body == null) {
            try (InputStream is = exchange.getRequestBody()) {
                body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        return body;
    }

    public int segmentAsInt(int idx) throws ClientException {
        if (idx < 0 || idx >= segments.size()) throw new ClientException(400, "Missing id in path");
        try { return Integer.parseInt(segments.get(idx)); } catch (NumberFormatException ex) { throw new ClientException(400, "Invalid id: " + segments.get(idx)); }
    }

    private static List<String> splitSegments(String path) {
        if (path == null || path.isEmpty()) return List.of();
        List<String> parts = new ArrayList<>();
        int len = path.length(); int i = 0;
        while (i < len) {
            while (i < len && path.charAt(i) == '/') i++;
            if (i >= len) break;
            int j = i; while (j < len && path.charAt(j) != '/') j++;
            parts.add(path.substring(i, j)); i = j + 1;
        }
        return parts;
    }

    private static Map<String, String> jsonToForm(Map<String, Object> json) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : json.entrySet()) {
            Object v = e.getValue();
            if (v == null) out.put(e.getKey(), "");
            else if (v instanceof List<?> list) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < list.size(); i++) { if (i > 0) sb.append(','); Object it = list.get(i); sb.append(it == null ? "" : it.toString()); }
                out.put(e.getKey(), sb.toString());
            } else out.put(e.getKey(), v.toString());
        }
        return out;
    }
}
