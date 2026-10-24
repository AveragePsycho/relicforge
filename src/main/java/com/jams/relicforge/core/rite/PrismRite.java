package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.prism.PrismSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * The Prism (cornerstone idea 28): the relic soaks up sunlight by day and keeps it, and a cast spends it as a beam that
 * burns along its length. From Fabled you set prisms down (sneak-cast where you look, or on an ally, where they aim it):
 * a beam passing into one leaves along the prism's aim, bent, split several ways or focused stronger, so a network of
 * prisms carries light round corners (core.prism.PrismOptics). Crystals set into the relic change the light (core.prism
 * .PrismLight): heat sets alight, healing mends allies it passes, blinding blinds. Night makes you ration. At Mythic,
 * looking straight up, a sneak-cast with the relic near full calls noon down round you.
 *
 * <p>Only the {@code prism} delivery binds it ({@code rite:prism}), so it is always cast. Standing alone, it holds half
 * again as much light and soaks it up faster.
 */
public final class PrismRite implements RiteKind {
    public static final String ID = "prism";
    public static final String DELIVERY = "prism";
    /** The modifier: wider beams, a fourth split arm, cheaper beams. */
    public static final String WIDE_LENS = "wide_lens";
    /** The motif: the relic's casts now and then throw off two thin rays of light beside them. */
    public static final String PRISMATIC = "prismatic";
    /** The payload: what it hits is dazzled, and takes more from beams for a while. */
    public static final String GLARE = "glare";

    static final int[] CAPACITY = {100, 100, 100, 140, 200};
    static final double[] GAIN = {2, 2, 2, 3, 4};
    static final int[] PRISMS = {0, 0, 0, 4, 6};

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
        boolean alone = ctx.standsAlone();
        boolean wide = ctx.has(WIDE_LENS);
        return Rite.of(ID, Rite.CAST, "capacity", (int) Math.round(CAPACITY[t] * (alone ? 1.5 : 1)), "gain", GAIN[t] * (alone ? 1.5 : 1),
                "cost", wide ? 8 : 10, "beam_share", 0.8 + 0.1 * t, "prisms", PRISMS[t], "noon", ctx.rarity() == Rarity.MYTHIC, "wide", wide);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        PrismSpec s = PrismSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".soak", s.capacity(), AtlasRite.num(s.gain())));
        out.add(SignatureText.Line.rite(ID + ".beam", s.cost(), AtlasRite.num(refDamage * s.beamShare()), AtlasRite.num(PrismSpec.RANGE)));
        out.add(SignatureText.Line.rite(ID + ".lenses"));
        if (s.prisms() > 0) out.add(SignatureText.Line.rite(ID + ".prisms", s.prisms(), s.splitArms()));
        if (s.noon()) out.add(SignatureText.Line.rite(ID + ".noon", Math.round(PrismSpec.NOON_NEEDS * 100), PrismSpec.NOON_SECONDS));
        if (s.wide()) out.add(SignatureText.Line.rite(ID + ".wide"));
        return out;
    }

    /** What a press does: cast fires a beam; sneak-cast sets a prism (Fabled), or calls noon looking straight up (Mythic). */
    public static final String BEAM = "beam", PLACE = "place", NOON = "noon";

    /**
     * A prism relic's actions now (core.cast.CastBindings).
     *
     * @param prisms the relic sets prisms (Fabled)
     * @param upward a Mythic relic whose bearer looks straight up
     */
    public static List<CastBindings.Action> actions(boolean prisms, boolean upward) {
        List<CastBindings.Action> out = new ArrayList<>();
        out.add(CastBindings.Action.of(BEAM, 3, CastBindings.Input.CAST));
        if (upward) out.add(CastBindings.Action.of(NOON, 3, CastBindings.Input.SNEAK_CAST));
        else if (prisms) out.add(CastBindings.Action.of(PLACE, 3, CastBindings.Input.SNEAK_CAST));
        return out;
    }

    private static final List<String> TITLE = List.of("Prism", "Lens", "Heliograph", "Sunglass", "Facet", "Burning Glass");
    private static final List<String> OF = List.of("High Noon", "the Kept Sun", "Seven Colours", "the Long Day", "Daybreak", "Refraction");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
