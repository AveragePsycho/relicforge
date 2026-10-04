package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Takes a creature's will (rf63): what the relic hits turns on its own side and fights for the
 * relic's owner for a while, then comes to its senses. It fires by chance on a hit, or, on an
 * affliction with stacks, when they are spent. Bosses never bend, nor anything tougher than the
 * relic can hold (max_health).
 *
 * <p>Parameters: seconds (how long it serves), max_health (the toughest creature it can take),
 * chance (a hit's chance on a creature at full health; it climbs as the creature weakens and is
 * certain below a quarter health, rf64), cooldown (seconds between takings). Standing alone it holds tougher
 * creatures for longer and takes them more often.
 */
public final class DominionRite implements RiteKind {
    public static final String ID = "dominion";

    /** By tier from Rare. */
    static final int[] SECONDS = {10, 14, 18};
    static final int[] MAX_HEALTH = {40, 80, 150};
    static final double[] CHANCE = {0.08, 0.12, 0.16};
    static final int[] COOLDOWN = {20, 16, 12};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It takes what the relic hits: a pure passive hits nothing. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 4;
        if (ctx.hasElement("blood")) w += 1;
        if (ctx.hasElement("void")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        String trigger = ctx.marks() && rng.fork("trigger").chance(0.5) ? Rite.CONSUME : Rite.HIT;
        double mult = alone ? 1.5 : 1;
        int seconds = (int) Math.round((SECONDS[t] + rng.fork("seconds").nextInt(0, 3)) * mult);
        int maxHealth = (int) Math.round(MAX_HEALTH[t] * mult);
        double chance = trigger.equals(Rite.HIT) ? round(CHANCE[t] * mult) : 1.0;
        int cooldown = trigger.equals(Rite.HIT) ? (int) Math.round(COOLDOWN[t] / mult) : 8;
        return Rite.of(ID, trigger, "seconds", seconds, "max_health", maxHealth, "chance", chance, "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        List<SignatureText.Line> out = new ArrayList<>();
        if (rite.trigger().equals(Rite.CONSUME)) out.add(SignatureText.Line.rite(ID + ".consume", signatureName));
        else out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.1))));
        out.add(SignatureText.Line.rite(ID + ".serves", rite.integer("seconds", 10), rite.integer("max_health", 40)));
        out.add(SignatureText.Line.rite("cooldown", rite.integer("cooldown", 0)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Whispered", "Puppet", "Quiet"),
            "blood", List.of("Blood-sworn", "Bound", "Kindred"),
            "void", List.of("Hollow", "Emptied", "Silent"),
            "necrotic", List.of("Grave", "Cold", "Dead"));

    private static final List<String> NOUN = List.of("Will", "Leash", "Crown", "Command", "Oath");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Borrowed", "Stolen", "Bent"))) + " "
                + rng.pick(NOUN);
    }

    /**
     * A hit's chance to take a creature at {@code healthFraction} of its health (rf64): the base chance
     * at full health, climbing linearly to certain at a quarter. So dominion is break-then-bind, where
     * puppet is a brief hold on anything.
     */
    public static double hitChance(double base, double healthFraction) {
        double f = Math.max(0, Math.min(1, healthFraction));
        if (f <= SURE_BELOW) return 1;
        double t = (1 - f) / (1 - SURE_BELOW);
        return base + (1 - base) * t;
    }

    /** Below this fraction of its health a hit always takes the creature. */
    public static final double SURE_BELOW = 0.25;

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
