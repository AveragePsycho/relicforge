package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.magnet.MagnetSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * Magnetism (cornerstone idea 27): charge creatures north (cast) or south (sneak-cast). Opposites pull together and
 * slam into each other, likes fly apart; iron worn makes a creature far more magnetic. You can carry a pole yourself
 * (the panel, or a cast at nothing), so fields move you too: pulled along to what you charged opposite, flung off a foe
 * charged like you; your shots bend toward opposites, and shots from a like-charged foe swerve away. From Fabled blocks
 * take charges too (metal ones strongly) and lodestones near you make fields of their own; at Mythic a sneak-cast at
 * nothing flips every pole round you, and charges every foe there like you, so they all fly off.
 *
 * <p>Only the {@code polarity} delivery binds it ({@code rite:magnetism}), so it is always cast. Standing alone, its
 * field reaches further and pulls harder.
 */
public final class MagnetismRite implements RiteKind {
    public static final String ID = "magnetism";
    public static final String DELIVERY = "polarity";
    /** The modifier: harder, wider fields that last longer. */
    public static final String FIELD_STRENGTH = "field_strength";
    /** The motif: what the relic's casts hit is charged opposite to its bearer for a moment (or pulled toward them). */
    public static final String ATTRACTION = "attraction";
    /** The payload: what it hits is charged opposite to the caster's pole (north if they carry none). */
    public static final String POLARIZE = "polarize";

    static final int[] CHARGE_SECONDS = {8, 8, 10, 12, 15};
    static final double[] FIELD = {7, 7, 8, 10, 12};
    static final double[] FORCE = {0.45, 0.45, 0.5, 0.6, 0.75};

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
        boolean strong = ctx.has(FIELD_STRENGTH);
        double field = FIELD[t] + (alone ? 2 : 0) + (strong ? 3 : 0);
        double force = FORCE[t] * (alone ? 1.25 : 1) * (strong ? 1.5 : 1);
        int seconds = (int) Math.round(CHARGE_SECONDS[t] * (strong ? 1.5 : 1));
        return Rite.of(ID, Rite.CAST, "charge_seconds", seconds, "block_seconds", seconds * 3, "field", field, "force", Math.round(force * 100) / 100.0,
                "snap_share", 0.5 + 0.05 * t, "blocks", ctx.rarity().atLeast(Rarity.FABLED), "flip", ctx.rarity() == Rarity.MYTHIC, "strong", strong);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        MagnetSpec s = MagnetSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".charge", s.chargeSeconds(), AtlasRite.num(s.field())));
        out.add(SignatureText.Line.rite(ID + ".snap", AtlasRite.num(refDamage * s.snapShare())));
        out.add(SignatureText.Line.rite(ID + ".yours"));
        out.add(SignatureText.Line.rite(ID + ".iron"));
        if (s.blocks()) out.add(SignatureText.Line.rite(ID + ".blocks", s.blockSeconds(), MagnetSpec.LODESTONE_REACH));
        if (s.flip()) out.add(SignatureText.Line.rite(ID + ".flip", AtlasRite.num(MagnetSpec.FLIP_RADIUS)));
        if (s.strong()) out.add(SignatureText.Line.rite(ID + ".strong"));
        return out;
    }

    /** With something aimed at: cast charges it north, sneak-cast south. At nothing: cast turns your own pole, sneak-cast flips the area (Mythic). */
    public static final String NORTH = "north", SOUTH = "south", SELF = "self", FLIP = "flip";

    /**
     * A magnetism relic's actions now (core.cast.CastBindings).
     *
     * @param aimed the bearer aims at something to charge
     * @param flip  the relic can flip an area's poles (Mythic)
     */
    public static List<CastBindings.Action> actions(boolean aimed, boolean flip) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (aimed) {
            out.add(CastBindings.Action.of(NORTH, 3, CastBindings.Input.CAST));
            out.add(CastBindings.Action.of(SOUTH, 3, CastBindings.Input.SNEAK_CAST));
        } else {
            out.add(CastBindings.Action.of(SELF, 3, CastBindings.Input.CAST));
            if (flip) out.add(CastBindings.Action.of(FLIP, 3, CastBindings.Input.SNEAK_CAST));
        }
        return out;
    }

    private static final List<String> TITLE = List.of("Lodestone", "Compass", "Needle", "Pole", "Armature", "Keeper");
    private static final List<String> OF = List.of("True North", "the Iron Pull", "Opposites", "the Two Poles", "the Field", "Repulsion");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }
}
