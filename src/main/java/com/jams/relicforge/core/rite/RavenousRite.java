package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.ravenous.RavenousSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Ravenous Edge (cornerstone 34; project file relic-powers/cornerstone-rites-ideas-4.md): a living weapon that feeds on
 * kills. What it eats decides how it grows: each kind of meal (undead, Facsimiles, Blight, beasts, arthropods, creatures
 * of the water, of the Nether, of the End, illagers, bosses) feeds a branch of its evolution tree, and a branch that has
 * eaten enough opens and grows (core.ravenous.Diet). Every Edge ends different.
 *
 * <p>From Rare any relic that hits can roll it (necrotic and corrosive lean to it a little); the {@code devour}
 * payload binds it. The {@code glut} motif overfeeds it on quick kills (harder hits, a heavier step); {@code picky_eater}
 * makes its favourite count triple.
 *
 * <p>Ranks: Rare three branches; Fabled four, and two grown branches can fuse (both work half again as hard); Mythic
 * five, and after enough meals a final form named for what it ate most (every branch and every hit harder). Alone: a
 * branch opens on three quarters of the meals.
 *
 * <p>Parameters: feed (meals to open a branch), branches, fusion (0/1), final (meals to the final form), picky (0/1),
 * glut (0/1).
 */
public final class RavenousRite implements RiteKind {
    public static final String ID = "ravenous";
    public static final String DEVOUR = "devour", GLUT = "glut", PICKY_EATER = "picky_eater";
    /**
     * Polish P10: the gorge press. With {@link com.jams.relicforge.core.ravenous.Hunger#GORGE_MEALS} meals stored, sneak-cast
     * spends them in one bite (cast.PressBindings; above the relic's secondary, which keeps sneak-cast whenever the belly
     * isn't full).
     */
    public static final String GORGE = "ravenous_gorge";
    public static final int GORGE_PRIORITY = 2;

    /** What a press of a Ravenous Edge could do now (cast.PressBindings adds it, whatever the rite's trigger): gorge. */
    public static List<com.jams.relicforge.core.cast.CastBindings.Action> actions(boolean canGorge) {
        return canGorge ? List.of(com.jams.relicforge.core.cast.CastBindings.Action.of(GORGE, GORGE_PRIORITY,
                com.jams.relicforge.core.cast.CastBindings.Input.SNEAK_CAST)) : List.of();
    }

    static final int[] BRANCHES = {3, 4, 5};
    static final int FEED = 20;
    static final int FINAL = 400;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It feeds on what it kills: a relic that hits. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.has(DEVOUR) || ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("necrotic")) w += 1;
        if (ctx.hasElement("corrosive")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        int feed = ctx.standsAlone() ? FEED * 3 / 4 : FEED;
        return Rite.of(ID, Rite.KILL, "feed", feed, "branches", BRANCHES[t], "fusion", t >= 1, "final", t >= 2 ? FINAL : 0,
                "picky", ctx.has(PICKY_EATER), "glut", ctx.has(GLUT));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        RavenousSpec s = RavenousSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".feeds", s.branches(), s.feed()));
        out.add(SignatureText.Line.rite(ID + ".tree"));
        if (s.fusion()) out.add(SignatureText.Line.rite(ID + ".fusion", SignatureText.percent(RavenousSpec.FUSED - 1)));
        if (s.finalForm()) out.add(SignatureText.Line.rite(ID + ".final", s.finalMeals(), SignatureText.percent(RavenousSpec.FINAL_HIT)));
        if (s.glut()) out.add(SignatureText.Line.rite(ID + ".glut", SignatureText.percent(RavenousSpec.GLUT_HIT),
                SignatureText.percent(RavenousSpec.GLUT_SLOW)));
        if (s.picky()) out.add(SignatureText.Line.rite(ID + ".picky"));
        out.add(SignatureText.Line.rite(ID + ".gorge", com.jams.relicforge.core.ravenous.Hunger.GORGE_MEALS,
                SignatureText.percent(RavenousSpec.GORGE - 1)));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "blood", List.of("Ravenous", "Thirsting", "Gorged"),
            "necrotic", List.of("Gnawing", "Carrion", "Hollow"),
            "corrosive", List.of("Devouring", "Eating", "Acid-Mawed"));

    private static final List<String> NOUN = List.of("Edge", "Maw", "Fang", "Hunger", "Blade", "Appetite");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Hungry", "Living", "Growing"))) + " " + rng.pick(NOUN);
    }
}
