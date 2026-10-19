package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.glass.GlassSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Looking-Glass (cornerstone rite, 2026-10-19): step into any mirror surface (glass, ice, still water,
 * polished stone; core.glass.MirrorSurfaces) and you're behind the glass, in the world's reflection: flipped,
 * drained of colour, faster on your feet, and nothing in the real world can see, target or touch you (nor you
 * it). Step out of any other surface, or at one of the relic's anchors. Numbers and tiers are in
 * {@link GlassSpec}; the runtime is glass.GlassService.
 *
 * <p>Bound to the {@code looking_glass} delivery (Rare), the fold's way. What it collects lives on the relic
 * (core.glass.GlassCollection): anchors set on its panel page, and from Fabled the reflections of what you beat
 * inside, sent out as decoys. Supporting entries: the {@code reflect} payload (anyone's: half in the glass),
 * the {@link #THROUGH} motif and the {@link #SILVERED} modifier.
 *
 * <p>Parameters: seconds, cooldown, speed, pull, trap, anchors, trophies, decoy (seconds), far, through.
 * Standing alone it stays longer, comes back sooner and keeps two more anchors (and trophies).
 */
public final class LookingGlassRite implements RiteKind {
    public static final String ID = "looking_glass";
    /** The delivery that performs it. */
    public static final String DELIVERY = "looking_glass";
    /** Motif (Fabled): your casts reach out of the glass. Modifier: you stay half again as long. */
    public static final String THROUGH = "through_the_glass", SILVERED = "silvered";

    /** By tier from Rare. */
    static final int[] SECONDS = {12, 18, 25};
    static final int[] COOLDOWN = {20, 15, 10};
    static final int[] ANCHORS = {2, 4, 8};
    static final int[] TROPHIES = {0, 4, 8};
    static final int[] DECOY = {0, 8, 12};
    public static final double SILVERED_STAY = 1.5;
    static final double ALONE_STAY = 1.4, ALONE_COOLDOWN = 0.75, ALONE_DECOY = 1.5;
    static final int ALONE_EXTRA = 2;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** A place you go: only a relic whose cast performs it. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    /** What it leans towards (shown for packs that bind it elsewhere): cold, still and bright things. */
    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("ice")) w += 2;
        if (ctx.hasElement("water")) w += 1;
        if (ctx.hasElement("psychic")) w += 2;
        if (ctx.hasElement("spatial")) w += 1;
        return w;
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        double stay = (SECONDS[t] + rng.fork("seconds").nextInt(0, 3)) * (ctx.has(SILVERED) ? SILVERED_STAY : 1) * (alone ? ALONE_STAY : 1);
        int cooldown = (int) Math.round((COOLDOWN[t] + rng.fork("cooldown").nextInt(0, 3)) * (alone ? ALONE_COOLDOWN : 1));
        int anchors = Math.min(GlassSpec.MAX_ANCHORS, ANCHORS[t] + (alone ? ALONE_EXTRA : 0));
        int trophies = TROPHIES[t] == 0 ? 0 : Math.min(GlassSpec.MAX_TROPHIES, TROPHIES[t] + (alone ? ALONE_EXTRA : 0));
        int decoy = (int) Math.round(DECOY[t] * (alone ? ALONE_DECOY : 1));
        double speed = Math.round((0.2 + 0.05 * t + rng.fork("speed").nextDouble(0, 0.05)) * 100) / 100.0;
        return Rite.of(ID, Rite.CAST, "seconds", (int) Math.round(stay), "cooldown", cooldown, "speed", speed,
                "pull", t >= 1 ? 1 : 0, "trap", t >= 2 ? 1 : 0, "anchors", anchors, "trophies", trophies, "decoy", decoy,
                "far", t >= 2 ? 1 : 0, "through", ctx.has(THROUGH) ? 1 : 0);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        GlassSpec s = GlassSpec.of(rite, rite.integer("trap", 0) > 0 ? Rarity.MYTHIC : rite.integer("pull", 0) > 0 ? Rarity.FABLED : Rarity.RARE);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".cast"));
        out.add(SignatureText.Line.rite(ID + ".inside", s.seconds(), SignatureText.percent(s.speed())));
        out.add(SignatureText.Line.rite(ID + ".out", s.cooldown()));
        out.add(SignatureText.Line.rite(ID + (s.far() ? ".anchors_far" : ".anchors"), s.anchors()));
        if (s.pull()) out.add(SignatureText.Line.rite(ID + ".pull", (int) GlassSpec.PULL_REACH));
        if (s.keepsTrophies()) out.add(SignatureText.Line.rite(ID + ".trophies", s.trophies(), s.decoySeconds()));
        if (s.trap()) out.add(SignatureText.Line.rite(ID + ".trap", SignatureText.percent(GlassSpec.TRAP_HEALTH)));
        if (s.through()) out.add(SignatureText.Line.rite(ID + ".through"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "ice", List.of("Frosted", "Rimed", "Cold"),
            "water", List.of("Still", "Drowned", "Mirrored"),
            "psychic", List.of("Dreaming", "Other", "Remembered"),
            "spatial", List.of("Folded", "Backward", "Turned"),
            "void", List.of("Dark", "Unlit", "Hollow"));

    private static final List<String> NOUN = List.of("Glass", "Pane", "Mirror", "Reflection", "Looking-Glass", "Silvering");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Silvered", "Backward", "Quiet"))) + " " + rng.pick(NOUN);
    }

    // --- what a cast does ------------------------------------------------------------------------

    /** Step in, pull a creature in with you, step out, step out at the home anchor, send a trophy out. */
    public static final String STEP_IN = "glass_in", PULL = "glass_pull", STEP_OUT = "glass_out", TO_ANCHOR = "glass_anchor",
            DECOY_OUT = "glass_decoy";
    static final int PRIORITY = 3;

    /**
     * Where the caster stands, for {@link #actions}.
     *
     * @param inside   they're in the glass
     * @param pullable they're aiming at a creature they could pull in (Fabled, near a surface)
     * @param home     the relic has an anchor they can step out at from here
     * @param decoy    the relic has a trophy to send and its decoy is rested
     */
    public record Where(boolean inside, boolean pullable, boolean home, boolean decoy) {}

    /**
     * What a press does: outside, cast steps in (or pulls the creature you aim at in with you) and sneak-cast
     * sends a trophy out; inside, cast steps out of the nearest surface and sneak-cast at the home anchor. Each
     * sneak action is only listed when it can happen, so the relic's own secondary keeps sneak-cast otherwise.
     */
    public static List<Action> actions(Where where) {
        List<Action> out = new ArrayList<>();
        if (where.inside()) {
            out.add(Action.of(STEP_OUT, PRIORITY, Input.CAST));
            if (where.home()) out.add(Action.of(TO_ANCHOR, PRIORITY, Input.SNEAK_CAST));
        } else {
            out.add(Action.of(where.pullable() ? PULL : STEP_IN, PRIORITY, Input.CAST));
            if (where.decoy()) out.add(Action.of(DECOY_OUT, PRIORITY, Input.SNEAK_CAST));
        }
        return out;
    }
}
