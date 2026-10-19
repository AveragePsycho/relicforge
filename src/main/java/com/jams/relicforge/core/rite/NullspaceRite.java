package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.nullspace.NullRules;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Nullspace (rf445), a cornerstone rite like the fold and necromancy: the space around you, made yours.
 *
 * <ul>
 *   <li><b>Rare: the field.</b> The {@code null_field} delivery toggles it (Mana upkeep). Anything coming at you
 *       inside it slows the deeper it gets and never quite arrives: shots hang in the air short of you, charging
 *       creatures wade, and blows struck from inside it land blunted. It costs less the longer it holds without a
 *       blow getting through (poise).</li>
 *   <li><b>The Hush</b> (core.nullspace.Hush), the thing you collect: every kind of thing the field brings to a stop
 *       is remembered on the relic. A kind stopped often enough is known: held harder, blunted more, and its shots
 *       sent straight back. It holds only so many kinds, so you choose (on the panel) what your field learns.</li>
 *   <li><b>Fabled: points.</b> Sneak-cast sets a point where you aim, pull or push (picked on the panel, or
 *       alternating), even with the field up.</li>
 *   <li><b>Mythic: both together.</b> A pull and a push set side by side fuse into an erasure, a point that unmakes
 *       shots and gnaws whatever reaches its heart; and the field's edge shuts known creatures out entirely.</li>
 * </ul>
 *
 * <p>Other relics carry it too: the {@code gravity_point} payload binds the rite, so its hits open points at what
 * they strike; the {@code refraction} motif bends your own shots round your points; the {@code vast} modifier widens
 * the field. Standing alone the field is a block wider, poises faster and keeps one more point and more of the Hush.
 */
public final class NullspaceRite implements RiteKind {
    public static final String ID = "nullspace";
    /** The delivery that toggles the field, and the companion entries. */
    public static final String DELIVERY = "null_field", REFRACTION = "refraction", VAST = "vast", GRAVITY_POINT = "gravity_point";
    /** Sneak-cast: set a point. */
    public static final String POINT_ACTION = "null_point";
    public static final int POINT_PRIORITY = 3;

    /** By tier from Rare. */
    static final double[] RADIUS = {4, 5, 6};
    static final double[] SLOW = {0.85, 0.9, 0.95};
    static final double[] BLUNT = {0.2, 0.3, 0.4};
    static final int[] HUSH = {6, 9, 12};
    static final int[] POINTS = {0, 2, 3};
    static final int[] POINT_SECONDS = {0, 6, 8};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** The field needs its delivery; a hit that opens points needs something that hits. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID) || ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("spatial")) w += 3;
        if (ctx.hasElement("void")) w += 2;
        if (ctx.hasElement("force")) w += 2;
        if (ctx.hasElement("psychic")) w += 1;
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
        boolean field = ctx.castsAs(ID);
        double vast = ctx.has(VAST) ? 1.4 : 1;
        int points = POINTS[t] + (alone && t > 0 ? 1 : 0);
        double pointRadius = round((6 + rng.fork("point_radius").nextDouble(0, 1)) * (ctx.has(VAST) ? 1.25 : 1));
        int refract = ctx.has(REFRACTION) ? 1 : 0;
        if (!field) {
            // A relic whose hits open points: one at a time below Fabled, pull only.
            double chance = Math.min(0.45, 0.15 + 0.05 * t + (alone ? 0.1 : 0));
            return Rite.of(ID, Rite.HIT, "chance", round(chance), "cooldown", 3, "points", Math.max(1, points),
                    "point_radius", round(Math.min(pointRadius, NullRules.HIT_POINT_RADIUS * (ctx.has(VAST) ? 1.25 : 1))),
                    "point_seconds", NullRules.HIT_POINT_SECONDS + (alone ? 1 : 0), "pushes", t > 0 ? 1 : 0,
                    "erase", t == 2 ? 1 : 0, "refract", refract);
        }
        double radius = round((RADIUS[t] + rng.fork("radius").nextDouble(0, 0.75) + (alone ? 1 : 0)) * vast);
        int hush = HUSH[t] + (alone ? 3 : 0);
        double poise = alone ? 14 : NullRules.POISE_SECONDS;
        int seconds = (int) Math.round(POINT_SECONDS[t] * (alone ? 1.5 : 1));
        return Rite.of(ID, Rite.CAST, "radius", radius, "slow", SLOW[t], "blunt", BLUNT[t], "hush", hush, "know", NullRules.KNOW,
                "points", points, "point_radius", pointRadius, "point_seconds", seconds, "point_cost", 6, "erase", t == 2 ? 1 : 0,
                "refract", refract, "poise", poise, "poise_discount", alone ? 0.7 : 0.6);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int points = rite.integer("points", 0);
        if (!rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.15)),
                    rite.integer("point_seconds", NullRules.HIT_POINT_SECONDS)));
            if (rite.integer("pushes", 0) > 0) out.add(SignatureText.Line.rite(ID + ".hit_push"));
            out.add(SignatureText.Line.rite("cooldown", rite.integer("cooldown", 3)));
        } else {
            out.add(SignatureText.Line.rite(ID + ".field", Math.round(rite.num("radius", 4) * 10) / 10.0));
            out.add(SignatureText.Line.rite(ID + ".blunt", SignatureText.percent(rite.num("blunt", 0.2))));
            out.add(SignatureText.Line.rite(ID + ".poise", (int) Math.round(rite.num("poise", NullRules.POISE_SECONDS)),
                    SignatureText.percent(rite.num("poise_discount", 0.6))));
            out.add(SignatureText.Line.rite(ID + ".hush", rite.integer("hush", 6), rite.integer("know", NullRules.KNOW)));
            if (points > 0) out.add(SignatureText.Line.rite(ID + ".points", points, rite.integer("point_seconds", 6)));
        }
        if (rite.integer("erase", 0) > 0 && (points > 1 || !rite.trigger().equals(Rite.CAST))) out.add(SignatureText.Line.rite(ID + ".erase"));
        if (rite.integer("refract", 0) > 0) out.add(SignatureText.Line.rite(ID + ".refract"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "spatial", List.of("Hollow", "Unreached", "Folded"),
            "void", List.of("Starless", "Silent", "Empty"),
            "force", List.of("Unmoved", "Stilled", "Leaning"),
            "psychic", List.of("Unthought", "Quiet", "Distant"));

    private static final List<String> NOUN = List.of("Hush", "Calm", "Null", "Distance", "Stillness", "Margin");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Untouched", "Quiet", "Far"))) + " " + rng.pick(NOUN);
    }

    /** What a cast of a field relic could do: sneak-cast sets a point once it has any (the plain press toggles the field). */
    public static List<Action> actions(boolean points) {
        return points ? List.of(Action.of(POINT_ACTION, POINT_PRIORITY, Input.SNEAK_CAST)) : List.of();
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
