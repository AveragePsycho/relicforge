package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.withheld.ConfiscationRules;

import java.util.ArrayList;
import java.util.List;

/**
 * Confiscation (Withheld Index S2, the Renovation's suite): a cast at a creature takes one thing it has (its best potion
 * effect, its kind's trait, the use of what it holds; core.withheld.ConfiscationRules#pick) for 30 to 60 s and puts it
 * on the bearer's Lost Property shelf. A sneak-cast at nothing reissues the newest thing on the shelf to the bearer; from
 * Fabled a sneak-cast at a creature returns it to an owner as a hurtful version; at Mythic a sneak-cast at nothing with
 * a full shelf is the Amnesty: everything on it handed out at once to everyone near on your side.
 *
 * <p>Only the {@code confiscate} delivery binds it, and that carries the suite's withheld origin.
 */
public final class ConfiscationRite implements RiteKind {
    public static final String ID = "confiscation";
    public static final String DELIVERY = "confiscate";
    /** Cast actions. */
    public static final String TAKE = "conf_take", REISSUE = "conf_reissue", RETURN = "conf_return", AMNESTY = "conf_amnesty";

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
        return Rite.of(ID, Rite.CAST, "slots", ConfiscationRules.slots(t, ctx.standsAlone()), "held", ConfiscationRules.heldTicks(t) / 20.0,
                "returns", t >= 1, "amnesty", t >= 2, "share", 0.4 + 0.1 * t);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".take", AtlasRite.num(rite.num("held", 30)), rite.integer("slots", 2)));
        out.add(SignatureText.Line.rite(ID + ".reissue", AtlasRite.num(ConfiscationRules.REISSUE_TICKS / 20.0)));
        if (rite.flag("returns")) out.add(SignatureText.Line.rite(ID + ".return", AtlasRite.num(refDamage * rite.num("share", 0.5))));
        if (rite.flag("amnesty")) out.add(SignatureText.Line.rite(ID + ".amnesty", AtlasRite.num(ConfiscationRules.AMNESTY_REACH)));
        out.add(SignatureText.Line.rite(ID + ".auction"));
        return out;
    }

    /**
     * A Confiscation relic's actions now (core.cast.CastBindings).
     *
     * @param aimed   the bearer aims at a creature
     * @param stocked the shelf has something on it
     * @param returns the relic can return things to an owner (Fabled)
     * @param amnesty the shelf is full and the relic can call an Amnesty (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean aimed, boolean stocked, boolean returns, boolean amnesty) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (aimed) {
            out.add(CastBindings.Action.of(TAKE, 3, CastBindings.Input.CAST));
            if (stocked && returns) out.add(CastBindings.Action.of(RETURN, 3, CastBindings.Input.SNEAK_CAST));
        } else if (stocked) {
            out.add(CastBindings.Action.of(REISSUE, 3, CastBindings.Input.CAST));
            if (amnesty) out.add(CastBindings.Action.of(AMNESTY, 3, CastBindings.Input.SNEAK_CAST));
        }
        return out;
    }

    private static final List<String> TITLE = List.of("Clerk", "Lost Property", "Pound", "Docket", "Cage", "Counter");
    private static final List<String> OF = List.of("Unclaimed Things", "the Ticket", "Seized Goods", "the Shelf", "Amnesty", "Forfeits");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
