package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.BallastRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Ballast (Withheld Index S5, the Bathysphere's suite): weight as a resource. A cast floods the bearer's tanks a step
 * toward Heavy, a sneak-cast blows them a step toward Light (core.withheld.BallastRules). Heavy: sink in water and walk
 * the bottom, keep your footing, land in a stomp, slow on land. Light: fall gently, move fast, get thrown a long way.
 * From Fabled a cast at a foe trims it instead (Heavy grounds fliers, Light floats it helpless). At Mythic, a cast at
 * full Heavy lets go Crush Depth: a sphere where everything is Heavy and fliers are crushed.
 */
public final class BallastRite implements RiteKind {
    public static final String ID = "ballast";
    public static final String DELIVERY = "ballast";
    /** Cast actions. */
    public static final String FLOOD = "ballast_flood", BLOW = "ballast_blow", SINK = "ballast_sink", BUOY = "ballast_buoy",
            CRUSH = "ballast_crush";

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
        return Rite.of(ID, Rite.CAST, "range", BallastRules.range(t) + (ctx.standsAlone() && t == 0 ? 1 : 0), "foes", t >= 1,
                "crush", t >= 2, "seconds", 5 + 2 * t, "share", 0.15 + 0.05 * t);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".trim", rite.integer("range", 2)));
        out.add(SignatureText.Line.rite(ID + ".heavy"));
        out.add(SignatureText.Line.rite(ID + ".light"));
        if (rite.flag("foes")) out.add(SignatureText.Line.rite(ID + ".foes", AtlasRite.num(rite.num("seconds", 7))));
        if (rite.flag("crush")) out.add(SignatureText.Line.rite(ID + ".crush", AtlasRite.num(refDamage * rite.num("share", 0.25))));
        return out;
    }

    /**
     * A Ballast relic's actions now (core.cast.CastBindings).
     *
     * @param atFoe      the bearer aims at a foe and the relic trims foes (Fabled)
     * @param crushReady the bearer is at full Heavy and the relic has Crush Depth (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean atFoe, boolean crushReady) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (atFoe) {
            out.add(CastBindings.Action.of(SINK, 3, CastBindings.Input.CAST));
            out.add(CastBindings.Action.of(BUOY, 3, CastBindings.Input.SNEAK_CAST));
            return out;
        }
        out.add(CastBindings.Action.of(crushReady ? CRUSH : FLOOD, 3, CastBindings.Input.CAST));
        out.add(CastBindings.Action.of(BLOW, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Diver", "Bathysphere", "Sounding", "Ballast", "Plumb Line", "Trim");
    private static final List<String> OF = List.of("the Deep", "Fathoms", "the Tanks", "the Reservoir", "Crush Depth", "Dead Weight");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
