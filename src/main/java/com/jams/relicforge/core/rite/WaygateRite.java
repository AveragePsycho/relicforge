package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.gate.GateSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Opens a pair of linked gates (rf63). Casting the {@code waygate} delivery opens a gate where you
 * aim; casting again opens its twin, and for a while whoever steps into one steps out of the other.
 * A third cast starts a new pair. Who may pass depends on rarity: the caster alone, then their allies,
 * then anything that walks in (a way to drop a charging mob somewhere else).
 *
 * <p>Parameters: range (the most blocks between the two gates), seconds (how long an open pair
 * lasts), passage (self, allies or anyone). Standing alone the pair lasts longer, reaches further and
 * lets one more kind of walker through.
 *
 * <p>rf118 (see {@link GateSpec}): a Fabled waygate also keeps a checkpoint (set on its relic panel)
 * and sneak-cast opens a gate home to it from any distance; a Mythic one keeps several and joins them
 * with permanent portals. Parameters checkpoints and network; the motifs {@link #SLINGSHOT} (fling),
 * {@link #FAR_SHORE} (far: across dimensions) and {@link #WAYSTATION} (rest: a breather for you and
 * your allies as you step out).
 */
public final class WaygateRite implements RiteKind {
    public static final String ID = "waygate";

    public static final String SELF = "self", ALLIES = "allies", ANYONE = "anyone";
    public static final List<String> PASSAGES = List.of(SELF, ALLIES, ANYONE);

    /** By tier from Rare. */
    static final int[] RANGE = {24, 40, 64};
    static final int[] SECONDS = {20, 30, 45};
    /** The most blocks a pair can span, whatever the relic. */
    public static final int MAX_RANGE = 128;

    /** rf118 motifs: gates throw you out (Rare up), reach other dimensions (Fabled up), refresh friends (Fabled up). */
    public static final String SLINGSHOT = "slingshot", FAR_SHORE = "far_shore", WAYSTATION = "waystation";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** A place you open: only a relic whose cast performs it. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        int range = (int) Math.round((RANGE[t] + rng.fork("range").nextInt(0, 8)) * (alone ? 1.5 : 1));
        int seconds = (int) Math.round((SECONDS[t] + rng.fork("seconds").nextInt(0, 5)) * (alone ? 1.5 : 1));
        String passage = PASSAGES.get(Math.min(PASSAGES.size() - 1, t + (alone ? 1 : 0)));
        int checkpoints = GateSpec.CHECKPOINTS[t] + (t == 2 && alone ? GateSpec.ALONE_CHECKPOINTS : 0);
        return Rite.of(ID, Rite.CAST, "range", Math.min(MAX_RANGE, range), "seconds", seconds, "passage", passage,
                "checkpoints", checkpoints, "network", t == 2 ? 1 : 0, "far", ctx.has(FAR_SHORE) ? 1 : 0,
                "fling", ctx.has(SLINGSHOT) ? GateSpec.FLING : 0.0, "rest", ctx.has(WAYSTATION) ? GateSpec.REST : 0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast", rite.integer("range", 24)));
        out.add(SignatureText.Line.rite(ID + ".lasts", rite.integer("seconds", 20)));
        out.add(SignatureText.Line.rite(ID + ".passage." + passage(rite)));
        out.add(SignatureText.Line.rite(ID + ".both_ways"));
        int checkpoints = rite.integer("checkpoints", 0);
        if (checkpoints == 1) out.add(SignatureText.Line.rite(ID + ".checkpoint"));
        if (checkpoints > 1) out.add(SignatureText.Line.rite(ID + ".checkpoints", checkpoints));
        if (checkpoints > 1 && rite.integer("network", 0) > 0) out.add(SignatureText.Line.rite(ID + ".network"));
        if (rite.num("fling", 0) > 0) out.add(SignatureText.Line.rite(ID + ".fling"));
        if (rite.integer("far", 0) > 0) out.add(SignatureText.Line.rite(ID + ".far"));
        if (rite.integer("rest", 0) > 0) out.add(SignatureText.Line.rite(ID + ".rest", rite.integer("rest", 0)));
        return out;
    }

    public static String passage(Rite rite) {
        String p = rite.str("passage", SELF);
        return PASSAGES.contains(p) ? p : SELF;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Folded", "Seamed", "Short"),
            "void", List.of("Hollow", "Unlit", "Starless"),
            "lightning", List.of("Flashing", "Arcing", "Bright"),
            "psychic", List.of("Dreamt", "Imagined", "Remembered"));

    private static final List<String> NOUN = List.of("Road", "Door", "Threshold", "Passage", "Crossing");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Long", "Hidden", "Other"))) + " " + rng.pick(NOUN);
    }

    // --- what a cast does (rf118) ----------------------------------------------------------------

    /** Actions a waygate relic's cast can take: open a gate (or its twin), or open a gate home. */
    public static final String OPEN = "gate_open", HOME = "gate_home";

    /**
     * What a cast could do, for {@link com.jams.relicforge.core.cast.CastBindings#assign}: cast opens a
     * gate (or its twin); with a checkpoint to go to, sneak-cast opens a gate home, above the relic's
     * secondary. Without one, sneak-cast stays the secondary's (or opens a gate, as it always did).
     */
    public static List<Action> actions(boolean home) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(OPEN, 3, Input.CAST));
        if (home) out.add(Action.of(HOME, 3, Input.SNEAK_CAST));
        return out;
    }
}
