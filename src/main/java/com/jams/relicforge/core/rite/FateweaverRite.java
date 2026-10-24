package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.fate.FateSpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Fateweaver (cornerstone 43, relic-powers/cornerstone-rites-ideas-5.md): threads of fate. The weaver ties creatures
 * together so what hurts one hurts the other, ties a creature to a block it can't stray from (a fire, lava, a cactus or a
 * cliff's edge drags it in), and cuts a creature's threads to doom it: nothing heals it for a while and blows land a
 * little harder. Threads hold for a few seconds and are drawn as fine gold lines everyone sees (fate.FateService).
 *
 * <p>From Rare, the {@code weave} delivery performs it on a cast (its name leans on psychic, void, spatial and radiance);
 * the {@code knot} payload, on any relic, knots what it hits to the next foe. Cast, it lays the
 * readied knot: a single tie end by end (the creature you look at, then a second creature or a block), or at Fabled a
 * pattern in one cast (chain, web, noose), each learned by doing (core.fate.Knot) and kept on the loom (its panel page,
 * G). Sneak-cast at a tied creature cuts its threads.
 *
 * <p>Ranks: Rare two threads; Fabled four and patterns; Mythic six, and cutting a boss's thread stops it healing for the
 * fight. Alone: one more thread, a tenth more shared, half again as long.
 *
 * <p>Parameters: ties, share, seconds, reach, length, doom (seconds), fabled (0/1), mythic (0/1), pattern (creatures a
 * chain or web ties at most).
 */
public final class FateweaverRite implements RiteKind {
    public static final String ID = "fateweaver";
    /** The rite delivery whose cast lays a knot. */
    public static final String DELIVERY = "weave";
    /** Cast actions: lay the readied knot (or the next end of a tie), cut the threads of the creature you look at. */
    public static final String TIE = "fate_tie", CUT = "fate_cut";
    public static final String KNOT = "knot", SHARED_FATE = "shared_fate", LONG_THREAD = "long_thread";
    /** The tag every Fateweaver entry provides, which the motif and modifier require. */
    public static final String TAG = "fate";
    /** Shared fate: what this relic's threads share on top. */
    public static final double SHARED_FATE_BONUS = 0.25;
    /** The knot payload: its thread's share and seconds, and how far back (blocks, seconds) it finds the last creature knotted. */
    public static final double KNOT_SHARE = 0.4, KNOT_SECONDS = 8, KNOT_REACH = 16, KNOT_MEMORY = 6;

    /** By tier from Rare. */
    static final int[] TIES = {2, 4, 6};
    static final double[] SHARE = {0.5, 0.6, 0.7};
    static final int[] SECONDS = {20, 25, 30};
    static final int[] DOOM = {20, 30, 40};
    static final int[] PATTERN = {3, 4, 6};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Threads are laid by a cast of the weave delivery: only it performs the rite. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("psychic")) w += 2;
        if (ctx.hasElement("void")) w += 1;
        if (ctx.hasElement("spatial")) w += 1;
        if (ctx.hasElement("radiance")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean lng = ctx.has(LONG_THREAD);
        int ties = TIES[t] + (alone ? 1 : 0);
        double share = SHARE[t] + 0.05 * rng.fork("share").nextInt(0, 1) + (alone ? 0.1 : 0);
        double seconds = SECONDS[t] * (alone ? 1.5 : 1) * (lng ? 1.5 : 1);
        double reach = 16 + 4 * t;
        double length = 5;
        double doom = DOOM[t] * (lng ? 1.5 : 1);
        if (lng) {
            reach *= 1.5;
            length += 2;
        }
        return Rite.of(ID, Rite.CAST, "ties", ties, "share", round(Math.min(0.95, share)), "seconds", (int) Math.round(seconds),
                "reach", round(reach), "length", length, "doom", (int) Math.round(doom), "fabled", t >= 1, "mythic", t >= 2,
                "pattern", PATTERN[t] + (alone ? 1 : 0), "shared_fate", ctx.has(SHARED_FATE));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        FateSpec s = FateSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".tie", SignatureText.whole(s.reach())));
        out.add(SignatureText.Line.rite(ID + ".shared", SignatureText.percent(s.share())));
        out.add(SignatureText.Line.rite(ID + ".anchor", SignatureText.whole(s.length())));
        out.add(SignatureText.Line.rite(ID + ".threads", s.ties(), s.seconds()));
        out.add(SignatureText.Line.rite(ID + ".cut", s.doom()));
        if (s.fabled()) out.add(SignatureText.Line.rite(ID + ".patterns", s.pattern()));
        if (s.mythic()) out.add(SignatureText.Line.rite(ID + ".boss"));
        if (rite.flag("shared_fate")) out.add(SignatureText.Line.rite(ID + ".shared_fate", SignatureText.percent(SHARED_FATE_BONUS)));
        return out;
    }

    /** What a cast of a Fateweaver relic could do right now (for cast.PressBindings): tie on the cast; cut on sneak-cast while anything is tied. */
    public static List<Action> actions(boolean anyThreads) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(TIE, 3, Input.CAST));
        if (anyThreads) out.add(Action.of(CUT, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "psychic", List.of("Fated", "Foretold", "Woven"),
            "void", List.of("Severed", "Frayed", "Unspun"),
            "spatial", List.of("Tangled", "Knotted", "Spun"),
            "radiance", List.of("Golden", "Gilded", "Bright"));

    private static final List<String> NOUN = List.of("Thread", "Loom", "Spindle", "Skein", "Weft", "Distaff");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Fateful", "Binding", "Red"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
