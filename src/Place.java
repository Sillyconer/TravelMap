import java.util.Map;
import java.util.Locale;

public final class Place {
    public int id;
    public String name = "";
    public String note = "";
    public double lat = 0.0;
    public double lng = 0.0;

    public Place() {}

    public Place(int id, String name, double lat, double lng) { this.id = id; this.name = name; this.lat = lat; this.lng = lng; }

    public void appendJson(StringBuilder sb) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(Utils.jsonEscape(name)).append("\",")
        .append("\"note\":\"").append(Utils.jsonEscape(note)).append("\",")
        .append(String.format(Locale.US, "\"lat\":%f,\"lng\":%f", lat, lng))
          .append('}');
    }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }

    @SuppressWarnings("unchecked")
    public static Place fromJson(Map<String, Object> m) {
        Place p = new Place();
        Object id = m.get("id"); if (id instanceof Number n) p.id = n.intValue();
        p.name = Utils.asString(m.get("name"));
        p.note = Utils.asString(m.get("note"));
        Object lat = m.get("lat"); if (lat instanceof Number n) p.lat = n.doubleValue();
        Object lng = m.get("lng"); if (lng instanceof Number n) p.lng = n.doubleValue();
        return p;
    }
}
