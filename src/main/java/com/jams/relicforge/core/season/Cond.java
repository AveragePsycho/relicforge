package com.jams.relicforge.core.season;

import java.util.Locale;

/** One {@code field<op>value} condition of a season filter ({@code level>=40}, {@code rank=mythic}). Pure. */
public record Cond(String field, String op, String value) {
    private static final String[] OPS = {">=", "<=", "!=", ">", "<", "="};

    public static Cond parse(String s) {
        for (String op : OPS) {
            int i = s.indexOf(op);
            if (i <= 0) continue;
            String v = s.substring(i + op.length()).trim();
            if (v.isEmpty()) break;
            return new Cond(s.substring(0, i).trim().toLowerCase(Locale.ROOT), op, v.toLowerCase(Locale.ROOT));
        }
        throw new IllegalArgumentException("'" + s + "' isn't a condition (write it like level>=40)");
    }

    /** Whether {@code have} meets this condition against {@code want}. */
    public boolean holds(double have, double want) {
        return switch (op) {
            case ">=" -> have >= want;
            case "<=" -> have <= want;
            case ">" -> have > want;
            case "<" -> have < want;
            case "!=" -> have != want;
            default -> have == want;
        };
    }

    @Override
    public String toString() {
        return field + op + value;
    }
}
