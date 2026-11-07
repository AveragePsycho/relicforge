package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * rf753 (forging rework step 3): how a cast piece was made, kept on the finished piece so each step's score feeds the stat
 * it leans on (design doc, "Quality across the steps"): the pour's integrity its durability, the anvil's form its damage
 * or armour, the edge its damage and crits, an armour finish its toughness and knockback resistance, a blunt finish its
 * damage and knockback, and each fitting its own stat. Loot and older pieces carry none and are unchanged.
 */
public record Workmanship(double integrity, double form, Finish finish, double finishScore, List<Fitting> fittings) {
    public Workmanship {
        fittings = List.copyOf(fittings);
    }

    /** What a finished cast work keeps. */
    public static Workmanship of(WorkState w) {
        Finish f = w.finish();
        return new Workmanship(w.integrity, w.score(Stage.SHAPE), f, f == null ? 0 : w.score(Stage.FINISH), w.fittings);
    }

    public String encode() {
        StringBuilder b = new StringBuilder();
        b.append("i=").append(r(integrity)).append(";f=").append(r(form));
        if (finish != null) b.append(";").append(finish.id()).append("=").append(r(finishScore));
        for (Fitting x : fittings) b.append(";fit=").append(x.encode());
        return b.toString();
    }

    public static Workmanship decode(String s) {
        if (s == null || s.isEmpty()) return null;
        double integrity = 1, form = 0.5, fs = 0;
        Finish finish = null;
        List<Fitting> fits = new ArrayList<>();
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            try {
                switch (k) {
                    case "i" -> integrity = Double.parseDouble(v);
                    case "f" -> form = Double.parseDouble(v);
                    case "fit" -> {
                        Fitting x = Fitting.decode(v);
                        if (x != null) fits.add(x);
                    }
                    default -> {
                        Finish f = Finish.byId(k);
                        if (f != null) {
                            finish = f;
                            fs = Double.parseDouble(v);
                        }
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return new Workmanship(clamp(integrity), clamp(form), finish, clamp(fs), fits);
    }

    /** The fitting in {@code slot}, or null. */
    public Fitting fitting(FittingSlot slot) {
        for (Fitting f : fittings) if (f.slot() == slot) return f;
        return null;
    }

    /**
     * The piece's numbers and stats with this workmanship's leanings applied. Returns new maps; the inputs are untouched.
     * A step at 0.5 is about neutral; a perfect step lifts its stat a little, a botched one costs a little.
     */
    public Applied apply(ArtifactKind kind, Map<String, Double> numbers, Map<String, Double> stats) {
        Map<String, Double> n = new LinkedHashMap<>(numbers), s = new LinkedHashMap<>(stats);
        scale(n, "durability", 0.85 + 0.3 * integrity, true);
        if (kind.armor()) scale(n, "armor", 0.95 + 0.1 * form, false);
        else scale(n, "damage", 0.95 + 0.1 * form, false);
        if (finish != null) {
            switch (finish) {
                case EDGE -> {
                    scale(n, "damage", 0.97 + 0.06 * finishScore, false);
                    add(s, "crit_chance", 0.04 * finishScore);
                }
                case ARMOR -> {
                    add(n, "toughness", round(1.0 * finishScore));
                    add(n, "knockback_resistance", round(0.04 * finishScore));
                }
                case BLUNT -> {
                    scale(n, "damage", 0.98 + 0.04 * finishScore, false);
                    add(n, "knockback", round(0.4 * finishScore));
                }
            }
        }
        for (Fitting f : fittings) {
            double q = f.quality();
            switch (f.slot()) {
                case GUARD -> add(s, "resistance", 0.03 * q);
                case GRIP -> addIf(n, "speed", round(0.15 * q));
                case POMMEL -> add(s, "crit_damage", 0.06 * q);
                case HAFT -> {
                    addIf(n, "speed", round(0.1 * q));
                    if (n.containsKey("knockback") || n.containsKey("damage")) add(n, "knockback", round(0.2 * q));
                }
                case WRAP -> add(s, "stamina_regen", 0.06 * q);
                case PADDING -> {
                    add(n, "knockback_resistance", round(0.03 * q));
                    add(n, "toughness", round(0.5 * q));
                }
                case STRAPS -> add(s, "status_resist", 0.04 * q);
                case GEM -> add(s, f.element().isEmpty() ? "element_power" : f.element() + "_power", 0.05 * q);
                case INLAY -> add(s, "element_power", 0.03 * q);
                default -> {
                    // a relic's fittings lean the relic, not an artifact
                }
            }
        }
        return new Applied(n, s);
    }

    public record Applied(Map<String, Double> numbers, Map<String, Double> stats) {}

    private static void scale(Map<String, Double> m, String key, double by, boolean whole) {
        Double v = m.get(key);
        if (v == null) return;
        m.put(key, whole ? (double) Math.max(1, Math.round(v * by)) : round(v * by));
    }

    private static void add(Map<String, Double> m, String key, double v) {
        if (v == 0) return;
        m.merge(key, v, Double::sum);
    }

    private static void addIf(Map<String, Double> m, String key, double v) {
        if (m.containsKey(key)) add(m, key, v);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private static double r(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
