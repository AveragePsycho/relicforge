package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.SignatureText;
import com.jams.relicforge.core.swarm.SwarmSpec;
import com.jams.relicforge.core.swarm.SwarmSpecies;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Swarm, a cornerstone rite (idea 13): a living cloud of tiny creatures of the relic's element (wasps, sparks,
 * embers, crows, moths, motes) lives in the relic. Send it where you aim, split it into squads, shape it into a shield,
 * a spear or wings, and at Mythic scatter yourself into it. It grows by feeding (kills, and the flowers, ore and glowing
 * things it grazes), and from Fabled you raise queens from what it ate and cross them; the reigning queen's traits
 * shape the whole swarm (core.swarm). The colony lives on the relic stack; runtime swarm.SwarmService.
 *
 * <p>Ranks: Rare a cloud (one squad, no queens); Fabled shapes, two squads and two queens of up to two traits; Mythic
 * scattering, three squads and three queens of up to three. Standing alone it keeps half again as many motes, stings
 * harder, and has a squad and (Fabled up) a queen slot more.
 *
 * <p>The {@code swarm} delivery performs it on a cast; any other relic that rolls it sends its swarm after what it hits
 * (trigger {@link Rite#HIT}) for a short sortie.
 *
 * <p>Parameters: species, motes (cap), start, sting, radius, range, squads, queens, traits, shapes, scatter, hive (the
 * hive_mind motif), brood (the brood modifier), and for a hit rite chance, sortie and cooldown. Numbers in
 * {@link SwarmSpec}.
 */
public final class SwarmRite implements RiteKind {
    public static final String ID = "swarm";

    static final int[] CAP = {12, 16, 24, 40, 64};
    static final int[] SQUADS = {1, 1, 1, 2, 3};
    static final int[] QUEENS = {0, 0, 0, 2, 3};
    static final int[] TRAITS = {0, 0, 0, 2, 3};

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Rarity minRarity() {
        return Rarity.RARE;
    }

    /** It needs a cast or hits to send it after. */
    @Override
    public boolean fits(RiteContext ctx) {
        return ctx.hasDelivery();
    }

    @Override
    public int affinity(RiteContext ctx) {
        int w = 0;
        if (ctx.hasElement("verdant")) w += 3;
        if (ctx.hasElement("corrosive")) w += 2;
        if (ctx.hasElement("shadow")) w += 1;
        if (ctx.hasElement("lightning")) w += 1;
        return w;
    }

    @Override
    public Rite compose(RiteContext ctx, SeededRandom rng, double budget) {
        int t = ctx.tier();
        boolean alone = ctx.standsAlone(), brood = ctx.has("brood");
        boolean cast = ctx.castsAs(ID);
        double cap = CAP[t] * (brood ? 1.5 : 1) * (alone ? 1.5 : 1);
        int motes = (int) Math.round(cap);
        double sting = (0.35 + 0.05 * t + rng.fork("sting").nextDouble(-0.04, 0.04)) * (alone ? 1.2 : 1);
        // Sent after hits it's out only for a while, so each sting counts for a little more.
        if (!cast) sting *= 1.15;
        int squads = Math.min(4, SQUADS[t] + (alone ? 1 : 0));
        int queens = QUEENS[t] + (alone && QUEENS[t] > 0 ? 1 : 0);
        String species = SwarmSpecies.forElement(ctx.leadElement()).id();
        Object[] kv = {"species", species, "motes", motes, "start", Math.max(4, motes / 3), "sting", round(sting),
                "radius", round(2.0 + 0.25 * t), "range", 16 + 4 * t, "squads", squads, "queens", queens, "traits", TRAITS[t],
                "shapes", ctx.rarity().atLeast(Rarity.FABLED) && cast, "scatter", ctx.rarity().atLeast(Rarity.MYTHIC) && cast,
                "hive", ctx.has("hive_mind"), "brood", brood};
        if (cast) return Rite.of(ID, Rite.CAST, kv);
        Object[] hit = java.util.Arrays.copyOf(kv, kv.length + 6);
        hit[kv.length] = "chance";
        hit[kv.length + 1] = round(Math.min(0.35, 0.12 + 0.03 * t) * (alone ? 1.5 : 1));
        hit[kv.length + 2] = "sortie";
        hit[kv.length + 3] = 6 + t + (alone ? 3 : 0);
        hit[kv.length + 4] = "cooldown";
        hit[kv.length + 5] = alone ? 6 : 8;
        return Rite.of(ID, Rite.HIT, hit);
    }

    @Override
    public List<SignatureText.Line> explain(Rite rite, String signatureName, double refDamage) {
        SwarmSpec s = SwarmSpec.of(rite);
        List<SignatureText.Line> out = new ArrayList<>();
        Object kind = new com.jams.relicforge.core.explain.PowerExplainer.Key("swarm.relicforge.species." + s.species().id());
        if (rite.trigger().equals(Rite.CAST)) out.add(SignatureText.Line.rite(ID + ".cast", s.cap(), (int) s.range()));
        else out.add(SignatureText.Line.rite(ID + ".hit", SignatureText.percent(s.chance()), s.sortie()));
        out.add(SignatureText.Line.rite(ID + ".kind", kind, SignatureText.percent(s.sting()), String.format(Locale.ROOT, "%.1f", s.radius())));
        out.add(SignatureText.Line.rite(ID + ".feed", new com.jams.relicforge.core.explain.PowerExplainer.Key("swarm.relicforge.food." + s.species().favourite.id()), s.start()));
        if (s.squads() > 1) out.add(SignatureText.Line.rite(ID + ".squads", s.squads()));
        if (s.shapes()) out.add(SignatureText.Line.rite(ID + ".shapes"));
        if (s.scatter()) out.add(SignatureText.Line.rite(ID + ".scatter"));
        if (s.queens() > 0) out.add(SignatureText.Line.rite(ID + ".queens", s.queens(), s.traits()));
        if (s.hive()) out.add(SignatureText.Line.rite(ID + ".hive"));
        return out;
    }

    private static final Map<String, List<String>> ADJECTIVE = Map.of(
            "wasps", List.of("Humming", "Stinging", "Golden"),
            "sparks", List.of("Crackling", "Static", "Arcing"),
            "embers", List.of("Smouldering", "Cinder", "Kindling"),
            "crows", List.of("Carrion", "Black", "Raucous"),
            "moths", List.of("Pale", "Rimed", "Lantern"),
            "motes", List.of("Drifting", "Glimmering", "Whispering"));
    private static final Map<String, List<String>> NOUN = Map.of(
            "wasps", List.of("Hive", "Brood", "Nest"),
            "sparks", List.of("Swarm", "Cloud", "Spray"),
            "embers", List.of("Drift", "Swarm", "Flurry"),
            "crows", List.of("Murder", "Flock", "Rookery"),
            "moths", List.of("Flutter", "Cloud", "Host"),
            "motes", List.of("Swarm", "Host", "Cloud"));

    @Override
    public String name(Rite rite, RiteContext ctx, SeededRandom rng) {
        String sp = rite.str("species", "motes");
        return "the " + rng.pick(ADJECTIVE.getOrDefault(sp, ADJECTIVE.get("motes"))) + " " + rng.fork("noun").pick(NOUN.getOrDefault(sp, NOUN.get("motes")));
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
