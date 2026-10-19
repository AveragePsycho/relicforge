package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.fortune.Charm;
import com.jams.relicforge.core.fortune.FortuneSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Fortune (rf446, cornerstone 18): a luck meter that bends chances. The relic's charms (core.fortune.Charm,
 * collected from kills and set on its panel page, G) each bend one kind of chance in the bearer's favour:
 * crits land, blows miss, drops roll twice, the relic's own procs come up, relics turn up, a death is cheated.
 * Every bend spends luck; short of it, the relic borrows, and debt comes back as bad luck until it's paid
 * off (by luck gained, experience, or passed onto a creature as a jinx).
 *
 * <p>From Rare, any relic can roll it (radiance leans to it, psychic, void and metal a little); the
 * {@code roll_the_bones} delivery performs it on a cast and the {@code jinx} payload and the
 * {@code double_or_nothing} motif bind it. Cast, it is a Lucky Streak (every set charm sure for a few
 * seconds); sneak-cast in debt passes the curse onto the creature you look at.
 *
 * <p>Ranks: Rare bends the three starter chances (crits, misses, drops) with two charm slots; Fabled finds
 * and sets every charm, three slots; Mythic four slots and rerolls one of its relic's own shifts once.
 * Alone: a bigger meter that fills faster, cheaper bends, one slot more, longer streaks.
 *
 * <p>Parameters: max_luck, regen (seconds a point), kill_luck, relic_kill, cost (multiplier), edge,
 * slots, debt_cap, streak (seconds; casts only), find, fabled (0/1), rerolls, coin (heads odds).
 */
public final class FortuneRite implements RiteKind {
    public static final String ID = "fortune";
    /** The rite delivery whose cast is a Lucky Streak. */
    public static final String DELIVERY = "roll_the_bones";
    /** Cast actions: a Lucky Streak, and (in debt) passing the curse to the creature you look at. */
    public static final String STREAK = "fortune_streak", PASS = "fortune_pass";
    /** The modifier that loads the dice: bends cheaper and likelier, a double-or-nothing toss weighted. */
    public static final String LOADED_DICE = "loaded_dice";

    /** By tier from Rare. */
    static final int[] MAX_LUCK = {50, 75, 100};
    static final double[] REGEN = {3, 2.5, 2};
    static final int[] SLOTS = {2, 3, 4};
    static final double[] DEBT_SHARE = {0.5, 0.75, 1.0};
    static final int[] STREAK_SECONDS = {6, 8, 10};
    static final double[] FIND = {0.04, 0.05, 0.06};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Luck is luck: any relic can carry it, a pure passive too (it bends what happens to its bearer). */
    @Override
    public boolean fits(RiteContext ctx) {
        return true;
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("radiance")) w += 2;
        if (ctx.hasElement("psychic")) w += 1;
        if (ctx.hasElement("void")) w += 1;
        if (ctx.hasElement("metal")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean loaded = ctx.has(LOADED_DICE);
        boolean cast = ctx.castsAs(ID);
        int maxLuck = MAX_LUCK[t] + 5 * rng.fork("luck").nextInt(0, 2);
        double regen = REGEN[t];
        double cost = 1;
        int slots = SLOTS[t];
        int streak = cast ? STREAK_SECONDS[t] : 0;
        if (alone) {
            maxLuck = (int) Math.round(maxLuck * 1.25);
            regen /= 1.5;
            cost *= 0.8;
            slots += 1;
            streak = (int) Math.round(streak * 1.5);
        }
        if (loaded) cost *= 0.75;
        int debtCap = (int) Math.round(maxLuck * DEBT_SHARE[t]);
        return Rite.of(ID, trigger(ctx),
                "max_luck", maxLuck, "regen", round(regen), "kill_luck", 2, "relic_kill", ctx.hasDelivery() && !cast ? 3 : 0,
                "cost", round(cost), "edge", loaded ? 0.1 : 0, "slots", slots, "debt_cap", debtCap, "streak", streak,
                "find", FIND[t], "fabled", t >= 1, "rerolls", t >= 2 ? 1 : 0, "coin", loaded ? 0.6 : 0.5);
    }

    /** Cast through roll_the_bones; otherwise its relic's kills feed it (a pure passive's never fire, but its bearer's do). */
    static String trigger(RiteContext ctx) {
        return ctx.castsAs(ID) ? Rite.CAST : Rite.KILL;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        FortuneSpec s = FortuneSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".meter", s.maxLuck(), SignatureText.amount(s.regenSeconds()), s.killLuck()));
        if (s.relicKill() > 0) out.add(SignatureText.Line.rite(ID + ".relic_kill", s.relicKill()));
        out.add(SignatureText.Line.rite(ID + ".charms", s.slots()));
        out.add(SignatureText.Line.rite(s.fabled() ? ID + ".finds_all" : ID + ".finds_starter", SignatureText.percent(s.findChance())));
        if (s.costMult() < 0.999) out.add(SignatureText.Line.rite(ID + ".cheaper", SignatureText.percent(1 - s.costMult())));
        if (s.edge() > 0) out.add(SignatureText.Line.rite(ID + ".edge", SignatureText.percent(s.edge())));
        out.add(SignatureText.Line.rite(ID + ".debt", s.debtCap()));
        if (s.streak() > 0) {
            out.add(SignatureText.Line.rite(ID + ".streak", s.streak()));
            out.add(SignatureText.Line.rite(ID + ".pass"));
        }
        if (s.rerolls() > 0) out.add(SignatureText.Line.rite(ID + ".reroll"));
        return out;
    }

    /**
     * What a cast of a Fortune relic could do right now (for cast.PressBindings): a Lucky Streak on the
     * plain press, and while in debt, passing the curse on sneak-cast.
     */
    public static List<Action> actions(boolean inDebt) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(STREAK, 3, Input.CAST));
        if (inDebt) out.add(Action.of(PASS, 3, Input.SNEAK_CAST));
        return out;
    }

    /** A creature a passed curse jinxes: for longer and worse the deeper the debt. */
    public record Curse(int seconds, double strength) {}

    public static Curse curse(double debt, int debtCap) {
        double share = debtCap <= 0 ? 1 : Math.min(1, debt / debtCap);
        return new Curse((int) Math.round(6 + 14 * share), Math.round((0.2 + 0.3 * share) * 100) / 100.0);
    }

    /** A jinx payload's strength (its blows miss this often, blows on it crit this much likelier). */
    public static final double JINX_STRENGTH = 0.25;

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "radiance", List.of("Golden", "Gilded", "Shining"),
            "psychic", List.of("Fated", "Foretold", "Dreaming"),
            "void", List.of("Blind", "Hollow", "Fickle"),
            "metal", List.of("Minted", "Silver", "Tossed"));

    private static final List<String> NOUN = List.of("Fortune", "Luck", "Chance", "Wheel", "Gamble", "Odds");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Lucky", "Charmed", "Favoured"))) + " "
                + rng.pick(NOUN);
    }

    /** The charms a slot may hold (every one found), for the panel. */
    public static List<Charm> settable(com.jams.relicforge.core.fortune.Fortune f) {
        List<Charm> out = new ArrayList<>();
        for (Charm c : Charm.values()) if (f.copies(c) > 0) out.add(c);
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
