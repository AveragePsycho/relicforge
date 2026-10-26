package com.jams.relicforge.core.plenum;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A Stoker's body (design 3.4): an ordinary Facsimile body dressed for the plant, in the parts only the plant's staff are
 * made of (the "level:plenum" pool: tools/gen_plenum_staff.py): a heat-shield head, tongs or a shovel for hands, soot for
 * skin, and one or two pieces of kit on its back or chest. Pure.
 */
public final class StokerBodies {
    private StokerBodies() {}

    public static final String TAG = BodyGenerator.LEVEL_TAG + "plenum";

    /** {@code g} dressed as a Stoker; unchanged where the pool has none of the plant's parts. */
    public static BodyGenome dress(BodyPool pool, BodyGenome g, long seed) {
        return dress(pool, g, seed, TAG);
    }

    /**
     * {@code g} dressed in the staff parts gated to {@code tag} (a level tag: the plant's, the Interstice's Splicers'):
     * a head, a tool in each hand, its legs where the pool has some (two-legged bodies only), its skin, and a piece or two
     * of kit. Unchanged where the pool has none.
     */
    public static BodyGenome dress(BodyPool pool, BodyGenome g, long seed, String tag) {
        SeededRandom r = new SeededRandom(seed);
        List<String> heads = ids(pool, BodyPart.Slot.HEAD, tag), arms = ids(pool, BodyPart.Slot.ARM, tag), skins = ids(pool, BodyPart.Slot.SKIN, tag),
                legs = ids(pool, BodyPart.Slot.LEG, tag);
        BodyGenome out = g;
        if (!legs.isEmpty() && out.legL() != null && out.legR() != null) out = out.withLegs(legs.get(r.nextInt(legs.size())), out.gait());
        if (!heads.isEmpty()) out = out.withHead(heads.get(r.nextInt(heads.size())));
        if (!arms.isEmpty() && out.armL() != null && out.armR() != null) {
            // One tool in each hand, the same or a pair.
            String a = arms.get(r.nextInt(arms.size())), b = r.chance(0.5) ? a : arms.get(r.nextInt(arms.size()));
            out = out.withArms(a, b);
        }
        if (!skins.isEmpty()) {
            String skin = skins.get(r.nextInt(skins.size()));
            out = new BodyGenome(out.seed(), out.plan(), out.torso(), out.segments(), out.head(), out.armL(), out.armR(), out.legL(),
                    out.legR(), out.growths(), skin, out.gait(), out.quirks(), out.scale(), out.tint(), out.fixtures());
        }
        List<BodyPart> kit = BodyGenerator.fixtures(pool, tag);
        int pieces = kit.isEmpty() ? 0 : r.chance(0.35) ? 2 : 1;
        for (int i = 0; i < pieces; i++) {
            BodyGenome worn = BodyGenerator.withFixture(pool, out, kit.get(r.nextInt(kit.size())).id(), r.fork("kit" + i));
            if (worn != null) out = worn;
        }
        return out;
    }

    /** The plant's own parts in a slot, in id order. */
    static List<String> ids(BodyPool pool, BodyPart.Slot slot, String tag) {
        List<String> out = new ArrayList<>();
        for (BodyPart p : pool.parts(slot)) if (p.requiresAny().contains(tag)) out.add(p.id());
        out.sort(null);
        return out;
    }
}
