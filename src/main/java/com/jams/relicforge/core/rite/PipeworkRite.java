package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.PipeworkRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Pipework (Withheld Index S3, the Blind Main's suite): the bearer becomes a plumber of the Plenum. Casts at blocks lay
 * a run of Main-style pipe joint by joint (core.withheld.PipeworkRules); once laid, a cast into its inlet feeds it: the relic's
 * payloads spray out of every outlet, harder for the pressure the capped run built up. A sneak-cast turns the valve:
 * steam scalds the whole run. From Fabled the run has tees and riding (feed it standing at the inlet to be shot out of
 * the last outlet); at Mythic an inlet laid by a Plenum Main taps it, and its pressure builds four times as fast to three times.
 */
public final class PipeworkRite implements RiteKind {
    public static final String ID = "pipework";
    public static final String DELIVERY = "plumb";
    /** Cast actions. */
    public static final String LAY = "pipe_lay", FEED = "pipe_feed", VALVE = "pipe_valve";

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
        return Rite.of(ID, Rite.CAST, "joints", PipeworkRules.joints(t, ctx.standsAlone()), "tees", t >= 1, "riding", t >= 1, "tap", t >= 2,
                "share", 0.5 + 0.1 * t, "steam", 0.1 + 0.03 * t);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".lay", rite.integer("joints", 6)));
        out.add(SignatureText.Line.rite(ID + ".feed", AtlasRite.num(refDamage * rite.num("share", 0.5))));
        out.add(SignatureText.Line.rite(ID + ".pressure"));
        out.add(SignatureText.Line.rite(ID + ".valve", AtlasRite.num(refDamage * rite.num("steam", 0.1))));
        if (rite.flag("tees")) out.add(SignatureText.Line.rite(ID + ".tees"));
        if (rite.flag("tap")) out.add(SignatureText.Line.rite(ID + ".tap"));
        return out;
    }

    /**
     * A Pipework relic's actions now (core.cast.CastBindings).
     *
     * @param atInlet the bearer aims into their run's inlet
     * @param canLay  the bearer aims at a block in reach and the run has joints left
     * @param laid    a run of the bearer's is down (two joints or more)
     */
    public static List<CastBindings.Action> actions(boolean atInlet, boolean canLay, boolean laid) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (laid && atInlet) out.add(CastBindings.Action.of(FEED, 3, CastBindings.Input.CAST));
        else if (canLay) out.add(CastBindings.Action.of(LAY, 3, CastBindings.Input.CAST));
        if (laid) out.add(CastBindings.Action.of(VALVE, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Pipefitter", "Main", "Manifold", "Stopcock", "Flange", "Riser");
    private static final List<String> OF = List.of("the Mains", "Pressure", "the Blind Run", "the Valve", "Backflow", "the Plenum");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
