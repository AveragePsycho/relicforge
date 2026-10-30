package com.jams.relicforge.core.season;

import java.util.ArrayList;
import java.util.List;

/**
 * Which players a wipe takes, all conditions together: {@code level>=40}, {@code power>=70}, {@code pages>=1},
 * {@code peak>=60}, {@code owns>=fabled}, {@code played>=10h}, {@code seen<30d}. No conditions takes everyone named.
 * {@code prestige} and {@code leaves} are other names for {@code pages} (New Leaf pages turned). Pure.
 */
public record PlayerFilter(List<Cond> conds) {
    public static final PlayerFilter ANY = new PlayerFilter(List.of());
    public static final List<String> FIELDS = List.of("level", "power", "pages", "peak", "owns", "played", "seen");

    public PlayerFilter {
        conds = List.copyOf(conds);
    }

    public PlayerFilter with(String cond) {
        Cond c = Cond.parse(cond);
        if (c.field().equals("prestige") || c.field().equals("leaves")) c = new Cond("pages", c.op(), c.value());
        if (!FIELDS.contains(c.field())) throw new IllegalArgumentException("Players are picked by " + String.join(", ", FIELDS) + ", not '" + c.field() + "'");
        want(c); // fails early on a bad value
        List<Cond> l = new ArrayList<>(conds);
        l.add(c);
        return new PlayerFilter(l);
    }

    public boolean test(Profile p) {
        for (Cond c : conds) if (!c.holds(have(c.field(), p), want(c))) return false;
        return true;
    }

    private static double have(String field, Profile p) {
        return switch (field) {
            case "level" -> p.level();
            case "power" -> p.power();
            case "pages" -> p.pages();
            case "peak" -> p.peak();
            case "owns" -> p.bestTier();
            case "played" -> p.hoursPlayed();
            default -> p.daysAway();
        };
    }

    /** The condition's value as the number its field compares: a rank's tier, hours played, days away. */
    static double want(Cond c) {
        String v = c.value();
        switch (c.field()) {
            case "owns" -> {
                int t = Ranks.tier(v);
                if (t == Ranks.NONE) throw new IllegalArgumentException("No rank '" + v + "' (" + String.join(", ", Ranks.NAMES) + ")");
                return t;
            }
            case "played" -> {
                return duration(v, 'h');
            }
            case "seen" -> {
                return duration(v, 'd');
            }
            default -> {
                try {
                    return Double.parseDouble(v);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("'" + v + "' isn't a number in " + c);
                }
            }
        }
    }

    /** A length of time in {@code unit} (h hours, d days) from "10h", "2d", "90m" or a bare number in that unit. */
    static double duration(String v, char unit) {
        char last = v.charAt(v.length() - 1);
        double hours;
        try {
            if (Character.isDigit(last) || last == '.') return Double.parseDouble(v);
            double n = Double.parseDouble(v.substring(0, v.length() - 1));
            hours = switch (last) {
                case 'm' -> n / 60;
                case 'h' -> n;
                case 'd' -> n * 24;
                case 'w' -> n * 24 * 7;
                default -> throw new IllegalArgumentException("'" + v + "': use m, h, d or w");
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + v + "' isn't a length of time (like 10h or 30d)");
        }
        return unit == 'h' ? hours : hours / 24;
    }

    public String describe() {
        return conds.isEmpty() ? "everyone" : String.join(" and ", conds.stream().map(Cond::toString).toList());
    }
}
