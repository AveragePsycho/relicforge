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
public record Workmanship(double integrity, double form, Finish finish, double finishScore, List<Fitting> fittings,
                          boolean assembled) {
    public Workmanship {
        fittings = List.copyOf(fittings);
    }

    public Workmanship(double integrity, double form, Finish finish, double finishScore, List<Fitting> fittings) {
        this(integrity, form, finish, finishScore, fittings, false);
    }

    /**
     * Assemblies Q21 A: a piece that has been on the Assembly Bench may leave with empty slots, at a small cost per empty
     * slot (a bare tang, an unpadded plate). Pieces never put on the bench keep their old numbers (Q20 A).
     */
    public static final double EMPTY_SLOT = 0.02;

    /** This workmanship with {@code fits} as its fittings, marked as finished at the Assembly Bench. */
    public Workmanship refitted(List<Fitting> fits) {
        return new Workmanship(integrity, form, finish, finishScore, fits, true);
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
        if (assembled) b.append(";a=1");
        return b.toString();
    }

    public static Workmanship decode(String s) {
        if (s == null || s.isEmpty()) return null;
        double integrity = 1, form = 0.5, fs = 0;
        Finish finish = null;
        boolean assembled = false;
        List<Fitting> fits = new ArrayList<>();
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            try {
                switch (k) {
                    case "i" -> integrity = Double.parseDouble(v);
                    case "f" -> form = Double.parseDouble(v);
                    case "a" -> assembled = "1".equals(v);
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
        return new Workmanship(clamp(integrity), clamp(form), finish, clamp(fs), fits, assembled);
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
        return apply(kind, numbers, stats, null, 0, "", "");
    }

    /** The share of its material's property stat lines a fitting carries, at full quality. */
    public static final double FITTING_PROPERTY = 0.35;

    /**
     * As {@link #apply(ArtifactKind, Map, Map)}, and each fitting of a material with a property carries part of that
     * property's stat lines, the way a piece of one material carries all of it (design doc: a bone grip or a Facsimile
     * plate guard brings its material's property). {@code property} gives a fitting material's property (null or
     * empty for none); a fitting of the piece's own property ({@code own}) adds nothing, so it never doubles.
     * Lines are scaled like the piece's own property ({@code statScale}, mid roll), by the share and the fitting's quality.
     * Only stat lines carry over: a property's rules and relic modifiers stay with pieces made of the material.
     */
    public Applied apply(ArtifactKind kind, Map<String, Double> numbers, Map<String, Double> stats,
                         java.util.function.Function<String, com.jams.relicforge.core.artifact.ArtifactProperty> property,
                         double statScale, String element, String own) {
        Applied a = lean(kind, numbers, stats);
        if (property == null) return a;
        Map<String, Double> s = new LinkedHashMap<>(a.stats());
        java.util.Set<String> carried = new java.util.HashSet<>();
        for (Fitting f : fittings) {
            var prop = property.apply(f.material());
            if (prop == null || prop.isEmpty() || prop.id().equals(own)) continue;
            // Two fittings of one material carry its property once, from the better.
            if (!carried.add(prop.id())) continue;
            double q = f.quality();
            for (Fitting g : fittings) {
                var other = property.apply(g.material());
                if (other != null && other.id().equals(prop.id())) q = Math.max(q, g.quality());
            }
            for (var line : prop.stats()) {
                double scale = statScale * FITTING_PROPERTY * q;
                // An attribute rounds to whole points, and a share too small for one adds none (never a free +1).
                double v = com.jams.relicforge.core.artifact.StatLine.isAttribute(line.stat())
                        ? Math.round((line.min() + line.max()) / 2 * scale) : line.value(0.5, scale);
                add(s, line.resolve(element == null ? "" : element), v);
            }
        }
        return new Applied(a.numbers(), s);
    }

    private Applied lean(ArtifactKind kind, Map<String, Double> numbers, Map<String, Double> stats) {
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
            // Q17 A: the shape leans one stat a little, scaled by quality (a default shape leans nothing)
            FittingShape.Shape shape = f.shape().isEmpty() ? null : FittingShape.get(f.slot(), f.shape());
            if (shape != null && !shape.stat().isEmpty()) add(s, shape.stat(), shape.lean() * q);
        }
        if (assembled) {
            int empty = 0;
            for (FittingSlot slot : FittingSlot.of(kind)) if (fitting(slot) == null) empty++;
            if (empty > 0) {
                if (kind.armor()) scale(n, "armor", 1 - EMPTY_SLOT * empty, false);
                else scale(n, "damage", 1 - EMPTY_SLOT * empty, false);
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
