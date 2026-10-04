package com.jams.relicforge.core.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A small JSON reader and writer, so the pure core can read and write axis entries without
 * Minecraft or Gson on its classpath (keeping it unit testable). Objects come back as
 * LinkedHashMap (key order kept), arrays as List, numbers as Double, plus String, Boolean, null.
 */
public final class Json {
    private Json() {}

    public static final class ParseException extends RuntimeException {
        public ParseException(String message, int at) {
            super(message + " at character " + at);
        }
    }

    public static Object parse(String text) {
        Json.Reader r = new Json.Reader(text);
        r.ws();
        Object v = r.value();
        r.ws();
        if (r.i < text.length()) throw new ParseException("unexpected trailing text", r.i);
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object v = parse(text);
        if (!(v instanceof Map)) throw new ParseException("expected an object", 0);
        return (Map<String, Object>) v;
    }

    private static final class Reader {
        final String s;
        int i;

        Reader(String s) {
            this.s = s;
        }

        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
                else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') { // tolerate // comments
                    while (i < s.length() && s.charAt(i) != '\n') i++;
                } else break;
            }
        }

        Object value() {
            if (i >= s.length()) throw new ParseException("unexpected end", i);
            char c = s.charAt(i);
            return switch (c) {
                case '{' -> object();
                case '[' -> array();
                case '"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> number();
            };
        }

        Object literal(String word, Object v) {
            if (!s.startsWith(word, i)) throw new ParseException("unexpected token", i);
            i += word.length();
            return v;
        }

        Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (peek('}')) { i++; return m; }
            while (true) {
                ws();
                if (!peek('"')) throw new ParseException("expected a key", i);
                String k = string();
                ws();
                expect(':');
                ws();
                m.put(k, value());
                ws();
                if (peek(',')) { i++; continue; }
                expect('}');
                return m;
            }
        }

        List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (peek(']')) { i++; return l; }
            while (true) {
                ws();
                l.add(value());
                ws();
                if (peek(',')) { i++; continue; }
                expect(']');
                return l;
            }
        }

        String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw new ParseException("unterminated string", i);
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c != '\\') { b.append(c); continue; }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    default -> b.append(e);
                }
            }
        }

        Double number() {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (start == i) throw new ParseException("unexpected character '" + s.charAt(i) + "'", i);
            try {
                return Double.parseDouble(s.substring(start, i));
            } catch (NumberFormatException e) {
                throw new ParseException("bad number", start);
            }
        }

        boolean peek(char c) {
            return i < s.length() && s.charAt(i) == c;
        }

        void expect(char c) {
            if (!peek(c)) throw new ParseException("expected '" + c + "'", i);
            i++;
        }
    }

    // --- writing ----------------------------------------------------------------------------

    public static String write(Object v) {
        StringBuilder b = new StringBuilder();
        write(v, b, 0);
        return b.append('\n').toString();
    }

    private static void write(Object v, StringBuilder b, int indent) {
        if (v == null) b.append("null");
        else if (v instanceof String str) quote(str, b);
        else if (v instanceof Boolean bool) b.append(bool);
        else if (v instanceof Number n) b.append(number(n.doubleValue()));
        else if (v instanceof Map<?, ?> m) {
            if (m.isEmpty()) { b.append("{}"); return; }
            if (inline(m)) {
                b.append("{");
                int k = 0;
                for (var e : m.entrySet()) {
                    if (k++ > 0) b.append(", ");
                    quote(String.valueOf(e.getKey()), b);
                    b.append(": ");
                    write(e.getValue(), b, indent);
                }
                b.append("}");
                return;
            }
            b.append("{\n");
            int k = 0;
            for (var e : m.entrySet()) {
                if (k++ > 0) b.append(",\n");
                pad(b, indent + 1);
                quote(String.valueOf(e.getKey()), b);
                b.append(": ");
                write(e.getValue(), b, indent + 1);
            }
            b.append('\n');
            pad(b, indent);
            b.append('}');
        } else if (v instanceof List<?> l) {
            if (l.isEmpty()) { b.append("[]"); return; }
            boolean simple = l.stream().allMatch(x -> !(x instanceof Map) && !(x instanceof List));
            if (simple) {
                b.append('[');
                for (int k = 0; k < l.size(); k++) {
                    if (k > 0) b.append(", ");
                    write(l.get(k), b, indent);
                }
                b.append(']');
                return;
            }
            b.append("[\n");
            for (int k = 0; k < l.size(); k++) {
                if (k > 0) b.append(",\n");
                pad(b, indent + 1);
                write(l.get(k), b, indent + 1);
            }
            b.append('\n');
            pad(b, indent);
            b.append(']');
        } else quote(String.valueOf(v), b);
    }

    /** Small flat objects (an effect with a few numbers) stay on one line. */
    private static boolean inline(Map<?, ?> m) {
        if (m.size() > 5) return false;
        for (Object v : m.values()) if (v instanceof Map || (v instanceof List<?> l && !l.isEmpty())) return false;
        return true;
    }

    private static String number(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
        return String.format(Locale.ROOT, "%s", d);
    }

    private static void pad(StringBuilder b, int indent) {
        b.append("  ".repeat(indent));
    }

    private static void quote(String s, StringBuilder b) {
        b.append('"');
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        b.append('"');
    }
}
