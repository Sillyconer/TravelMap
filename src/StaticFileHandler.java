import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class StaticFileHandler implements HttpHandler {
    private final Path root;

    public StaticFileHandler(Path root) {
        this.root = root.normalize();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                sendText(exchange, 405, "Method Not Allowed");
                return;
            }

            // Compute the path relative to this handler's context (e.g., strip "/photos")
            String rawPath = exchange.getRequestURI().getRawPath();
            String ctxPath = exchange.getHttpContext().getPath(); // e.g., "/photos" or "/"
            String within;
            if ("/".equals(ctxPath)) {
                // Root context: keep the full path including leading slash
                within = rawPath;
            } else {
                // Strip the context prefix
                within = rawPath.startsWith(ctxPath) ? rawPath.substring(ctxPath.length()) : rawPath;
            }
            if (within.isEmpty()) within = "/";
            Path target = resolvePath(within);
            if (Files.isDirectory(target)) {
                target = target.resolve("index.html");
            }
            if (!Files.exists(target)) {
                sendText(exchange, 404, "Not Found");
                return;
            }

            String ct = contentType(target);
            exchange.getResponseHeaders().set("Content-Type", ct);
            // Static caching: long cache for images, css, js; shorter for html
            String lc = longCacheValue(target);
            if (lc != null) {
                exchange.getResponseHeaders().set("Cache-Control", lc);
            }
            if ("HEAD".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(200, -1);
            } else {
                byte[] data = Files.readAllBytes(target);
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(data);
                }
            }
        } catch (SecurityException | IOException e) {
            sendText(exchange, 404, "Not Found");
        } catch (Exception e) {
            e.printStackTrace();
            sendText(exchange, 500, "Server Error");
        } finally {
            exchange.close();
        }
    }

    private Path resolvePath(String rawPath) throws IOException {
        String decoded = urlDecode(rawPath == null ? "/" : rawPath);
        if (decoded.equals("/")) {
            decoded = "/index.html";
        }
        // Ensure we resolve relative to root without accidentally trimming a char
        String rel = decoded.startsWith("/") ? decoded.substring(1) : decoded;
        Path resolved = root.resolve(rel).normalize();
        if (!resolved.startsWith(root)) {
            throw new IOException("Outside root");
        }
        return resolved;
    }

    private static void sendText(HttpExchange exchange, int code, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return value;
        }
    }

    private static String contentType(Path path) throws IOException {
        String detected = Files.probeContentType(path);
        if (detected != null) {
            return detected;
        }
        String name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".html") || name.endsWith(".htm")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".heic") || name.endsWith(".heif")) return "image/heic";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private static String longCacheValue(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        // 30 days for assets; 365 days for images (immutable by name)
        if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp") || name.endsWith(".heic") || name.endsWith(".gif") || name.endsWith(".ico") || name.endsWith(".svg")) {
            return "public, max-age=31536000, immutable";
        }
        if (name.endsWith(".css") || name.endsWith(".js")) {
            return "public, max-age=2592000";
        }
        if (name.endsWith(".html") || name.endsWith(".htm")) {
            return "no-cache";
        }
        return null;
    }
}
