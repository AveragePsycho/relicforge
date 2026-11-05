package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.RefilingRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Re-filing (Withheld Index S7, Cell Zero's suite): the House's own trick, rooms get swapped. A cast marks a cube as a
 * folder, a second cast another; with both marked, a cast swaps their contents whole (blocks, creatures, items), and the
 * blocks drift back after a while (core.withheld.RefilingRules). A sneak-cast clears the folders. At Mythic, a
 * sneak-cast with none marked is Misfile: the place you aim at is a room of the Lobby for ten seconds, and what's in it
 * is shut in there.
 */
public final class RefileRite implements RiteKind {
    public static final String ID = "refile";
    public static final String DELIVERY = "refile";
    /** Cast actions. */
    public static final String MARK = "folder_mark", SWAP = "folder_swap", CLEAR = "folder_clear", MISFILE = "misfile_room";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        return Rite.of(ID, Rite.CAST, "half", RefilingRules.half(t), "reach", RefilingRules.reach(t) + (ctx.standsAlone() ? 8 : 0),
                "misfile", t >= 2);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int w = rite.integer("half", 1) * 2 + 1;
        out.add(SignatureText.Line.rite(ID + ".mark", w + "x" + w + "x" + w, rite.integer("reach", 16)));
        out.add(SignatureText.Line.rite(ID + ".swap"));
        out.add(SignatureText.Line.rite(ID + ".drift"));
        if (rite.flag("misfile")) out.add(SignatureText.Line.rite(ID + ".misfile"));
        return out;
    }

    /**
     * A Re-filing relic's actions now (core.cast.CastBindings).
     *
     * @param marked  a folder is marked
     * @param both    both folders are marked
     * @param misfile the relic has Misfile (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean marked, boolean both, boolean misfile) {
        List<CastBindings.Action> out = new ArrayList<>();
        out.add(CastBindings.Action.of(both ? SWAP : MARK, 3, CastBindings.Input.CAST));
        if (marked || both) out.add(CastBindings.Action.of(CLEAR, 3, CastBindings.Input.SNEAK_CAST));
        else if (misfile) out.add(CastBindings.Action.of(MISFILE, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Folder", "Drawer", "Index", "Docket", "Ledger", "Clerk");
    private static final List<String> OF = List.of("Cell Zero", "the Misfiled", "Rooms", "the Works", "Triplicate", "Cross-Reference");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
