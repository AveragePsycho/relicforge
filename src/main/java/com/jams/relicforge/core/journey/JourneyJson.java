package com.jams.relicforge.core.journey;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The journey log's line format: one flat JSON object per line (strings, whole numbers, booleans; no nesting), so a
 * JSONL file opens in any tool. Writing and reading both live here so the report reads exactly what the log writes.
 */
public final class JourneyJson {
    private JourneyJson() {}

    /** One object on one line, keys in the map's order. Values: String, Number or Boolean (anything else is quoted). */
    public static String write(Map<String, ?> fields) {
        StringBuilder b = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, ?> e : fields.entrySet()) {
            if (e.getValue() == null) continue;
            if (!first) b.append(',');
            first = false;
            quote(b, e.getKey());
            b.append(':');
            Object v = e.getValue();
            if (v instanceof Number || v instanceof Boolean) b.append(v);
            else quote(b, String.valueOf(v));
        }
        return b.append('}').toString();
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        b.append('"');
    }

    /**
     * Reads one line back: strings as String, whole numbers as Long, other numbers as Double, true/false as Boolean,
     * null dropped. A malformed line (a crash mid-write leaves half of one) reads as an empty map, never throws.
     */
    public static Map<String, Object> read(String line) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (line == null) return out;
        try {
            int[] at = {skip(line, 0)};
            if (at[0] >= line.length() || line.charAt(at[0]) != '{') return new LinkedHashMap<>();
            at[0] = skip(line, at[0] + 1);
            if (at[0] < line.length() && line.charAt(at[0]) == '}') return out;
            while (true) {
                String key = string(line, at);
                at[0] = skip(line, at[0]);
                if (line.charAt(at[0]) != ':') return new LinkedHashMap<>();
                at[0] = skip(line, at[0] + 1);
                Object v = value(line, at);
                if (v != null) out.put(key, v);
                at[0] = skip(line, at[0]);
                char c = line.charAt(at[0]);
                if (c == '}') return out;
                if (c != ',') return new LinkedHashMap<>();
                at[0] = skip(line, at[0] + 1);
            }
        } catch (RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }

    private static int skip(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static String string(String s, int[] at) {
        if (s.charAt(at[0]) != '"') throw new IllegalArgumentException("string expected");
        StringBuilder b = new StringBuilder();
        int i = at[0] + 1;
        while (true) {
            char c = s.charAt(i++);
            if (c == '"') break;
            if (c == '\\') {
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 'r' -> b.append('\r');
                    case 't' -> b.append('\t');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> b.append(e);
                }
            } else b.append(c);
        }
        at[0] = i;
        return b.toString();
    }

    private static Object value(String s, int[] at) {
        char c = s.charAt(at[0]);
        if (c == '"') return string(s, at);
        if (s.startsWith("true", at[0])) { at[0] += 4; return Boolean.TRUE; }
        if (s.startsWith("false", at[0])) { at[0] += 5; return Boolean.FALSE; }
        if (s.startsWith("null", at[0])) { at[0] += 4; return null; }
        int i = at[0];
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        String n = s.substring(at[0], i);
        if (n.isEmpty()) throw new IllegalArgumentException("value expected");
        at[0] = i;
        if (n.indexOf('.') < 0 && n.indexOf('e') < 0 && n.indexOf('E') < 0) return Long.parseLong(n);
        return Double.parseDouble(n);
    }

    /** A field as a long (0 when missing or not a number). */
    public static long num(Map<String, Object> m, String key) {
        return m.get(key) instanceof Number n ? n.longValue() : 0L;
    }

    /** A field as a string ("" when missing). */
    public static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}
