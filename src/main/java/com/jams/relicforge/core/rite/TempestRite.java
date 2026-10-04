package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Calls a storm that follows the bearer (rf61): a thunderhead gathers overhead and strikes the
 * nearest enemy every so often until it blows over. Cast through the {@code call_storm} delivery it is
 * called on demand; otherwise a kill (or, with stacks, spending them) calls it. Calling it again while
 * it rages draws it out instead of starting a second one.
 *
 * <p>Parameters: seconds (how long it rages), interval (seconds between strikes), share (a strike's
 * damage, as a share of a relic hit), radius (how far from the bearer it reaches), cooldown (seconds
 * between calls on a kill or consume). Standing alone it rages longer and strikes harder.
 */
public final class TempestRite implements RiteKind {
    public static final String ID = "tempest";

    /** By tier from Rare. */
    static final int[] CAST_SECONDS = {8, 10, 12};
    static final int[] CALLED_SECONDS = {5, 6, 8};
    static final double[] INTERVAL = {1.5, 1.25, 1.0};
    static final double[] SHARE = {0.6, 0.7, 0.8};
    static final int[] RADIUS = {10, 12, 14};
    /** A raging storm can be drawn out to at most this many times its length. */
    public static final double MAX_EXTEND = 2;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast to call it, or hits that kill: a pure passive can't. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("lightning")) w += 4;
        if (ctx.hasElement("water")) w += 1;
        if (ctx.hasElement("force")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST
                : ctx.marks() && rng.fork("trigger").chance(0.4) ? Rite.CONSUME : Rite.KILL;
        int seconds = (trigger.equals(Rite.CAST) ? CAST_SECONDS[t] : CALLED_SECONDS[t]) + rng.fork("seconds").nextInt(0, 2);
        double share = SHARE[t] + rng.fork("share").nextDouble(-0.05, 0.05);
        if (alone) {
            seconds = (int) Math.round(seconds * 1.5);
            share *= 1.25;
        }
        int cooldown = trigger.equals(Rite.CAST) ? 0 : 12 - 2 * t;
        return Rite.of(ID, trigger, "seconds", seconds, "interval", INTERVAL[t], "share", round(share), "radius", RADIUS[t],
                "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int seconds = rite.integer("seconds", 6);
        switch (rite.trigger()) {
            case Rite.CAST -> out.add(SignatureText.Line.rite(ID + ".cast", seconds));
            case Rite.CONSUME -> out.add(SignatureText.Line.rite(ID + ".consume", signatureName, seconds));
            default -> out.add(SignatureText.Line.rite(ID + ".kill", seconds));
        }
        out.add(SignatureText.Line.rite(ID + ".strikes", String.format(Locale.ROOT, "%.1f", rite.num("interval", 1.5)),
                String.format(Locale.ROOT, "%.0f", rite.num("share", 0.6) * refDamage), rite.integer("radius", 10)));
        out.add(SignatureText.Line.rite(ID + ".extend"));
        if (rite.cooldownSeconds() > 0) out.add(SignatureText.Line.rite("cooldown", rite.integer("cooldown", 0)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "lightning", List.of("Thundering", "Crackling", "Rolling"),
            "water", List.of("Drenching", "Squalling", "Sodden"),
            "force", List.of("Howling", "Roaring", "Gusting"),
            "ice", List.of("Hailing", "Sleeting", "Bitter"));

    private static final List<String> NOUN = List.of("Storm", "Squall", "Thunderhead", "Tempest", "Gale");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Following", "Brooding", "Gathering"))) + " "
                + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
