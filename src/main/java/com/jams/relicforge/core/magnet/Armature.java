package com.jams.relicforge.core.magnet;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Magnetism's collection (polish P10, audit 02 M7: Jams chose a collected layer): the relic's armature, metal attuned into it one piece at
 * a time on its panel page. Each piece changes its field for good: iron pulls harder, copper reaches further, gold
 * slams harder, netherite holds a charge longer, a lodestone does a little of the first two. Rare holds three pieces,
 * Fabled five, Mythic seven. Magnetism leans on bodies and metal (Nullspace on space and shots); this is where its
 * metal is. Kept on the relic's stack as metal ids in the order attuned. Pure and immutable.
 */
public record Armature(List<Metal> metals) {
    public static final Armature EMPTY = new Armature(List.of());

    public enum Metal {
        IRON("minecraft:iron_ingot", 0.08, 0, 0, 0),
        COPPER("minecraft:copper_ingot", 0, 1, 0, 0),
        GOLD("minecraft:gold_ingot", 0, 0, 0.15, 0),
        NETHERITE("minecraft:netherite_scrap", 0, 0, 0, 3),
        LODESTONE("minecraft:lodestone", 0.12, 0.5, 0, 0);

        /** The item a piece of it costs. */
        public final String item;
        /** Per piece: force (a share more), field (blocks more), slam (a share more of the relic's damage), charge (seconds more). */
        public final double force, field, snap;
        public final int seconds;

        Metal(String item, double force, double field, double snap, int seconds) {
            this.item = item;
            this.force = force;
            this.field = field;
            this.snap = snap;
            this.seconds = seconds;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Metal byId(String id) {
            for (Metal m : values()) if (m.id().equals(id)) return m;
            return null;
        }
    }

    public Armature {
        metals = List.copyOf(metals);
    }

    /** Pieces a relic holds: three, five from Fabled (blocks), seven at Mythic (flip). */
    public static int slots(MagnetSpec spec) {
        return 3 + (spec.blocks() ? 2 : 0) + (spec.flip() ? 2 : 0);
    }

    public int count(Metal m) {
        int n = 0;
        for (Metal x : metals) if (x == m) n++;
        return n;
    }

    /** With one more piece of {@code m}, if there's room for it. */
    public Armature attuned(Metal m, int slots) {
        if (m == null || metals.size() >= slots) return this;
        List<Metal> out = new ArrayList<>(metals);
        out.add(m);
        return new Armature(out);
    }

    /** {@code spec}'s numbers with this armature's pieces worked in. */
    public MagnetSpec arm(MagnetSpec spec) {
        if (metals.isEmpty()) return spec;
        double force = 1, field = 0, snap = 1;
        int seconds = 0;
        for (Metal m : metals) {
            force += m.force;
            field += m.field;
            snap += m.snap;
            seconds += m.seconds;
        }
        return new MagnetSpec(spec.chargeSeconds() + seconds, spec.blockSeconds() + seconds, spec.field() + field, spec.force() * force,
                spec.snapShare() * snap, spec.blocks(), spec.flip(), spec.strong());
    }

    public String encode() {
        StringBuilder b = new StringBuilder();
        for (Metal m : metals) {
            if (b.length() > 0) b.append(',');
            b.append(m.id());
        }
        return b.toString();
    }

    public static Armature decode(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        List<Metal> out = new ArrayList<>();
        for (String s : text.split(",")) {
            Metal m = Metal.byId(s.trim());
            if (m != null) out.add(m);
        }
        return new Armature(out);
    }
}
