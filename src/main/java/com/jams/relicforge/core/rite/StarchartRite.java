package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.star.StarSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Starchart (cornerstone 37; project file relic-powers/cornerstone-rites-ideas-4.md): constellations. Stars are charted
 * one by one on clear nights (cast at one: a Starchart relic shows its bearer the chartable stars, core.star.StarField),
 * and lines drawn between them on the panel make constellations; a constellation's shape decides what calling it does
 * (core.star.Shape). By night, with it up, it answers in full; by day, or set below the horizon, at half.
 *
 * <p>From Rare a relic with the {@code star_call} delivery is bound to it (radiance leans to it, void a little). The
 * {@code starmark} payload (any relic) marks a target for falling stars; {@code alignment} lets a second constellation
 * answer; {@code clear_skies} keeps the stars through rain and by day.
 *
 * <p>Ranks: Rare small constellations (four stars, two of them); Fabled named ones (seven stars, three, and one of five or
 * more takes a name and works half again as hard); Mythic a star brought down to the ground (sneak-cast by night). Alone:
 * a constellation more.
 *
 * <p>Parameters: stars, constellations, naming (0/1), starfall (0/1), day (share), clear_skies (0/1), alignment (0/1).
 */
public final class StarchartRite implements RiteKind {
    public static final String ID = "starchart";
    public static final String DELIVERY = "star_call";
    /** Cast actions: chart the aimed star; call the chosen constellation; bring a star down (Mythic, by night). */
    /** A chart needs the look at least this far up (the sine of 25 degrees above the horizon). */
    public static final double CHART_LOOK_UP = 0.42;
    public static final String CHART = "star_chart", CALL = "star_call_constellation", STARFALL = "star_starfall";
    public static final String STARMARK = "starmark", ALIGNMENT = "alignment", CLEAR_SKIES = "cloudless";
    public static final double STARMARK_SECONDS = 10;

    static final int[] STARS = {4, 7, 9};
    static final int[] CONSTELLATIONS = {2, 3, 4};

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
        if (ctx.hasElement("radiance")) w += 2;
        if (ctx.hasElement("void")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean clear = ctx.has(CLEAR_SKIES);
        return Rite.of(ID, Rite.CAST, "stars", STARS[t], "constellations", CONSTELLATIONS[t] + (ctx.standsAlone() ? 1 : 0), "naming", t >= 1,
                "starfall", t >= 2, "day", clear ? 0.75 : 0.5, "clear_skies", clear, "alignment", ctx.has(ALIGNMENT));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        StarSpec s = StarSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".chart"));
        out.add(SignatureText.Line.rite(ID + ".draw", s.maxConstellations(), s.maxStars()));
        out.add(SignatureText.Line.rite(ID + ".call", SignatureText.percent(s.dayShare())));
        out.add(SignatureText.Line.rite(ID + ".shapes"));
        if (s.naming()) out.add(SignatureText.Line.rite(ID + ".named", SignatureText.percent(StarSpec.NAMED - 1)));
        if (s.starfall()) out.add(SignatureText.Line.rite(ID + ".starfall", SignatureText.amount(refDamage * 4)));
        if (s.alignment()) out.add(SignatureText.Line.rite(ID + ".alignment", SignatureText.percent(StarSpec.ALIGNED)));
        if (s.clearSkies()) out.add(SignatureText.Line.rite(ID + ".clear_skies"));
        return out;
    }

    /** What a cast of a Starchart relic could do now (cast.PressBindings): chart (at a new star) or call; starfall. */
    public static List<Action> actions(boolean starAimed, boolean starfall) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(starAimed ? CHART : CALL, 3, Input.CAST));
        if (starfall) out.add(Action.of(STARFALL, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "radiance", List.of("Starlit", "Bright", "Shining"),
            "void", List.of("Distant", "Far", "Night-Black"));

    private static final List<String> NOUN = List.of("Chart", "Constellation", "Sky", "Firmament", "Star", "Heavens");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Charted", "Night", "Wandering"))) + " " + rng.pick(NOUN);
    }
}
