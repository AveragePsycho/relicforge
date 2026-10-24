package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.clay.ClaySpec;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Clay Art (cornerstone 45, relic-powers/cornerstone-rites-ideas-5.md): explosive sculptures. Clay is dug out of the
 * ground or kneaded in from your pack, and mixed with a relic shard for its element; designs are sculpted on the panel's
 * grid (core.clay.ClayBook, its page on G) and each sculpted design is a figure you can loose: it moves on its own (a
 * sparrow flies, a spider scuttles and climbs, a snake slithers and leaps) and bursts on your word, or when it reaches
 * what you aimed at. Bigger sculptures, bigger blasts; the better the sculpting, the harder they burst. Blasts never hurt
 * their maker or their allies; ground they tear out grows back, and only where the maker may build.
 *
 * <p>From Rare, the {@code sculpt} delivery performs it on a cast (its name leans on earth, fire and force); the
 * {@code clay_seed} payload, on any relic, leaves clay on what it hits that the bearer's Clay Art relic sets off too. Cast, the readied design is
 * loosed at what you look at; sneak-cast sets every figure (and clay seed) of yours off, or with none out digs clay from
 * the block you look at.
 *
 * <p>Ranks: Rare small creatures (sparrow, spider, snake), a pouch of 16, three out at once; Fabled the centipede and an
 * owl you ride, 24 clay, four out; Mythic a self-portrait that wipes an area, once a day, 32 clay, five out. Alone: a
 * fifth more blast, half again the pouch, one more figure out.
 *
 * <p>Parameters: pouch, power, out, tier (0-2), fine (0/1), portrait_cd (ticks).
 */
public final class ClayArtRite implements RiteKind {
    public static final String ID = "clay_art";
    /** The rite delivery whose cast looses a figure. */
    public static final String DELIVERY = "sculpt";
    /** Cast actions: loose the readied figure, set every figure off, dig clay. */
    public static final String RELEASE = "clay_release", DETONATE = "clay_detonate", DIG = "clay_dig";
    public static final String CLAY_SEED = "clay_seed", CHAIN_BLAST = "chain_blast", FINE_CLAY = "fine_clay";
    /** The tag every Clay Art entry provides, which the motif and modifier require. */
    public static final String TAG = "clay";
    /** Blocks a cast aims a figure from; blocks a dig reaches. */
    public static final double AIM = 32, DIG_REACH = 5;
    /** Chain blast: a blast sets off clay within this many times its radius, and each link bursts this much bigger. */
    public static final double CHAIN_REACH = 2.0, CHAIN_GROWTH = 1.15;
    /** A clay seed: its blast's share and radius, and the seconds before it goes off by itself. */
    public static final double SEED_SHARE = 0.5, SEED_RADIUS = 1.75, SEED_SECONDS = 4;

    /** By tier from Rare. */
    static final int[] POUCH = {16, 24, 32};
    static final int[] OUT = {3, 4, 5};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** Only its own delivery performs it: the figures and the realms are worked by its casts. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.castsAs(ID);
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("earth")) w += 2;
        if (ctx.hasElement("fire")) w += 1;
        if (ctx.hasElement("force")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = Math.max(0, Math.min(2, ctx.tier() - Rarity.RARE.ordinal()));
        boolean alone = ctx.standsAlone();
        boolean fine = ctx.has(FINE_CLAY);
        double power = 1 + 0.05 * rng.fork("power").nextInt(0, 2);
        int pouch = POUCH[t];
        int out = OUT[t];
        if (alone) {
            power *= 1.2;
            pouch = (int) Math.round(pouch * 1.5);
            out += 1;
        }
        if (fine) power *= 1.25;
        return Rite.of(ID, Rite.CAST, "pouch", pouch, "power", round(power), "out", out, "tier", t, "fine", fine, "portrait_cd", ClaySpec.DAY,
                "chain", ctx.has(CHAIN_BLAST));
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        ClaySpec s = ClaySpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        out.add(SignatureText.Line.rite(ID + ".clay", s.pouch()));
        out.add(SignatureText.Line.rite(ID + ".book"));
        out.add(SignatureText.Line.rite(ID + ".loose", s.out()));
        if (s.power() > 1.001) out.add(SignatureText.Line.rite(ID + ".power", SignatureText.percent(s.power() - 1)));
        if (s.fine()) out.add(SignatureText.Line.rite(ID + ".fine"));
        if (s.tier() >= 1) out.add(SignatureText.Line.rite(ID + ".fabled"));
        if (s.tier() >= 2) out.add(SignatureText.Line.rite(ID + ".mythic"));
        if (rite.flag("chain")) out.add(SignatureText.Line.rite(ID + ".chain", SignatureText.percent(CHAIN_GROWTH - 1)));
        out.add(SignatureText.Line.rite(ID + ".safe"));
        return out;
    }

    /**
     * What a cast of a Clay Art relic could do right now (for cast.PressBindings): loose the readied design on the cast;
     * sneak-cast sets everything off while any clay of yours is out, else digs clay when you look at some.
     */
    public static List<Action> actions(boolean anyOut, boolean diggable) {
        List<Action> out = new ArrayList<>();
        out.add(Action.of(RELEASE, 3, Input.CAST));
        if (anyOut) out.add(Action.of(DETONATE, 4, Input.SNEAK_CAST));
        else if (diggable) out.add(Action.of(DIG, 3, Input.SNEAK_CAST));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "earth", List.of("Kiln", "Potter's", "Terracotta"),
            "fire", List.of("Fired", "Glazed", "Burning"),
            "force", List.of("Bursting", "Volatile", "Ringing"));

    private static final List<String> NOUN = List.of("Clay", "Sculpture", "Kiln", "Figurine", "Masterpiece", "Art");

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        return "the " + rng.pick(ADJECTIVE.getOrDefault(ctx.leadElement(), List.of("Fleeting", "Explosive", "Sculpted"))) + " " + rng.pick(NOUN);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
