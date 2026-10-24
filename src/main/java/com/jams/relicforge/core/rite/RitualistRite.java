package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ritual.RitualSpec;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ritualist (cornerstone 32; project file relic-powers/cornerstone-rites-ideas-4.md): slow, prepared power. Draw a
 * circle, light candles in it, lay offerings inside, wait for the right time of day, then keep vigil in it: a finished
 * ritual does what no quick cast can (core.ritual.Ritual). Better offerings, more candles, anointed kills and other
 * players keeping the vigil with you make it stronger. Pages of the grimoire come with practice, and can be copied to a
 * Crew-mate's grimoire.
 *
 * <p>From Rare a relic with the {@code inscribe} delivery is bound to it (earth and radiance lean to it). The
 * {@code anoint} payload (any relic) marks offerings; the {@code vigil} motif makes the circle a place to fight from;
 * {@code quick_rite} halves the vigil.
 *
 * <p>Ranks: Rare small rituals (kindling, mending, bounty, warding light); Fabled area rituals (rain for a day, a hex on
 * the monsters round about, an iron guardian bound to the spot); Mythic the great rite, which makes the land round the
 * circle another biome for a day. Alone: a wider circle and a vigil a quarter shorter.
 *
 * <p>Parameters: radius, vigil (seconds), vigil_motif (0/1), reach.
 */
public final class RitualistRite implements RiteKind {
    public static final String ID = "ritualist";
    public static final String DELIVERY = "inscribe";
    /** Cast actions: draw the circle; perform the chosen ritual (standing in the circle); wipe the circle. */
    public static final String DRAW = "ritual_draw", PERFORM = "ritual_perform", WIPE = "ritual_wipe";
    public static final String ANOINT = "anoint", VIGIL = "vigil", QUICK_RITE = "quick_rite";
    public static final double ANOINT_SECONDS = 60;

    static final double[] RADIUS = {3, 4, 5};
    static final double[] VIGIL_SECONDS = {12, 16, 20};
    static final double[] REACH = {16, 32, 48};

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
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("earth")) w += 1;
        if (ctx.hasElement("radiance")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        double vigil = VIGIL_SECONDS[t] * (alone ? 0.75 : 1) * (ctx.has(QUICK_RITE) ? 0.5 : 1);
        return Rite.of(ID, Rite.CAST, "radius", RADIUS[t] + (alone ? 1 : 0), "vigil", Math.round(vigil * 10) / 10.0, "vigil_motif", ctx.has(VIGIL),
                "reach", REACH[t]);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        RitualSpec s = RitualSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".circle", SignatureText.amount(s.radius())));
        out.add(SignatureText.Line.rite(ID + ".perform", SignatureText.amount(s.vigilSeconds())));
        out.add(SignatureText.Line.rite(ID + ".stronger"));
        out.add(SignatureText.Line.rite(ID + ".pages"));
        if (s.vigil()) out.add(SignatureText.Line.rite(ID + ".vigil", SignatureText.percent(RitualSpec.VIGIL_BONUS)));
        return out;
    }

    /**
     * What a cast of a Ritualist relic could do now (cast.PressBindings): draw a circle, or (standing in it) perform;
     * with a circle drawn, sneak-cast wipes it.
     */
    public static List<Action> actions(boolean inCircle, boolean circleDrawn) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(inCircle ? PERFORM : DRAW, 3, Input.CAST));
        if (circleDrawn) out.add(Action.of(WIPE, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "earth", List.of("Old", "Rooted", "Barrow"),
            "radiance", List.of("Candlelit", "Hallowed", "Lit"));

    private static final List<String> NOUN = List.of("Rite", "Circle", "Grimoire", "Liturgy", "Vigil", "Office");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Patient", "Solemn", "Long"))) + " " + rng.pick(NOUN);
    }
}
