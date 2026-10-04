package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns the bearer's own clock back (rf62): the relic remembers where they stood and how hurt they
 * were over the last few seconds, and puts them back there. Cast through the {@code recall} delivery
 * it is a step back in time on demand; on any other relic, even a pure boon, it fires on a blow that
 * would kill the bearer, who wakes a few seconds earlier instead (then it rests a while).
 *
 * <p>Parameters: seconds (how far back), health (the least share of max health a fatal rewind leaves
 * you with), cooldown (seconds between fatal rewinds). Standing alone it reaches further back, leaves
 * you healthier and rests less.
 */
public final class HourglassRite implements RiteKind {
    public static final String ID = "hourglass";

    /** By tier from Rare. */
    static final int[] SECONDS = {3, 4, 5};
    static final double[] HEALTH = {0.3, 0.4, 0.5};
    static final int[] COOLDOWN = {240, 180, 120};
    /** The most it can reach back (what the runtime remembers). */
    public static final int MAX_SECONDS = 10;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Anything can carry it: a fatal blow needs no delivery. */
    @Override
    public boolean fits(RiteContext ctx) {
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 3;
        if (ctx.hasElement("spatial")) w += 2;
        if (ctx.hasElement("water")) w += 1;
        return w;
    }

    @Override
    public double cost() {
        return 0.3;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        String trigger = ctx.castsAs(ID) ? Rite.CAST : Rite.FATAL;
        int seconds = Math.min(MAX_SECONDS, SECONDS[t] + rng.fork("seconds").nextInt(0, 1) + (alone ? 2 : 0));
        double health = HEALTH[t] + (alone ? 0.15 : 0);
        int cooldown = trigger.equals(Rite.CAST) ? 0 : (int) Math.round(COOLDOWN[t] * (alone ? 0.6 : 1));
        return Rite.of(ID, trigger, "seconds", seconds, "health", round(health), "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        int seconds = rite.integer("seconds", 3);
        if (rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".cast", seconds));
        } else {
            out.add(SignatureText.Line.rite(ID + ".fatal", seconds, SignatureText.percent(rite.num("health", 0.3))));
            out.add(SignatureText.Line.rite("cooldown", rite.integer("cooldown", 0)));
        }
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Remembered", "Dreamt", "Second"),
            "spatial", List.of("Folded", "Doubled", "Creased"),
            "water", List.of("Ebbing", "Receding", "Turning"),
            "void", List.of("Unlived", "Hollow", "Lost"));

    private static final List<String> NOUN = List.of("Hour", "Moment", "Step", "Hourglass", "Echo");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Undone", "Borrowed", "Second"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
