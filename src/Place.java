import java.util.Map;
import java.util.Locale;

public final class Place {
    public int id;
    public String name = "";
    public String description = "";
    public double lat = 0.0;
    public double lon = 0.0;

    public Place() {}

    public Place(int id, String name, double lat, double lon) { this.id = id; this.name = name; this.lat = lat; this.lon = lon; }

    public void appendJson(StringBuilder sb) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(Utils.jsonEscape(name)).append("\",")
          .append("\"description\":\"").append(Utils.jsonEscape(description)).append("\",")
          .append(String.format(Locale.US, "\"lat\":%f,\"lon\":%f", lat, lon))
          .append('}');
    }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }

    @SuppressWarnings("unchecked")
    public static Place fromJson(Map<String, Object> m) {
        Place p = new Place();
        Object id = m.get("id"); if (id instanceof Number n) p.id = n.intValue();
        p.name = Utils.asString(m.get("name"));
        p.description = Utils.asString(m.get("description"));
        Object lat = m.get("lat"); if (lat instanceof Number n) p.lat = n.doubleValue();
        Object lon = m.get("lon"); if (lon instanceof Number n) p.lon = n.doubleValue();
        return p;
    }
}
