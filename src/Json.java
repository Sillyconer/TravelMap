import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Json {
    public static Map<String, Object> parseObject(String body) throws ClientException {
        try {
            Object value = new Reader(body).parseValue();
            if (value instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> cast = (Map<String, Object>) map;
                return cast;
            }
        } catch (IllegalArgumentException ex) {
            throw new ClientException(400, "Invalid JSON payload");
        }
        throw new ClientException(400, "Expected JSON object");
    }

    private static final class Reader {
        private final String text;
        private int index = 0;

        Reader(String text) { this.text = text == null ? "" : text.trim(); }

        Object parseValue() {
            skipWhitespace();
            if (index >= text.length()) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = text.charAt(index);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't', 'f' -> parseBoolean();
                case 'n' -> parseNull();
                default -> parseNumber();
            };
        }

        private Map<String, Object> parseObject() {
            index++;
            Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) { index++; return map; }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                if (peek('}')) { index++; break; }
                expect(',');
            }
            return map;
        }

        private List<Object> parseArray() {
            index++;
            List<Object> list = new ArrayList<>();
            skipWhitespace();
            if (peek(']')) { index++; return list; }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) { index++; break; }
                expect(',');
            }
            return list;
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (index < text.length()) {
                char c = text.charAt(index++);
                if (c == '"') break;
                if (c == '\\') {
                    if (index >= text.length()) throw new IllegalArgumentException("Broken escape");
                    char e = text.charAt(index++);
                    switch (e) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (index + 4 > text.length()) throw new IllegalArgumentException("Invalid unicode escape");
                            String hex = text.substring(index, index + 4); index += 4; sb.append((char) Integer.parseInt(hex, 16));
                        }
                        default -> throw new IllegalArgumentException("Bad escape: " + e);
                    }
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        private Boolean parseBoolean() { if (text.startsWith("true", index)) { index += 4; return Boolean.TRUE; } if (text.startsWith("false", index)) { index += 5; return Boolean.FALSE; } throw new IllegalArgumentException("Invalid boolean"); }

        private Object parseNull() { if (text.startsWith("null", index)) { index += 4; return null; } throw new IllegalArgumentException("Invalid null"); }

        private Number parseNumber() {
            int start = index;
            while (index < text.length()) { char c = text.charAt(index); if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') index++; else break; }
            String num = text.substring(start, index);
            if (num.isEmpty()) throw new IllegalArgumentException("Empty number");
            try {
                if (num.contains(".") || num.contains("e") || num.contains("E")) return Double.valueOf(num);
                long val = Long.parseLong(num);
                if (val >= Integer.MIN_VALUE && val <= Integer.MAX_VALUE) return (int) val;
                return val;
            } catch (NumberFormatException ex) { throw new IllegalArgumentException("Invalid number: " + num); }
        }

        private void skipWhitespace() { while (index < text.length()) { char c = text.charAt(index); if (c == ' ' || c == '\n' || c == '\r' || c == '\t') index++; else break; } }

        private void expect(char c) { skipWhitespace(); if (index >= text.length() || text.charAt(index) != c) throw new IllegalArgumentException("Expected '" + c + "'"); index++; }

        private boolean peek(char c) { return index < text.length() && text.charAt(index) == c; }
    }
}
