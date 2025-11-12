import java.util.Map;

public final class Photo {
    public int id;
    public String name = "";
    public String filename = "";
    public String mime = "";
    public int width = 0;
    public int height = 0;
    public double lat = 0.0;
    public double lng = 0.0;
    public Integer placeId = null;
    public Long takenAt = null;
    public String url = "";
    public String thumbUrl = "";

    public Photo() {}

    public Photo(int id, String name, String filename, String mime) {
        this.id = id; this.name = name; this.filename = filename; this.mime = mime;
    }

    public void appendJson(StringBuilder sb) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(Utils.jsonEscape(name)).append("\",")
          .append("\"filename\":\"").append(Utils.jsonEscape(filename)).append("\",")
          .append("\"mime\":\"").append(Utils.jsonEscape(mime)).append("\",")
          .append("\"width\":").append(width).append(',')
        .append("\"height\":").append(height).append(',')
        .append("\"lat\":").append(lat).append(',')
        .append("\"lng\":").append(lng).append(',')
        .append("\"placeId\":").append(placeId == null ? "null" : placeId.toString()).append(',')
        .append("\"takenAt\":").append(takenAt == null ? "null" : takenAt.toString()).append(',')
        .append("\"url\":\"").append(Utils.jsonEscape(url)).append("\",")
        .append("\"thumbUrl\":\"").append(Utils.jsonEscape(thumbUrl)).append("\"")
          .append('}');
    }

    @SuppressWarnings("unchecked")
    public static Photo fromJson(Map<String, Object> m) {
        Photo p = new Photo();
        Object id = m.get("id"); if (id instanceof Number n) p.id = n.intValue();
        p.name = Utils.asString(m.get("name"));
        p.filename = Utils.asString(m.get("filename"));
        p.mime = Utils.asString(m.get("mime"));
        Object w = m.get("width"); if (w instanceof Number n) p.width = n.intValue();
        Object h = m.get("height"); if (h instanceof Number n) p.height = n.intValue();
        Object lat = m.get("lat"); if (lat instanceof Number n) p.lat = n.doubleValue();
        Object lng = m.get("lng"); if (lng instanceof Number n) p.lng = n.doubleValue();
        Object pid = m.get("placeId"); if (pid instanceof Number n) p.placeId = n.intValue();
        Object ta = m.get("takenAt"); if (ta instanceof Number n) p.takenAt = n.longValue();
        p.url = Utils.asString(m.get("url"));
        p.thumbUrl = Utils.asString(m.get("thumbUrl"));
        return p;
    }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }
}
