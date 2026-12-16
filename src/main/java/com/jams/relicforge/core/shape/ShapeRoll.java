package com.jams.relicforge.core.shape;

import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which shapes a {@code metamorph} relic carries. They come from its seed when it is made, so they can't be rerolled:
 * Uncommon 1, Rare 2, Fabled 3, Mythic 4 (and a Mythic one can also let the whole body go, {@link Shape#APEX}).
 * The first is always an arms shape. Each pick leans towards shapes whose Facsimile parts share the relic's axes,
 * read through the parts' own affinity lists backwards: a shred relic tends to grow blades or claws, an earth relic a
 * carapace, a pull relic a whip. Slots the relic has no shape in yet are favoured, so a Rare one usually has
 * something besides arms.
 */
public final class ShapeRoll {
    private ShapeRoll() {}

    public static final String DELIVERY = "metamorph";

    /** How many shapes a relic of {@code rarity} carries. */
    public static int count(Rarity rarity) {
        return switch (rarity) {
            case COMMON, UNCOMMON -> 1;
            case RARE -> 2;
            case FABLED -> 3;
            case MYTHIC -> 4;
        };
    }

    /** Whether the relic can let the whole body go. */
    public static boolean hasApex(RelicGenome g) {
        return g.rarity() == Rarity.MYTHIC;
    }

    /** The relic's axes as affinity keys: its delivery, payloads, motifs and modifiers by id, its elements as element:id. */
    public static Set<String> keys(RelicGenome g) {
        Set<String> k = new HashSet<>();
        k.add(g.delivery());
        k.addAll(g.payloads());
        k.addAll(g.motifs());
        k.addAll(g.modifiers());
        for (String e : g.elements()) k.add("element:" + e);
        return k;
    }

    /** How many of the relic's keys this shape's parts list (each part's affinity counted once per key). */
    public static int matches(Shape s, Set<String> keys, BodyPool pool) {
        Set<String> aff = new HashSet<>();
        for (String[] p : s.parts()) {
            pool.get(BodyPart.Slot.byId(p[0]), p[1]).ifPresent(part -> aff.addAll(part.affinity()));
        }
        int n = 0;
        for (String a : aff) if (keys.contains(a)) n++;
        return n;
    }

    /** The relic's shapes in the order rolled (first is arms). Empty for any other delivery. */
    public static List<Shape> roll(RelicGenome g, BodyPool pool) {
        return roll(g, pool, false);
    }

    /**
     * As {@link #roll(RelicGenome, BodyPool)}; {@code bloom} (the relic carries a Bloom strain's entry) lets the Bloom's
     * four shapes in too, three times as likely as any other.
     */
    public static List<Shape> roll(RelicGenome g, BodyPool pool, boolean bloom) {
        if (!g.delivery().equals(DELIVERY)) return List.of();
        SeededRandom r = new SeededRandom(Seeds.combine(g.seed(), Seeds.ofString("metamorph/shapes")));
        Set<String> keys = keys(g);
        List<Shape> out = new ArrayList<>();
        Set<Shape.Slot> have = EnumSet.noneOf(Shape.Slot.class);
        int n = count(g.rarity());
        for (int i = 0; i < n; i++) {
            List<Shape> options = new ArrayList<>();
            for (Shape s : Shape.values()) {
                if (out.contains(s) || (i == 0 && s.slot != Shape.Slot.ARMS) || (s.bloom() && !bloom)) continue;
                options.add(s);
            }
            if (options.isEmpty()) break;
            boolean first = i == 0;
            Shape pick = r.pickWeighted(options, s -> {
                int w = 4 + 6 * matches(s, keys, pool);
                if (s.bloom()) w *= 3;
                if (!first && !have.contains(s.slot)) w = w * 3 / 2;
                // Only one way of seeing so far: it shouldn't crowd out the rest.
                if (s.slot == Shape.Slot.SENSES) w = Math.max(1, w * 2 / 3);
                return w;
            });
            out.add(pick);
            have.add(pick.slot);
        }
        return List.copyOf(out);
    }
}
