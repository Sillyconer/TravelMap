import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Trip {
    public final int id;
    public String name;
    public String color;
    public String notes = "";
    public String description = "";
    public double budget = 0.0;
    public double spent = 0.0;
    public String startDate = "";
    public String endDate = "";
    public int rating = 0;
    public final List<Place> places = new ArrayList<>();
    public final List<Photo> photos = new ArrayList<>();
    public final List<Integer> personIds = new ArrayList<>();

    public Trip(int id, String name, String color) { this.id = id; this.name = name; this.color = color; }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }

    public void appendJson(StringBuilder sb) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(Utils.jsonEscape(name)).append("\",")
          .append("\"color\":\"").append(Utils.jsonEscape(color)).append("\",")
          .append("\"notes\":\"").append(Utils.jsonEscape(notes)).append("\",")
          .append("\"description\":\"").append(Utils.jsonEscape(description)).append("\",")
          .append("\"budget\":").append(budget).append(',')
          .append("\"spent\":").append(spent).append(',')
          .append("\"startDate\":\"").append(Utils.jsonEscape(startDate)).append("\",")
          .append("\"endDate\":\"").append(Utils.jsonEscape(endDate)).append("\",")
          .append("\"rating\":").append(rating).append(',');

        sb.append("\"places\":[");
        for (int i = 0; i < places.size(); i++) { if (i > 0) sb.append(','); places.get(i).appendJson(sb); }
        sb.append("],\"photos\":[");
        for (int i = 0; i < photos.size(); i++) { if (i > 0) sb.append(','); photos.get(i).appendJson(sb); }
    sb.append("],\"personIds\":[");
    for (int i = 0; i < personIds.size(); i++) { if (i > 0) sb.append(','); sb.append(personIds.get(i)); }
    sb.append(']');
    sb.append('}');
    }

    @SuppressWarnings("unchecked")
    public static Trip fromJson(Map<String, Object> m) {
        int id = ((Number) m.get("id")).intValue();
        Trip t = new Trip(id, Utils.asString(m.get("name")), Utils.asString(m.get("color")));
        t.notes = Utils.asString(m.get("notes"));
        t.description = Utils.asString(m.get("description"));
        Object budget = m.get("budget"); if (budget instanceof Number n) t.budget = n.doubleValue();
        Object spent = m.get("spent"); if (spent instanceof Number n) t.spent = n.doubleValue();
        t.startDate = Utils.asString(m.get("startDate"));
        t.endDate = Utils.asString(m.get("endDate"));
        Object rating = m.get("rating"); if (rating instanceof Number n) t.rating = n.intValue();
    Object placesArr = m.get("places"); if (placesArr instanceof List<?> list) { for (Object it : list) if (it instanceof Map<?, ?> pm) t.places.add(Place.fromJson((Map<String, Object>) pm)); }
        Object photosArr = m.get("photos"); if (photosArr instanceof List<?> list) { for (Object it : list) if (it instanceof Map<?, ?> phm) t.photos.add(Photo.fromJson((Map<String, Object>) phm)); }
        Object pids = m.get("personIds"); if (pids instanceof List<?> list) { for (Object it : list) if (it instanceof Number n) t.personIds.add(n.intValue()); }
        return t;
    }
}
