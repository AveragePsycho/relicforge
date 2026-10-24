package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.beast.BeastSpec;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * The Bound Beast (cornerstone idea 29): a beast lives in the relic. Each cast draws another tail of its cloak round
 * you (faster, harder-hitting, tougher with every tail); sneak-cast lets the cloak go. Past the tails your bond lets you
 * hold safely the beast pulls, and when the pull fills it takes the body for a few seconds and rampages. The bond is
 * trust (core.beast.BeastBond): food from your pack, kills made cloaked, and meeting it once a day in the relic's own
 * space, where you sit with it or fight it to a standstill. From Fabled, four tails or more put you in the beast's
 * form (bigger, sweeping claws). At Mythic, sneak-cast with no cloak lets it out to fight beside you as itself.
 *
 * <p>Only the {@code bound_beast} delivery binds it ({@code rite:bound_beast}), so it is always cast. Standing alone
 * it gives one more tail.
 */
public final class BoundBeastRite implements RiteKind {
    public static final String ID = "bound_beast";
    public static final String DELIVERY = "bound_beast";
    /** The modifier: trust comes half again as fast and the beast pulls less. */
    public static final String TAMED = "tamed";
    /** The motif: struck, now and then the beast answers with a burst of strength and a lunge. */
    public static final String RAMPAGE = "rampage";
    /** The payload: claws rake what it hits and tear its armour. */
    public static final String BEAST_CLAW = "beast_claw";

    static final int[] TAILS = {1, 1, 1, 5, 9};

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
        int t = ctx.tier();
        int tails = Math.min(9, TAILS[t] + (ctx.standsAlone() ? 1 : 0));
        return Rite.of(ID, Rite.CAST, "tails", tails, "form", ctx.rarity().atLeast(Rarity.FABLED), "partner", ctx.rarity() == Rarity.MYTHIC,
                "tamed", ctx.has(TAMED));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String trigger, double refDamage) {
        BeastSpec s = BeastSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cloak", s.maxTails(), Math.round(BeastSpec.SPEED * 100), Math.round(BeastSpec.DAMAGE * 100)));
        out.add(SignatureText.Line.rite(ID + ".strain"));
        out.add(SignatureText.Line.rite(ID + ".trust"));
        if (s.form()) out.add(SignatureText.Line.rite(ID + ".form", BeastSpec.FORM_TAILS));
        if (s.partner()) out.add(SignatureText.Line.rite(ID + ".partner", BeastSpec.PARTNER_SECONDS));
        if (s.tamed()) out.add(SignatureText.Line.rite(ID + ".tamed"));
        return out;
    }

    /** What a press does: cast draws a tail; sneak-cast lets the cloak go, or (Mythic, no cloak) lets the beast out. */
    public static final String DRAW = "draw", RELEASE = "release", LOOSE = "loose", RECALL = "recall";

    /**
     * A bound beast relic's actions now (core.cast.CastBindings).
     *
     * @param cloaked the cloak is on
     * @param partner the relic lets the beast out (Mythic)
     * @param out     the beast is out as itself
     */
    public static List<CastBindings.Action> actions(boolean cloaked, boolean partner, boolean out) {
        List<CastBindings.Action> list = new ArrayList<>();
        if (out) {
            list.add(CastBindings.Action.of(RECALL, 3, CastBindings.Input.CAST));
            return list;
        }
        list.add(CastBindings.Action.of(DRAW, 3, CastBindings.Input.CAST));
        if (cloaked) list.add(CastBindings.Action.of(RELEASE, 3, CastBindings.Input.SNEAK_CAST));
        else if (partner) list.add(CastBindings.Action.of(LOOSE, 3, CastBindings.Input.SNEAK_CAST));
        return list;
    }

    private static final List<String> TITLE = List.of("Cage", "Hide", "Seal", "Pelt", "Tail", "Den");
    private static final List<String> OF = List.of("the Nine Tails", "Old Hunger", "the Sealed Beast", "the Pact", "Bared Teeth", "the Kept Wild");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
