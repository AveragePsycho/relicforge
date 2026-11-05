package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.AblativeRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Ablative (Withheld Index S6, the Decommissioned Line's suite): armour that becomes ammunition. A cast bolts a plate
 * on (core.withheld.AblativeRules), from stock stripped off armoured kills. A hit taken breaks a plate instead of most of
 * the damage, and the plate flies at whoever struck. A sneak-cast sheds every plate as one volley at the foes in front.
 * At Mythic, a cast with every plate on is Full Plating: ten seconds as a walking fortress, then every plate goes.
 */
public final class AblativeRite implements RiteKind {
    public static final String ID = "ablative";
    public static final String DELIVERY = "ablative";
    /** Cast actions. */
    public static final String BOLT = "plate_bolt", SHED = "plate_shed", FULL = "full_plating";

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
        return Rite.of(ID, Rite.CAST, "plates", AblativeRules.plates(t, ctx.standsAlone()), "full", t >= 2, "share", 0.3 + 0.1 * t);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".bolt", rite.integer("plates", 2)));
        out.add(SignatureText.Line.rite(ID + ".break", AtlasRite.num(refDamage * rite.num("share", 0.3))));
        out.add(SignatureText.Line.rite(ID + ".shed"));
        out.add(SignatureText.Line.rite(ID + ".stock"));
        if (rite.flag("full")) out.add(SignatureText.Line.rite(ID + ".full"));
        return out;
    }

    /**
     * An Ablative relic's actions now (core.cast.CastBindings).
     *
     * @param canBolt     a socket is free and there's stock
     * @param plated      a plate is on
     * @param fullPlating every plate is on and the relic has Full Plating (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean canBolt, boolean plated, boolean fullPlating) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (fullPlating) out.add(CastBindings.Action.of(FULL, 3, CastBindings.Input.CAST));
        else if (canBolt) out.add(CastBindings.Action.of(BOLT, 3, CastBindings.Input.CAST));
        if (plated) out.add(CastBindings.Action.of(SHED, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Prototype", "Bulkhead", "Plating", "Jig", "Rivet", "Carapace");
    private static final List<String> OF = List.of("the Line", "Spall", "Shrapnel", "the Press", "Scrap", "the Works");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
