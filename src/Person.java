import java.util.Map;

public final class Person {
    public int id;
    public String name = "";

    public Person() {}

    public Person(int id, String name) { this.id = id; this.name = name; }

    public void appendJson(StringBuilder sb) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(Utils.jsonEscape(name)).append("\"")
          .append('}');
    }

    public static Person fromJson(Map<String, Object> m) {
        Object id = m.get("id"); int iid = (id instanceof Number n) ? n.intValue() : 0;
        return new Person(iid, Utils.asString(m.get("name")));
    }

    public String toJson() { StringBuilder sb = new StringBuilder(); appendJson(sb); return sb.toString(); }
}
