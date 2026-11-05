package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.RiggingRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Rigging (Withheld Index S1, the Dome Footing's suite): the sky is a fly loft and the bearer has the ropes. A cast at a
 * creature drops a line on it from above (the roof, under one) and hoists it, under the counterweight rule: what weighs
 * more than the bearer and their sandbags takes the bearer up instead. A cast at nothing drops a sandbag, a spare
 * counterweight that also lands on what's under it. A sneak-cast lets every line go at once. Rare one line, Fabled three,
 * Mythic the Flown Set: a sneak-cast at the ground with no lines up lifts a block of it and drops it.
 *
 * <p>Only the {@code rigging} delivery binds it, and that carries the suite's withheld origin.
 */
public final class RiggingRite implements RiteKind {
    public static final String ID = "rigging";
    public static final String DELIVERY = "rigging";
    /** Cast actions. */
    public static final String HOIST = "rig_hoist", SANDBAG = "rig_sandbag", LET_GO = "rig_let_go", FLOWN_SET = "rig_flown_set";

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
        return Rite.of(ID, Rite.CAST, "lines", RiggingRules.lines(t, ctx.standsAlone()), "height", RiggingRules.HOIST_HEIGHT + 2 * t,
                "hold", RiggingRules.LINE_HOLD / 20.0, "share", 0.3 + 0.1 * t, "flown_set", t >= 2);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".hoist", AtlasRite.num(rite.num("height", 6)), AtlasRite.num(rite.num("hold", 10)), rite.integer("lines", 1)));
        out.add(SignatureText.Line.rite(ID + ".counterweight"));
        out.add(SignatureText.Line.rite(ID + ".sandbag", AtlasRite.num(refDamage * rite.num("share", 0.3))));
        out.add(SignatureText.Line.rite(ID + ".let_go"));
        if (rite.flag("flown_set")) out.add(SignatureText.Line.rite(ID + ".flown_set"));
        return out;
    }

    /**
     * A Rigging relic's actions now (core.cast.CastBindings).
     *
     * @param aimed   the bearer aims at a creature
     * @param hanging lines of theirs are up
     * @param flown   the relic can lift the Flown Set (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean aimed, boolean hanging, boolean flown) {
        List<CastBindings.Action> out = new ArrayList<>();
        out.add(CastBindings.Action.of(aimed ? HOIST : SANDBAG, 3, CastBindings.Input.CAST));
        if (hanging) out.add(CastBindings.Action.of(LET_GO, 3, CastBindings.Input.SNEAK_CAST));
        else if (flown) out.add(CastBindings.Action.of(FLOWN_SET, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Flyman", "Fly Loft", "Grid", "Batten", "Counterweight", "Pin Rail");
    private static final List<String> OF = List.of("the Lines", "the Loft", "Dead Hang", "the Sandbags", "the Rail", "Equal Weight");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
