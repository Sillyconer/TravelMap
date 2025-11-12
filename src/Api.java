import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Api implements HttpHandler {
    private final StoreLike store;

    public Api(StoreLike store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        Request req = new Request(exchange);
        try {
            if (!dispatch(req)) {
                Utils.respondError(exchange, 404, "Not found");
            }
        } catch (ClientException ce) {
            Utils.respondError(exchange, ce.status, ce.message);
        } catch (Exception e) {
            e.printStackTrace();
            Utils.respondError(exchange, 500, "Server error");
        } finally {
            exchange.close();
        }
    }

    private boolean dispatch(Request req) throws IOException, ClientException {
        List<String> seg = req.segments();
        if (seg.isEmpty()) return false;
        return switch (seg.get(0)) {
            case "trips" -> handleTrips(req, seg);
            case "persons" -> handlePersons(req, seg);
            case "photos" -> handlePhotos(req, seg);
            default -> false;
        };
    }

    private boolean handleTrips(Request req, List<String> seg) throws IOException, ClientException {
        String method = req.method();
        if (seg.size() == 1) {
            if ("GET".equals(method)) { Utils.respondJson(req.exchange(), 200, store.tripsJson()); return true; }
            if ("POST".equals(method)) { Map<String,String> params = req.form(); String json = store.createTrip(params.get("name"), params.get("color")); Utils.respondJson(req.exchange(), 201, json); return true; }
        }

        if (seg.size() >= 2) {
            int tripId = req.segmentAsInt(1);
            if (seg.size() == 2 && "DELETE".equals(method)) {
                if (!store.deleteTrip(tripId)) throw new ClientException(404, "Trip not found");
                Utils.respondJson(req.exchange(), 200, "{\"ok\":true}"); return true;
            }
            if (seg.size() == 3 && "POST".equals(method) && "update".equals(seg.get(2))) {
                String json = store.updateTrip(tripId, req.form()); if (json == null) throw new ClientException(404, "Trip not found"); Utils.respondJson(req.exchange(), 200, json); return true;
            }

            if (seg.size() == 3 && "POST".equals(method) && "persons".equals(seg.get(2))) {
                List<Integer> ids = parseIdList(req.form().get("personIds")); String json = store.setTripPersons(tripId, ids); if (json == null) throw new ClientException(404, "Trip not found"); Utils.respondJson(req.exchange(), 200, json); return true;
            }

            if (seg.size() == 3 && "POST".equals(method) && "places".equals(seg.get(2))) {
                Map<String,String> params = req.form(); double lat = requireDouble(params.get("lat"), "lat"); double lng = requireDouble(params.get("lng"), "lng"); String name = params.get("name"); String note = params.get("note"); String json = store.addPlace(tripId, name, lat, lng, note); if (json == null) throw new ClientException(404, "Trip not found"); Utils.respondJson(req.exchange(), 200, json); return true;
            }

            if (seg.size() == 4 && "POST".equals(method) && "places".equals(seg.get(2)) && "reorder".equals(seg.get(3))) {
                List<Integer> order = parseIdList(req.form().get("order")); if (order.isEmpty()) throw new ClientException(400, "Missing order"); String json = store.reorderPlaces(tripId, order); if (json == null) throw new ClientException(404, "Trip not found"); Utils.respondJson(req.exchange(), 200, json); return true;
            }

            if (seg.size() >= 4 && "places".equals(seg.get(2))) {
                int placeId = req.segmentAsInt(3);
                if (seg.size() == 4 && "DELETE".equals(method)) { String json = store.deletePlace(tripId, placeId); if (json == null) throw new ClientException(404, "Trip or place not found"); Utils.respondJson(req.exchange(), 200, json); return true; }
                if (seg.size() == 5 && "POST".equals(method) && "update".equals(seg.get(4))) { String json = store.updatePlace(tripId, placeId, req.form()); if (json == null) throw new ClientException(404, "Trip or place not found"); Utils.respondJson(req.exchange(), 200, json); return true; }
            }

            if (seg.size() >= 3 && "photos".equals(seg.get(2))) {
                if (seg.size() == 4 && "GET".equals(method) && "download".equals(seg.get(3))) {
                    String q = req.query().get("ids");
                    List<Integer> ids = (q == null || q.isBlank()) ? null : parseIdList(q);
                    Headers h = req.exchange().getResponseHeaders(); h.set("Content-Type", "application/zip"); h.set("Content-Disposition", "attachment; filename=\"trip-" + tripId + "-photos.zip\"");
                    req.exchange().sendResponseHeaders(200, 0);
                    try (OutputStream os = req.exchange().getResponseBody()) { store.writePhotosZip(tripId, ids, os); }
                    return true;
                }

                if (seg.size() == 3 && "POST".equals(method)) {
                    Map<String, Object> jsonPayload = Json.parseObject(req.body());
                    String name = Utils.asString(jsonPayload.get("name"));
                    String dataUrl = Utils.asString(jsonPayload.get("dataUrl"));
                    Double lat = Utils.asDouble(jsonPayload.get("lat"));
                    Double lng = Utils.asDouble(jsonPayload.get("lng"));
                    Integer placeId = Utils.asInteger(jsonPayload.get("placeId"));
                    Long takenAt = Utils.asLong(jsonPayload.get("takenAt"));
                    System.out.println("[upload] trip=" + tripId + " nameLen=" + (name == null ? 0 : name.length()) + " dataUrlLen=" + (dataUrl == null ? 0 : dataUrl.length()) + " lat=" + lat + " lng=" + lng + " placeId=" + placeId + " takenAt=" + takenAt);
                    if (dataUrl == null || lat == null || lng == null) throw new ClientException(400, "Invalid photo payload");
                    PhotoPayload payload = decodePhotoPayload(name, dataUrl);
                    String json = store.addPhoto(tripId, payload.originalName, lat, lng, placeId, takenAt, payload.extension, payload.bytes);
                    if (json == null) throw new ClientException(404, "Trip not found");
                    Utils.respondJson(req.exchange(), 200, json);
                    return true;
                }

                int photoId = req.segmentAsInt(3);
                if (seg.size() == 4 && "DELETE".equals(method)) { String json = store.removePhoto(tripId, photoId); if (json == null) throw new ClientException(404, "Trip or photo not found"); Utils.respondJson(req.exchange(), 200, json); return true; }
                if (seg.size() == 5 && "POST".equals(method) && "update".equals(seg.get(4))) {
                    Map<String, String> params = req.form(); Integer placeId = params.containsKey("placeId") && !params.get("placeId").isBlank() ? parseInt(params.get("placeId")) : null; String json = store.updatePhoto(tripId, photoId, placeId); if (json == null) throw new ClientException(404, "Trip or photo not found"); Utils.respondJson(req.exchange(), 200, json); return true;
                }
            }
        }
        return false;
    }

    private boolean handlePersons(Request req, List<String> seg) throws IOException, ClientException {
        String method = req.method();
        if (seg.size() == 1) {
            if ("GET".equals(method)) { Utils.respondJson(req.exchange(), 200, store.personsJson()); return true; }
            if ("POST".equals(method)) { Map<String,String> params = req.form(); String json = store.createPerson(params.get("name"), params.get("color")); Utils.respondJson(req.exchange(), 201, json); return true; }
        }
        if (seg.size() >= 2) {
            int personId = req.segmentAsInt(1);
            if (seg.size() == 2 && "DELETE".equals(method)) { if (!store.deletePerson(personId)) throw new ClientException(404, "Person not found"); Utils.respondJson(req.exchange(), 200, "{\"ok\":true}"); return true; }
            if (seg.size() == 3 && "POST".equals(method) && "update".equals(seg.get(2))) { Map<String,String> params = req.form(); String json = store.updatePerson(personId, params.get("name"), params.get("color")); if (json == null) throw new ClientException(404, "Person not found"); Utils.respondJson(req.exchange(), 200, json); return true; }
        }
        return false;
    }

    private boolean handlePhotos(Request req, List<String> seg) throws IOException {
        if (seg.size() == 1 && "DELETE".equals(req.method())) { int removed = store.clearAllPhotos(); Utils.respondJson(req.exchange(), 200, "{\"removed\":" + removed + "}"); return true; }
        return false;
    }

    private static double requireDouble(String value, String name) throws ClientException {
        Double parsed = parseDouble(value);
        if (parsed == null) throw new ClientException(400, "Missing or invalid " + name);
        return parsed;
    }

    private static Double parseDouble(String value) { if (value == null || value.isBlank()) return null; try { return Double.valueOf(value.trim()); } catch (NumberFormatException ex) { return null; } }

    private static Integer parseInt(String value) throws ClientException { if (value == null || value.isBlank()) return null; try { return Integer.valueOf(value.trim()); } catch (NumberFormatException ex) { throw new ClientException(400, "Invalid number: " + value); } }

    private static List<Integer> parseIdList(String csv) { if (csv == null || csv.isBlank()) return Collections.emptyList(); List<Integer> ids = new ArrayList<>(); for (String part : csv.split(",")) { if (part == null || part.isBlank()) continue; try { ids.add(Integer.parseInt(part.trim())); } catch (NumberFormatException ignored) {} } return ids; }

    private static PhotoPayload decodePhotoPayload(String originalName, String dataUrl) throws ClientException {
        int comma = dataUrl.indexOf(','); if (comma < 0) throw new ClientException(400, "Malformed data URL"); String meta = dataUrl.substring(0, comma).toLowerCase(Locale.ROOT); String base64 = dataUrl.substring(comma + 1); byte[] bytes; try { bytes = java.util.Base64.getDecoder().decode(base64); } catch (IllegalArgumentException ex) { throw new ClientException(400, "Invalid base64 payload"); }
        String ext = guessExtension(meta, originalName); // ext is normalized without dot
        String cleanName = (originalName == null || originalName.isBlank()) ? "photo" : originalName;
        return new PhotoPayload(cleanName, ext, bytes);
    }

    private static String guessExtension(String meta, String originalName) {
        if (meta.contains("image/png") || endsWithIgnoreCase(originalName, ".png")) return "png";
        if (meta.contains("image/webp") || endsWithIgnoreCase(originalName, ".webp")) return "webp";
        if (meta.contains("image/heic") || endsWithIgnoreCase(originalName, ".heic")) return "heic";
        if (meta.contains("image/gif") || endsWithIgnoreCase(originalName, ".gif")) return "gif";
        if (originalName != null) {
            int dot = originalName.lastIndexOf('.');
            if (dot > 0 && dot < originalName.length() - 1) {
                String ext = originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
                if (ext.length() <= 6) return ext;
            }
        }
        return "jpg";
    }

    private static boolean endsWithIgnoreCase(String value, String suffix) { return value != null && value.toLowerCase(Locale.ROOT).endsWith(suffix); }
}
