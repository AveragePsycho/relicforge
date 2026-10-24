package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.barrier.BarrierSpec;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Barrier Arts (cornerstone 40; project file relic-powers/cornerstone-rites-ideas-4.md): raise cubes of force. Box a
 * creature in, crush the box to hurt it, cross on a slab, stand on a pillar, hide behind a wall, climb a stair. The
 * techniques are learned by practice and chained on the relic's panel page (G): each cast raises the next in the chain.
 * The closer a box fits what it closes (aim at its middle), the longer it holds.
 *
 * <p>From Rare any relic can roll it (force and spatial lean to it, metal and radiance a little); the {@code box_in}
 * delivery performs it on a cast and the {@code encase} payload binds it (a hit wraps what it hits in a small box for a
 * moment). The {@code crush} motif lays the relic's payloads on what a crushing box holds; {@code true_edge} fits every
 * box as closely as it can.
 *
 * <p>Ranks: Rare one box at a time; Fabled three, and the cage and nested boxes; Mythic four, and a crushed box erases
 * what it closes (creatures badly hurt die, blocks inside are gone). Alone: a box more, boxes hold 40% longer, practice
 * comes half again as fast.
 *
 * <p>Parameters: boxes, hold (seconds), slots, nesting (0/1), erase (0/1), structure (seconds), crush (share a second),
 * true_edge (0/1), practice (multiplier).
 */
public final class BarrierRite implements RiteKind {
    public static final String ID = "barrier";
    public static final String DELIVERY = "box_in";
    /** Cast actions: raise the chain's next technique; crush the newest box. */
    public static final String RAISE = "barrier_raise", CRUSH = "barrier_crush";
    public static final String ENCASE = "encase", CRUSH_MOTIF = "crush", TRUE_EDGE = "true_edge";

    /** By tier from Rare. */
    static final int[] BOXES = {1, 3, 4};
    static final double[] HOLD = {5, 7, 9};
    static final int[] SLOTS = {2, 3, 4};
    static final int[] STRUCTURE = {12, 16, 20};
    static final double[] CRUSH_SHARE = {0.5, 0.6, 0.7};
    /** How far a box can be cast. */
    public static final double REACH = 24;
    /** The encase payload's small box holds this long. */
    public static final double ENCASE_SECONDS = 1.5;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It's raised where you aim: a relic that's cast. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("force")) w += 2;
        if (ctx.hasElement("spatial")) w += 2;
        if (ctx.hasElement("metal")) w += 1;
        if (ctx.hasElement("radiance")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean edge = ctx.has(TRUE_EDGE);
        int boxes = BOXES[t] + (alone ? 1 : 0);
        double hold = HOLD[t] * (alone ? 1.4 : 1) + 0.5 * rng.fork("hold").nextInt(0, 2);
        double crush = CRUSH_SHARE[t] * (edge ? 1.25 : 1);
        return Rite.of(ID, trigger(ctx), "boxes", boxes, "hold", round(hold), "slots", SLOTS[t], "nesting", t >= 1, "erase", t >= 2,
                "structure", STRUCTURE[t], "crush", round(crush), "true_edge", edge, "practice", alone ? 1.5 : 1);
    }

    /** Cast through box_in; otherwise a hit sometimes boxes what it hit. */
    static String trigger(RiteContext ctx) {
        return ctx.castsAs(ID) ? Rite.CAST : Rite.HIT;
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        BarrierSpec s = BarrierSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        if (rite.trigger().equals(Rite.CAST)) {
            out.add(SignatureText.Line.rite(ID + ".cast", s.boxes(), SignatureText.amount(s.holdSeconds())));
            out.add(SignatureText.Line.rite(ID + ".chain", s.slots()));
            out.add(SignatureText.Line.rite(ID + ".structures", s.structSeconds()));
            out.add(SignatureText.Line.rite(ID + ".crush", SignatureText.amount(refDamage * s.crushShare())));
        } else {
            out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(rite.num("chance", Rite.DEFAULT_HIT_CHANCE)),
                    SignatureText.amount(s.holdSeconds())));
        }
        out.add(SignatureText.Line.rite(ID + ".fit"));
        if (s.nesting()) out.add(SignatureText.Line.rite(ID + ".nesting"));
        if (s.erase()) out.add(SignatureText.Line.rite(ID + ".erase"));
        if (s.trueEdge()) out.add(SignatureText.Line.rite(ID + ".true_edge"));
        return out;
    }

    /** What a cast of a Barrier relic could do now (cast.PressBindings): raise the next technique; crush with a box up. */
    public static List<Action> actions(boolean boxUp) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(RAISE, 3, Input.CAST));
        if (boxUp) out.add(Action.of(CRUSH, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "force", List.of("Unyielding", "Pressing", "Iron"),
            "spatial", List.of("Folded", "Bounded", "Measured"),
            "metal", List.of("Riveted", "Plated", "Iron-Bound"),
            "radiance", List.of("Bright", "Lit", "Shining"));

    private static final List<String> NOUN = List.of("Box", "Ward", "Cube", "Bulwark", "Enclosure", "Square");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Closed", "Square", "Sealed"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
