package dinerisuite.ctf;

import java.util.*;

/**
 * Reads the part of TOML the CTF workspace uses: comments, {@code key = value}
 * with strings (basic and literal), integers, floats, booleans and arrays
 * (over several lines too, with trailing commas), {@code [table]} and
 * {@code [[array of tables]]} headers with dotted names, and dotted and
 * quoted keys. Dates and inline tables are read as their text. A table is a
 * {@code Map<String, Object>} in file order; an array is a {@code List}.
 */
public final class Toml {
    private Toml() {}

    /** A file that is not TOML this reader understands: the line and what is wrong. */
    public static final class ParseException extends Exception {
        public final int line;
        ParseException(int line, String what) { super("line " + line + ": " + what); this.line = line; }
    }

    public static Map<String, Object> parse(String text) throws ParseException {
        return new Reader(text).document();
    }

    // ---- reading values out of a parsed document ----

    /** The string at a dotted path, or {@code def}. */
    public static String str(Map<String, Object> t, String path, String def) {
        Object v = get(t, path);
        return v instanceof String s ? s : def;
    }

    public static boolean bool(Map<String, Object> t, String path, boolean def) {
        Object v = get(t, path);
        return v instanceof Boolean b ? b : def;
    }

    /** A string, or each string of an array, at a dotted path; empty when absent. */
    public static List<String> strings(Map<String, Object> t, String path) {
        Object v = get(t, path);
        if (v instanceof String s) return List.of(s);
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    /** The tables of an array of tables at a dotted path; empty when absent. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> tables(Map<String, Object> t, String path) {
        Object v = get(t, path);
        List<Map<String, Object>> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> m) out.add((Map<String, Object>) m);
        return out;
    }

    @SuppressWarnings("unchecked")
    public static Object get(Map<String, Object> t, String path) {
        Object cur = t;
        for (String part : path.split("\\.")) {
            if (!(cur instanceof Map<?, ?> m)) return null;
            cur = ((Map<String, Object>) m).get(part);
        }
        return cur;
    }

    // ---- the reader ----

    private static final class Reader {
        private final String s;
        private int i, line = 1;
        private final Map<String, Object> root = new LinkedHashMap<>();
        private Map<String, Object> table = root;

        Reader(String s) { this.s = s.replace("\r\n", "\n"); }

        Map<String, Object> document() throws ParseException {
            while (true) {
                skipBlankAndComments();
                if (i >= s.length()) return root;
                char c = s.charAt(i);
                if (c == '[') header();
                else keyValue(table);
                endOfLine();
            }
        }

        private ParseException err(String what) { return new ParseException(line, what); }

        private void skipBlankAndComments() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == '\n') { line++; i++; }
                else if (c == ' ' || c == '\t') i++;
                else if (c == '#') { while (i < s.length() && s.charAt(i) != '\n') i++; }
                else break;
            }
        }

        private void spaces() { while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++; }

        private void endOfLine() throws ParseException {
            spaces();
            if (i < s.length() && s.charAt(i) == '#') while (i < s.length() && s.charAt(i) != '\n') i++;
            if (i < s.length() && s.charAt(i) != '\n') throw err("unexpected text after the value");
        }

        @SuppressWarnings("unchecked")
        private void header() throws ParseException {
            boolean many = s.startsWith("[[", i);
            i += many ? 2 : 1;
            List<String> path = keyPath();
            spaces();
            if (!s.startsWith(many ? "]]" : "]", i)) throw err("a table header is not closed");
            i += many ? 2 : 1;
            Map<String, Object> t = root;
            for (int k = 0; k < path.size() - 1; k++) t = descend(t, path.get(k));
            String last = path.get(path.size() - 1);
            if (many) {
                Object existing = t.get(last);
                List<Object> list;
                if (existing == null) { list = new ArrayList<>(); t.put(last, list); }
                else if (existing instanceof List<?> l) list = (List<Object>) l;
                else throw err(last + " is not an array of tables");
                Map<String, Object> fresh = new LinkedHashMap<>();
                list.add(fresh);
                table = fresh;
            } else {
                table = descend(t, last);
            }
        }

        /** The table under {@code key}, made when absent; the last table of an array of tables. */
        @SuppressWarnings("unchecked")
        private Map<String, Object> descend(Map<String, Object> t, String key) throws ParseException {
            Object v = t.get(key);
            if (v == null) { Map<String, Object> m = new LinkedHashMap<>(); t.put(key, m); return m; }
            if (v instanceof Map<?, ?> m) return (Map<String, Object>) m;
            if (v instanceof List<?> l && !l.isEmpty() && l.get(l.size() - 1) instanceof Map<?, ?> m) return (Map<String, Object>) m;
            throw err(key + " is already a value, not a table");
        }

        private void keyValue(Map<String, Object> into) throws ParseException {
            List<String> path = keyPath();
            spaces();
            if (i >= s.length() || s.charAt(i) != '=') throw err("expected = after " + String.join(".", path));
            i++;
            spaces();
            Object v = value();
            Map<String, Object> t = into;
            for (int k = 0; k < path.size() - 1; k++) t = descend(t, path.get(k));
            String last = path.get(path.size() - 1);
            if (t.containsKey(last)) throw err(last + " is set twice");
            t.put(last, v);
        }

        private List<String> keyPath() throws ParseException {
            List<String> out = new ArrayList<>();
            while (true) {
                spaces();
                if (i >= s.length()) throw err("a key is missing");
                char c = s.charAt(i);
                if (c == '"') out.add(basicString());
                else if (c == '\'') out.add(literalString());
                else {
                    int start = i;
                    while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '-')) i++;
                    if (i == start) throw err("a key is missing");
                    out.add(s.substring(start, i));
                }
                spaces();
                if (i < s.length() && s.charAt(i) == '.') { i++; continue; }
                return out;
            }
        }

        private Object value() throws ParseException {
            if (i >= s.length()) throw err("a value is missing");
            char c = s.charAt(i);
            if (s.startsWith("\"\"\"", i)) return multiline("\"\"\"", true);
            if (s.startsWith("'''", i)) return multiline("'''", false);
            if (c == '"') return basicString();
            if (c == '\'') return literalString();
            if (c == '[') return array();
            if (c == '{') return inlineText();
            int start = i;
            while (i < s.length() && ",]}#\n".indexOf(s.charAt(i)) < 0) i++;
            String raw = s.substring(start, i).strip();
            if (raw.equals("true")) return Boolean.TRUE;
            if (raw.equals("false")) return Boolean.FALSE;
            String num = raw.replace("_", "");
            try { return Long.parseLong(num); } catch (NumberFormatException ignored) {}
            try { return Double.parseDouble(num); } catch (NumberFormatException ignored) {}
            if (raw.isEmpty()) throw err("a value is missing");
            return raw;     // a date or time: kept as written
        }

        private List<Object> array() throws ParseException {
            i++;    // [
            List<Object> out = new ArrayList<>();
            while (true) {
                skipBlankAndComments();
                if (i >= s.length()) throw err("an array is not closed");
                if (s.charAt(i) == ']') { i++; return out; }
                out.add(value());
                skipBlankAndComments();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                skipBlankAndComments();
                if (i < s.length() && s.charAt(i) == ']') { i++; return out; }
                throw err("expected , or ] in an array");
            }
        }

        /** An inline table, kept as its text. */
        private String inlineText() throws ParseException {
            int start = i, depth = 0;
            for (; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '{') depth++;
                else if (c == '}' && --depth == 0) { i++; return s.substring(start, i); }
                else if (c == '\n') throw err("an inline table is not closed");
            }
            throw err("an inline table is not closed");
        }

        private String literalString() throws ParseException {
            int end = s.indexOf('\'', i + 1);
            int nl = s.indexOf('\n', i + 1);
            if (end < 0 || (nl >= 0 && nl < end)) throw err("a string is not closed");
            String out = s.substring(i + 1, end);
            i = end + 1;
            return out;
        }

        private String basicString() throws ParseException {
            StringBuilder b = new StringBuilder();
            i++;
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\n') break;
                if (c == '\\') b.append(escape());
                else b.append(c);
            }
            throw err("a string is not closed");
        }

        private String multiline(String quote, boolean escapes) throws ParseException {
            i += 3;
            if (i < s.length() && s.charAt(i) == '\n') { i++; line++; }
            StringBuilder b = new StringBuilder();
            while (i < s.length()) {
                if (s.startsWith(quote, i)) { i += 3; return b.toString(); }
                char c = s.charAt(i++);
                if (c == '\n') line++;
                if (escapes && c == '\\') {
                    if (i < s.length() && s.charAt(i) == '\n') {   // a line-ending backslash joins lines
                        while (i < s.length() && Character.isWhitespace(s.charAt(i))) { if (s.charAt(i) == '\n') line++; i++; }
                    } else b.append(escape());
                } else b.append(c);
            }
            throw err("a string is not closed");
        }

        private String escape() throws ParseException {
            if (i >= s.length()) throw err("a string ends in a backslash");
            char e = s.charAt(i++);
            return switch (e) {
                case 'n' -> "\n";
                case 't' -> "\t";
                case 'r' -> "\r";
                case 'b' -> "\b";
                case 'f' -> "\f";
                case '"' -> "\"";
                case '\\' -> "\\";
                case 'u', 'U' -> {
                    int n = e == 'u' ? 4 : 8;
                    if (i + n > s.length()) throw err("a short \\" + e + " escape");
                    int cp;
                    try { cp = Integer.parseInt(s.substring(i, i + n), 16); }
                    catch (NumberFormatException x) { throw err("a bad \\" + e + " escape"); }
                    i += n;
                    yield new String(Character.toChars(cp));
                }
                default -> throw err("unknown escape \\" + e);
            };
        }
    }
}
