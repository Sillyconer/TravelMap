import java.util.Map;

public final class Photo {
    public int id;
    public String name = "";
    public String filename = "";
    public String mime = "";
    public int width = 0;
    public int height = 0;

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
          .append("\"height\":").append(height)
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
        return p;
    }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }
}
