package com.jams.relicforge.core.ui.panel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Text in a panel (rf83). The server builds panels but the client's language decides the words, so
 * text travels as a translation key with arguments: {@code {"k": key, "a": [args]}}. An argument is a
 * number, a literal string or another text. A plain string is a literal ({@code {"s": text}} written
 * out), shown as it is (names, coordinates).
 */
public final class Txt {
    private Txt() {}

    /** A translated line: {@code key} with {@code args} filled in. */
    public static Map<String, Object> of(String key, Object... args) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("k", key);
        if (args.length > 0) {
            List<Object> a = new ArrayList<>();
            for (Object o : args) a.add(o instanceof Integer || o instanceof Long ? ((Number) o).doubleValue() : o);
            m.put("a", a);
        }
        return m;
    }

    /** Shown exactly as written. */
    public static Map<String, Object> lit(String text) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("s", text);
        return m;
    }

    /** Text with a colour (0xRRGGBB) the panel draws it in. */
    public static Map<String, Object> colored(Map<String, Object> text, int rgb) {
        Map<String, Object> m = new LinkedHashMap<>(text);
        m.put("c", (double) (rgb & 0xFFFFFF));
        return m;
    }

    /**
     * The words of a text without translating them: literals as they are, keys with their arguments
     * (for tests and for logs). The client turns texts into components itself.
     */
    public static String plain(Object text) {
        if (text == null) return "";
        if (text instanceof String s) return s;
        if (text instanceof Number n) return number(n.doubleValue());
        if (text instanceof Map<?, ?> m) {
            if (m.get("s") instanceof String s) return s;
            StringBuilder b = new StringBuilder(String.valueOf(m.get("k")));
            if (m.get("a") instanceof List<?> args && !args.isEmpty()) {
                b.append('(');
                for (int i = 0; i < args.size(); i++) b.append(i > 0 ? ", " : "").append(plain(args.get(i)));
                b.append(')');
            }
            return b.toString();
        }
        return String.valueOf(text);
    }

    /** A whole number without its ".0"; anything else to one decimal. */
    public static String number(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }
}
