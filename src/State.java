import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class State {
    public final List<Trip> trips = new ArrayList<>();
    public final List<Person> people = new ArrayList<>();
    public int nextTripId = 1;
    public int nextPlaceId = 1;
    public int nextPhotoId = 1;
    public int nextPersonId = 1;

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"nextTripId\":").append(nextTripId).append(',');
        sb.append("\"nextPlaceId\":").append(nextPlaceId).append(',');
        sb.append("\"nextPhotoId\":").append(nextPhotoId).append(',');
        sb.append("\"nextPersonId\":").append(nextPersonId).append(',');

        sb.append("\"trips\":[");
        for (int i = 0; i < trips.size(); i++) { if (i > 0) sb.append(','); trips.get(i).appendJson(sb); }
        sb.append("],\"people\":[");
        for (int i = 0; i < people.size(); i++) { if (i > 0) sb.append(','); people.get(i).appendJson(sb); }
        sb.append(" ]}");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public static State fromJson(Map<String, Object> m) {
        State s = new State();
        Object nt = m.get("nextTripId"); if (nt instanceof Number n) s.nextTripId = n.intValue();
        Object np = m.get("nextPlaceId"); if (np instanceof Number n) s.nextPlaceId = n.intValue();
        Object nph = m.get("nextPhotoId"); if (nph instanceof Number n) s.nextPhotoId = n.intValue();
        Object nper = m.get("nextPersonId"); if (nper instanceof Number n) s.nextPersonId = n.intValue();
        Object tripsArr = m.get("trips"); if (tripsArr instanceof List<?> list) { for (Object it : list) if (it instanceof Map<?, ?> pm) s.trips.add(Trip.fromJson((Map<String, Object>) pm)); }
        Object peopleArr = m.get("people"); if (peopleArr instanceof List<?> list) { for (Object it : list) if (it instanceof Map<?, ?> pm) s.people.add(Person.fromJson((Map<String, Object>) pm)); }
        return s;
    }
}
