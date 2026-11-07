package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Relic forging rework step 2 (R9 A, R10 A): a relic's faces at the Jeweller's Bench and the recut.
 *
 * <p>A relic's faces are its minor parts, each glinting with its own: motifs, then modifiers, then its boon and its
 * trigger ({@link #faces}). Only a motif or modifier of a relic with a delivery can be recut; the delivery, elements,
 * payloads, boon, trigger and rank traits never are. A recut swaps that one part for another drawn from a fresh seed
 * under the same rule every roll follows: it must fit the tags the rest of the relic gives ({@link #apply}). Its name,
 * signature and rank stay.
 */
public final class Recut {
    private Recut() {}

    /** One face: the part it glints with ("motif", "modifier", "boon" or "trigger") and whether it can be recut. */
    public record Face(String axis, String id, boolean recuttable) {
        public String key() {
            return axis + ":" + id;
        }
    }

    /** The faces of {@code g}, at most {@link FacetGame#MAX_FACES}. */
    public static List<Face> faces(RelicGenome g) {
        List<Face> out = new ArrayList<>();
        boolean delivered = g.hasDelivery();
        for (String m : g.motifs()) out.add(new Face("motif", m, delivered));
        for (String m : g.modifiers()) out.add(new Face("modifier", m, delivered));
        if (!g.boon().isEmpty()) out.add(new Face("boon", g.boon(), false));
        if (!g.trigger().isEmpty()) out.add(new Face("trigger", g.trigger(), false));
        return out.size() > FacetGame.MAX_FACES ? List.copyOf(out.subList(0, FacetGame.MAX_FACES)) : out;
    }

    public static boolean[] recuttable(List<Face> faces) {
        boolean[] out = new boolean[faces.size()];
        for (int i = 0; i < faces.size(); i++) out[i] = faces.get(i).recuttable();
        return out;
    }

    /** The part recut, stored on the work as "axis:index" (index within that axis's list), or "" for none. */
    public static String mark(List<Face> faces, int face) {
        if (face < 0 || face >= faces.size() || !faces.get(face).recuttable()) return "";
        Face f = faces.get(face);
        int index = 0;
        for (int i = 0; i < face; i++) if (faces.get(i).axis().equals(f.axis())) index++;
        return f.axis() + ":" + index;
    }

    /**
     * {@code g} with the part {@code mark} names rerolled from {@code seed}. Unchanged when the mark is empty or
     * stale, or nothing else fits.
     */
    public static RelicGenome apply(RelicGenome g, AxisPool pool, String mark, long seed) {
        if (mark == null || mark.isEmpty() || !g.hasDelivery()) return g;
        String[] p = mark.split(":");
        if (p.length != 2) return g;
        AxisType axis = p[0].equals("motif") ? AxisType.MOTIF : p[0].equals("modifier") ? AxisType.MODIFIER : null;
        int index;
        try {
            index = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            return g;
        }
        List<String> motifs = new ArrayList<>(g.motifs()), modifiers = new ArrayList<>(g.modifiers());
        List<String> list = axis == AxisType.MOTIF ? motifs : axis == AxisType.MODIFIER ? modifiers : null;
        if (list == null || index < 0 || index >= list.size()) return g;
        String old = list.remove(index);
        // The tags the rest of the relic gives, as the generator would have built them.
        Set<String> tags = new LinkedHashSet<>();
        for (String r : g.roles()) pool.get(AxisType.ROLE, r).ifPresent(e -> tags.addAll(e.provides()));
        pool.get(AxisType.DELIVERY, g.delivery()).ifPresent(e -> tags.addAll(e.provides()));
        if (g.hasForm()) pool.get(AxisType.FORM, g.form()).ifPresent(e -> tags.addAll(e.provides()));
        if (!g.trigger().isEmpty()) pool.get(AxisType.TRIGGER, g.trigger()).ifPresent(e -> tags.addAll(e.provides()));
        for (String s : g.payloads()) pool.get(AxisType.PAYLOAD, s).ifPresent(e -> tags.addAll(e.provides()));
        for (String s : motifs) pool.get(AxisType.MOTIF, s).ifPresent(e -> tags.addAll(e.provides()));
        for (String s : modifiers) pool.get(AxisType.MODIFIER, s).ifPresent(e -> tags.addAll(e.provides()));
        for (String s : g.elements()) pool.get(AxisType.ELEMENT, s).ifPresent(e -> tags.addAll(e.provides()));
        List<AxisEntry> open = new ArrayList<>();
        for (AxisEntry e : pool.entries(axis)) {
            if (e.id().equals(old) || list.contains(e.id()) || e.weight() <= 0 || !e.fits(g.rarity(), tags)) continue;
            if (!e.origin().isEmpty()) continue; // an origin's entry only comes from its own place
            open.add(e);
        }
        AxisEntry pick = new SeededRandom(Seeds.combine(seed, Seeds.ofString("recut"))).pickWeighted(open, AxisEntry::weight);
        if (pick == null) return g;
        list.add(index, pick.id());
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(), motifs, modifiers,
                g.elements(), g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), g.rank());
    }
}
