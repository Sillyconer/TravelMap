import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Utils {
    private Utils() {}

    public static void respondJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    public static void respondError(HttpExchange exchange, int status, String message) throws IOException {
        String json = "{\"error\":\"" + jsonEscape(message) + "\"}";
        respondJson(exchange, status, json);
    }

    public static String jsonEscape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    public static String urlEncode(String value) {
        try { return URLEncoder.encode(value, StandardCharsets.UTF_8.name()); } catch (Exception e) { return value; }
    }

    public static String urlDecode(String value) {
        if (value == null) return "";
        try { return URLDecoder.decode(value, StandardCharsets.UTF_8.name()); } catch (Exception e) { return value; }
    }

    public static Map<String, String> parseForm(String input) {
        Map<String, String> map = new LinkedHashMap<>();
        if (input == null || input.isEmpty()) return map;
        for (String part : input.split("&")) {
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            String key = eq >= 0 ? part.substring(0, eq) : part;
            String value = eq >= 0 ? part.substring(eq + 1) : "";
            map.put(urlDecode(key), urlDecode(value));
        }
        return map;
    }

    public static String asString(Object value) {
        return value == null ? null : value.toString();
    }

    public static Double asDouble(Object value) {
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof String s) try { return Double.valueOf(s); } catch (NumberFormatException ignored) {}
        return null;
    }

    public static Integer asInteger(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value instanceof String s) try { return Integer.valueOf(s); } catch (NumberFormatException ignored) {}
        return null;
    }

    public static Long asLong(Object value) {
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s) try { return Long.valueOf(s); } catch (NumberFormatException ignored) {}
        return null;
    }
}
