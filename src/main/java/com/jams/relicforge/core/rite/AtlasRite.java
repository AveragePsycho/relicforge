package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.atlas.AtlasMap;
import com.jams.relicforge.core.atlas.AtlasSpec;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;

/**
 * The Atlas (cornerstone idea 24): the relic is a living map. It charts the regions you explore with it on; you ink
 * places onto it (sneak-cast where you point) and a cast acts on the one the pen rests on from anywhere in its
 * dimension: a storm called down over it, a trap set on it, from Fabled the map folded to step onto it, and at Mythic the
 * land round it redrawn (levelled flat, or raised). Charting inside a structure, the Backrooms or a Blight Hold finds
 * special inks that change what their marks do. The map itself is on the relic's stack (core.atlas.AtlasMap); its page
 * shows it.
 *
 * <p>Only the {@code atlas} delivery binds it ({@code rite:atlas}), so it is always cast. Standing alone, it holds two
 * more marks and its storms rage half as long again.
 */
public final class AtlasRite implements RiteKind {
    public static final String ID = "atlas";
    public static final String DELIVERY = "atlas";
    /** The modifier: two more marks, a wider storm, traps nobody sees. */
    public static final String FINE_NIB = "fine_nib";
    /** The motif: the relic's aimed casts sometimes land on the Atlas's chosen mark as well (atlas.AtlasService#echo). */
    public static final String CARTOGRAPHER = "cartographer";
    /** The payload: what it hits shows on your map for a while, and can be stormed or folded to. */
    public static final String CHARTED = "charted";

    static final int[] MARKS = {2, 2, 3, 4, 6};
    static final int[] STORM_SECONDS = {5, 5, 6, 8, 10};
    static final double[] STORM_RADIUS = {3, 3, 4, 5, 6};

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
        boolean nib = ctx.has(FINE_NIB);
        int marks = MARKS[t] + (alone ? 2 : 0) + (nib ? 2 : 0);
        int storm = (int) Math.round(STORM_SECONDS[t] * (alone ? 1.5 : 1));
        double radius = STORM_RADIUS[t] + (nib ? 1 : 0);
        return Rite.of(ID, Rite.CAST, "marks", marks, "storm_seconds", storm, "storm_radius", radius,
                "storm_share", 0.45 + 0.05 * t, "trap_minutes", 10, "trap_share", 1.2 + 0.2 * t,
                "fold", ctx.rarity().atLeast(Rarity.FABLED), "redraw", ctx.rarity() == Rarity.MYTHIC, "fine_nib", nib);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        AtlasSpec s = AtlasSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".map", s.marks(), AtlasSpec.EXPLORED_MARKS, AtlasSpec.REGIONS_PER_MARK));
        out.add(SignatureText.Line.rite(ID + ".storm", s.stormSeconds(), num(s.stormRadius()), num(refDamage * s.stormShare())));
        out.add(SignatureText.Line.rite(ID + ".trap", num(refDamage * s.trapShare()), AtlasSpec.TRAP_ROOT_SECONDS, s.trapMinutes()));
        if (s.fold()) out.add(SignatureText.Line.rite(ID + ".fold"));
        if (s.redraw()) out.add(SignatureText.Line.rite(ID + ".redraw", AtlasSpec.REDRAW_RADIUS));
        out.add(SignatureText.Line.rite(ID + ".inks"));
        if (s.fineNib()) out.add(SignatureText.Line.rite(ID + ".nib"));
        return out;
    }

    /** What a press does: cast gives the chosen mark its order; sneak-cast inks a new mark where you point. */
    public static final String ORDER = "order", INK = "ink";

    /**
     * An atlas relic's actions now (core.cast.CastBindings).
     *
     * @param target the pen rests on something a cast can act on
     */
    public static List<CastBindings.Action> actions(boolean target) {
        List<CastBindings.Action> out = new ArrayList<>();
        if (target) out.add(CastBindings.Action.of(ORDER, 3, CastBindings.Input.CAST));
        out.add(CastBindings.Action.of(INK, 3, CastBindings.Input.SNEAK_CAST));
        // Nothing to act on yet: a plain cast inks too.
        if (!target) out.add(CastBindings.Action.of(INK, 2, CastBindings.Input.CAST));
        return out;
    }

    /** Whether an order can be given to a landmark (not every one is open to a creature) at this rank. */
    public static boolean orderFits(AtlasSpec s, String order, boolean creature) {
        return (creature ? s.creatureOrders() : s.orders()).contains(order);
    }

    private static final List<String> TITLE = List.of("Atlas", "Chart", "Map", "Portolan", "Gazetteer", "Itinerary");
    private static final List<String> OF = List.of("Far Places", "the Wayfarer", "Unwalked Roads", "the Long Way", "Every Shore",
            "the Inked Lands");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(TITLE) + " of " + rng.pick(OF);
    }

    static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0);
    }

    /** For the page: the orders in their lang keys' order. */
    public static List<String> allOrders() {
        return AtlasMap.ORDERS;
    }
}
