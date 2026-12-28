package dev.voxle.core.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small JSON reader/writer. Values are Map, List, String, Double, Boolean or null. */
public final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    public static Object parse(String text) {
        Json j = new Json(text);
        Object v = j.value(0);
        j.ws();
        if (j.i != text.length()) throw j.err("trailing data");
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object v = parse(text);
        if (!(v instanceof Map)) throw new IllegalArgumentException("JSON object expected");
        return (Map<String, Object>) v;
    }

    private IllegalArgumentException err(String m) { return new IllegalArgumentException("Bad JSON at " + i + ": " + m); }

    private void ws() { while (i < s.length() && s.charAt(i) <= ' ') i++; }

    private Object value(int depth) {
        if (depth > 200) throw err("too deep");
        ws();
        if (i >= s.length()) throw err("unexpected end");
        char c = s.charAt(i);
        if (c == '{') {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            i++; ws();
            if (peek('}')) return m;
            do {
                ws();
                String k = string();
                ws(); expect(':');
                m.put(k, value(depth + 1));
                ws();
            } while (peek(','));
            expect('}');
            return m;
        }
        if (c == '[') {
            List<Object> l = new ArrayList<Object>();
            i++; ws();
            if (peek(']')) return l;
            do { l.add(value(depth + 1)); ws(); } while (peek(','));
            expect(']');
            return l;
        }
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int st = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        try { return Double.valueOf(s.substring(st, i)); } catch (NumberFormatException e) { throw err("unexpected token"); }
    }

    private boolean peek(char c) {
        if (i < s.length() && s.charAt(i) == c) { i++; return true; }
        return false;
    }

    private void expect(char c) { if (!peek(c)) throw err("expected '" + c + "'"); }

    private String string() {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw err("unterminated string");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw err("unterminated escape");
            c = s.charAt(i++);
            switch (c) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 > s.length()) throw err("bad escape");
                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                    break;
                default: b.append(c);
            }
        }
    }

    public static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(b, v);
        return b.toString();
    }

    private static void write(StringBuilder b, Object v) {
        if (v == null || v instanceof Boolean) b.append(v);
        else if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) b.append("null");
            else if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d);
            else b.append(d);
        } else if (v instanceof Map) {
            b.append('{');
            String sep = "";
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                b.append(sep); sep = ",";
                quote(b, String.valueOf(e.getKey()));
                b.append(':');
                write(b, e.getValue());
            }
            b.append('}');
        } else if (v instanceof Iterable) {
            b.append('[');
            String sep = "";
            for (Object o : (Iterable<?>) v) { b.append(sep); sep = ","; write(b, o); }
            b.append(']');
        } else quote(b, v.toString());
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c < 0x20 || c == 0x2028 || c == 0x2029) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        b.append('"');
    }

    // Tolerant accessors: a wrong type is treated as a missing value.

    /** Walks nested objects: {@code get(root, "item", "album", "name")}. */
    public static Object get(Object root, String... path) {
        for (String p : path) {
            if (!(root instanceof Map)) return null;
            root = ((Map<?, ?>) root).get(p);
        }
        return root;
    }

    public static String str(Object root, String... path) {
        Object v = get(root, path);
        return v instanceof String ? (String) v : null;
    }

    public static double num(Object root, double def, String... path) {
        Object v = get(root, path);
        return v instanceof Number ? ((Number) v).doubleValue() : def;
    }

    public static boolean bool(Object root, boolean def, String... path) {
        Object v = get(root, path);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    public static List<?> list(Object root, String... path) {
        Object v = get(root, path);
        return v instanceof List ? (List<?>) v : new ArrayList<Object>();
    }
}
