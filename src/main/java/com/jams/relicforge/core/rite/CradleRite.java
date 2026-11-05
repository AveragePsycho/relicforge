package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.CradleRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Cat's Cradle (Withheld Index S4, the Unwoven Knot's suite): the bearer strings the room. A cast at a block or a
 * creature ties one end of a strand there; the next cast ties the other (core.withheld.CradleRules). The bearer's side
 * walks on strands; what's strung shares its hits, half carried to the other end. A cast at a strand plucks it (a thrum
 * stuns what's on it); a sneak-cast cuts it (whiplash to both ends, yanked together). From Fabled, three strands or more
 * closing a loop make a figure: a net nothing inside leaves. At Mythic strands stay up until the bearer goes away.
 */
public final class CradleRite implements RiteKind {
    public static final String ID = "cradle";
    public static final String DELIVERY = "cradle";
    /** Cast actions. */
    public static final String TIE = "cradle_tie", PLUCK = "cradle_pluck", CUT = "cradle_cut";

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
        return Rite.of(ID, Rite.CAST, "strands", CradleRules.strands(t, ctx.standsAlone()), "life", CradleRules.life(t),
                "figures", t >= 1, "share", 0.3 + 0.1 * t);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".tie", rite.integer("strands", 2)));
        out.add(SignatureText.Line.rite(ID + ".share"));
        out.add(SignatureText.Line.rite(ID + ".pluck"));
        out.add(SignatureText.Line.rite(ID + ".cut", AtlasRite.num(refDamage * rite.num("share", 0.3))));
        if (rite.flag("figures")) out.add(SignatureText.Line.rite(ID + ".figures"));
        if (rite.integer("life", 600) < 0) out.add(SignatureText.Line.rite(ID + ".bridges"));
        return out;
    }

    /**
     * A Cat's Cradle relic's actions now (core.cast.CastBindings).
     *
     * @param atStrand the bearer aims at one of their strands
     * @param canTie   the bearer aims at a block or a creature in reach
     */
    public static List<CastBindings.Action> actions(boolean atStrand, boolean canTie) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (atStrand) out.add(CastBindings.Action.of(PLUCK, 3, CastBindings.Input.CAST));
        else if (canTie) out.add(CastBindings.Action.of(TIE, 3, CastBindings.Input.CAST));
        if (atStrand) out.add(CastBindings.Action.of(CUT, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Weaver", "Cradle", "Loom", "Figure", "Warp", "Knot");
    private static final List<String> OF = List.of("Strings", "the Strand", "the Interstice", "Tension", "the Thrum", "Loose Ends");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
