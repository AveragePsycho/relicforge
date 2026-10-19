package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.transmute.Shape;
import com.jams.relicforge.core.transmute.TransmuteSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Transmutation, a cornerstone rite (2026-10-19, idea 3 of the cornerstone pitch): clap your hands to the ground
 * and it becomes what you drew. The relic keeps a circle book (core.transmute.CircleBook): shapes learned with
 * insight, circles drawn from them on its panel page, a codex of the grounds it has worked. Equivalent exchange
 * rules it: a shape is made of the ground taken for it, so what's underfoot (core.transmute.Ground) decides what
 * it is and how much of it there can be. Rare learns small shapes, Fabled big and moving ones, Mythic the forbidden
 * circles that transmute flesh, each for a part of its bearer (core.transmute.Toll).
 *
 * <p>Triggers: cast (the {@code transmute} delivery: the ready circle, sneak-cast turns to the next) or hit (any
 * other relic it joins by affinity: a hit sometimes transmutes the ground under what it hit, with a rest).
 *
 * <p>Parameters: slots, size (largest circle), seconds (shapes stand), power, reach (far circles), harvest (how far
 * round it draws ground), start (shapes a new book knows), insight (a new book's), tier (the rarity), exchange and
 * circleless (the supporting motif and modifier), forbidden (Mythic), and for a hit chance and cooldown. Standing
 * alone it draws one more circle, starts knowing one more shape and hits harder.
 */
public final class TransmutationRite implements RiteKind {
    public static final String ID = "transmutation";
    /** The delivery that performs it, and its supporting entries (they bind relics to the rite). */
    public static final String DELIVERY = "transmute", EXCHANGE = "exchange", CIRCLELESS = "circleless", DECONSTRUCT = "deconstruct";
    /** The cast press's actions (core.cast.CastBindings): the ready circle, and turning to the next (free). */
    public static final String CLAP = "transmute", NEXT = "transmute_next";

    static final int[] SLOTS = {1, 1, 2, 3, 4};
    static final int[] SIZE = {1, 1, 2, 3, 3};
    static final int[] HARVEST = {3, 3, 4, 6, 7};
    static final int[] INSIGHT = {0, 0, 0, 3, 8};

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
        return ctx.castsAs(ID) || ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("earth")) w += 3;
        if (ctx.hasElement("force")) w += 1;
        if (ctx.hasElement("ice")) w += 1;
        return w;
    }

    @Override
    public double cost() {
        return 0.35;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone();
        boolean cast = ctx.castsAs(ID);
        int slots = SLOTS[t] + (alone ? 1 : 0) + (cast ? 0 : -1);
        double power = round(0.85 + 0.08 * (t - 2) + (alone ? 0.15 : 0) + rng.fork("power").nextDouble(-0.05, 0.05));
        double seconds = 6 + 2 * t + rng.fork("seconds").nextInt(0, 3);
        double reach = 8 + 2 * (t - 2) + (ctx.has(CIRCLELESS) ? 4 : 0);
        List<String> start = new ArrayList<>(List.of(Shape.SPEAR.id()));
        boolean wallFirst = rng.fork("start").chance(0.5);
        start.add(wallFirst ? Shape.WALL.id() : Shape.PILLAR.id());
        if (alone) start.add(wallFirst ? Shape.PILLAR.id() : Shape.WALL.id());
        String trigger = cast ? Rite.CAST : Rite.HIT;
        double chance = cast ? 1.0 : round(Math.min(0.35, 0.18 + 0.04 * (t - 2)));
        double cooldown = cast ? 0 : 8;
        // Off the cast it works on what a hit struck, without a clap, so a little weaker.
        if (!cast) power = round(power * 0.7);
        return Rite.of(ID, trigger, "slots", Math.max(1, slots), "size", SIZE[t], "seconds", seconds, "power", power, "reach", reach,
                "harvest", HARVEST[t], "start", String.join(",", start), "insight", INSIGHT[t], "tier", t,
                "exchange", ctx.has(EXCHANGE), "circleless", ctx.has(CIRCLELESS), "forbidden", ctx.rarity() == Rarity.MYTHIC,
                "chance", chance, "cooldown", cooldown);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        TransmuteSpec s = TransmuteSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        if (rite.trigger().equals(Rite.HIT)) {
            out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", 0.2)),
                    StasisRite.fmt(rite.num("cooldown", 8))));
        } else {
            out.add(SignatureText.Line.rite(ID + (s.circleless() ? ".cast_circleless" : ".cast")));
        }
        out.add(SignatureText.Line.rite(ID + ".book", s.slots(), s.maxSize(), StasisRite.fmt(s.seconds())));
        out.add(SignatureText.Line.rite(ID + ".exchange"));
        out.add(SignatureText.Line.rite(ID + ".learn"));
        if (s.exchange()) out.add(SignatureText.Line.rite(ID + ".blood"));
        if (s.circleless()) out.add(SignatureText.Line.rite(ID + ".circleless", Math.round(s.reach())));
        if (s.forbidden()) out.add(SignatureText.Line.rite(ID + ".forbidden"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "earth", List.of("Alchemist's", "Stonewright's", "Equivalent"),
            "force", List.of("Clapping", "Pressing", "Shaping"),
            "ice", List.of("Frozen", "Crystal", "Hoarfrost"),
            "fire", List.of("Crimson", "Smelting", "Molten"),
            "blood", List.of("Philosopher's", "Bargained", "Red"),
            "spatial", List.of("Folding", "Geometer's", "Drawn"));

    private static final List<String> NOUN = List.of("Circle", "Array", "Exchange", "Sigil", "Transmutation");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Alchemist's", "Chalked", "Drawn"))) + " "
                + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
