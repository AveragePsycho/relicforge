package com.jams.relicforge.core.workshop;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Assemblies Q17 A ("One bench for every forged piece"): each fitting gets a shape, chosen on its station from three or
 * four per slot. The shape changes how the piece looks (models are built from the parts, Q18 A) and leans one stat a
 * little, never by more than the fitting's quality does. A fitting made before shapes existed reads as its slot's
 * default, the first listed (Q20 A), and leans nothing.
 */
public final class FittingShape {
    private FittingShape() {}

    /** One shape: its id and the small stat it leans (stat key, amount at full quality), or none. */
    public record Shape(String id, String stat, double lean) {}

    private static final Map<FittingSlot, List<Shape>> SHAPES = new LinkedHashMap<>();

    static {
        SHAPES.put(FittingSlot.GUARD, List.of(new Shape("cross", "", 0), new Shape("swept", "reactive_recovery", 0.02),
                new Shape("disc", "resistance", 0.01), new Shape("bar", "knockback_res", 0.02)));
        SHAPES.put(FittingSlot.GRIP, List.of(new Shape("plain", "", 0), new Shape("ridged", "attack_speed", 0.02),
                new Shape("cord", "stamina_regen", 0.02)));
        SHAPES.put(FittingSlot.POMMEL, List.of(new Shape("wheel", "", 0), new Shape("cube", "crit_damage", 0.02),
                new Shape("lobed", "armor_pen", 0.02)));
        SHAPES.put(FittingSlot.HAFT, List.of(new Shape("straight", "", 0), new Shape("banded", "melee_damage", 0.02),
                new Shape("knotted", "attack_speed", 0.02)));
        SHAPES.put(FittingSlot.WRAP, List.of(new Shape("plain", "", 0), new Shape("ridged", "attack_speed", 0.02),
                new Shape("cord", "stamina_regen", 0.02)));
        SHAPES.put(FittingSlot.PADDING, List.of(new Shape("quilted", "", 0), new Shape("felt", "health_regen", 0.02),
                new Shape("fur", "status_resist", 0.02)));
        SHAPES.put(FittingSlot.STRAPS, List.of(new Shape("buckled", "", 0), new Shape("laced", "move_speed", 0.01),
                new Shape("riveted", "resistance", 0.01)));
        SHAPES.put(FittingSlot.GEM, List.of(new Shape("round", "", 0), new Shape("square", "element_power", 0.01),
                new Shape("marquise", "crit_chance", 0.01)));
        SHAPES.put(FittingSlot.INLAY, List.of(new Shape("line", "", 0), new Shape("scroll", "element_power", 0.01),
                new Shape("runic", "mana_regen", 0.02)));
    }

    /** The shapes a slot offers, its default first; none for relic fittings. */
    public static List<Shape> of(FittingSlot slot) {
        return SHAPES.getOrDefault(slot, List.of());
    }

    /** The slot's default shape id ("" for a slot with none). */
    public static String fallback(FittingSlot slot) {
        List<Shape> s = of(slot);
        return s.isEmpty() ? "" : s.get(0).id();
    }

    /** The shape {@code id} of {@code slot}, or the slot's default (null for a slot with none). */
    public static Shape get(FittingSlot slot, String id) {
        List<Shape> s = of(slot);
        for (Shape x : s) if (x.id().equals(id)) return x;
        return s.isEmpty() ? null : s.get(0);
    }

    /** The next shape after {@code id} (the station's shape picker cycles). */
    public static String next(FittingSlot slot, String id) {
        List<Shape> s = of(slot);
        if (s.isEmpty()) return "";
        for (int i = 0; i < s.size(); i++) if (s.get(i).id().equals(id)) return s.get((i + 1) % s.size()).id();
        return s.get(0).id();
    }
}
