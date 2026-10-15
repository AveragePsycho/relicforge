package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Mutant Facsimile: a boss. A Facsimile grown to about twice the size, much tougher and
 * harder-hitting, with moves of its own ({@link FacsimileKit#BOSS}) and relics up to Fabled. It
 * fights in three stages: at two thirds and one third of its health it convulses and mutates,
 * growing a new part (and with it, often, a new move: {@link #mutate}), shedding lesser Facsimiles
 * and growing stronger. Pure Java: the numbers and the body changes; the entity acts on them.
 */
public final class Mutant {
    private Mutant() {}

    // --- size and numbers -----------------------------------------------------------------------

    public static final double SCALE_MIN = 1.6, SCALE_MAX = 1.8;
    /** Its hitbox caps (blocks): it needs room, but not a cathedral. */
    public static final double MAX_WIDTH = 3.0, MAX_HEIGHT = 5.6;
    public static final double BASE_HEALTH = 300, HEALTH_PER_PART_POINT = 4, MAX_HEALTH = 420;
    public static final double ATTACK_SCALE = 1.8, MAX_ATTACK = 24;
    public static final double ARMOR_BONUS = 8, MAX_ARMOR = 20;
    public static final double SPEED_SCALE = 0.95, KNOCKBACK_RESISTANCE = 0.9, FOLLOW = 64;
    public static final int XP = 150;
    /** Plans it can be built on: long, low bodies can't get a boss's bulk through the world. */
    public static final Set<String> PLANS = Set.of("upright", "hunched", "stacked", "crawler");
    /** Its own quirks are none that freeze it: a boss doesn't stop to be looked at. */
    public static final Set<String> QUIRKS = Set.of("owl", "mimic");

    /**
     * How much further its moves reach than an ordinary body's: about two thirds of the way to its
     * size (a long arm doesn't reach twice as far as its owner is wide).
     */
    public static double rangeScale(double bodyScale) {
        return Math.max(1, 1 + (bodyScale - 1) * 0.65);
    }

    /** Its numbers from an ordinary body's: the body's parts still lean them (bloated tougher, stilts faster). */
    public static BodyStats stats(BodyStats s, BodyGenome g, BodyAssembly.Assembled body) {
        // The part bonuses, without the ordinary base and its size-squared health.
        double size = g.scale();
        double partHealth = s.health() / Math.max(1e-6, size * size) - BodyStats.BASE_HEALTH;
        double health = clamp(BASE_HEALTH + partHealth * HEALTH_PER_PART_POINT, BASE_HEALTH * 0.8, MAX_HEALTH);
        double attack = clamp(s.attack() * ATTACK_SCALE, BodyStats.BASE_ATTACK * ATTACK_SCALE * 0.8, MAX_ATTACK);
        double width = clamp(body.widthBlocks(), 1.2, MAX_WIDTH);
        double height = clamp(body.heightBlocks(), 1.5, MAX_HEIGHT);
        double eye = clamp(body.eyeY() * body.scale() / 16.0, 0.5, height - 0.1);
        Set<FacsimileKit.Move> moves = java.util.EnumSet.noneOf(FacsimileKit.Move.class);
        moves.addAll(s.moves());
        moves.addAll(FacsimileKit.BOSS);
        return new BodyStats(health, s.speed() * SPEED_SCALE, clamp(s.armor() + ARMOR_BONUS, 0, MAX_ARMOR), attack,
                Math.max(KNOCKBACK_RESISTANCE, s.knockbackResistance()), FOLLOW, s.affinity(), width, height, eye,
                java.util.Collections.unmodifiableSet(moves));
    }

    // --- stages ---------------------------------------------------------------------------------

    /** Health shares (of max) below which it mutates: first at two thirds, then at one third. */
    public static final double[] THRESHOLDS = {2.0 / 3.0, 1.0 / 3.0};
    /** How long a mutation takes, ticks: it convulses, half-shielded (damage halved), then changes. */
    public static final int MUTATE_TICKS = 50;
    public static final double MUTATE_DAMAGE_TAKEN = 0.5;
    /** Lesser Facsimiles it sheds at each mutation. */
    public static final int[] SHED = {1, 2};
    /** Each stage hits harder and moves faster. */
    public static final double[] ATTACK_BY_STAGE = {1.0, 1.15, 1.3};
    public static final double[] SPEED_BY_STAGE = {1.0, 1.06, 1.12};
    /** It casts relics harder and more often than an ordinary bearer. */
    public static final double CAST_POWER = 1.3, COOLDOWN_SCALE = 1.1;

    /** The stage it should be at for this much health (0, 1 or 2): how many thresholds it's fallen past. */
    public static int stageFor(double health, double max) {
        if (max <= 0) return 0;
        int stage = 0;
        for (double t : THRESHOLDS) if (health < max * t) stage++;
        return stage;
    }

    /** Lesser Facsimiles keep this share of an ordinary one's health. */
    public static final double SHED_HEALTH = 0.5;

    // --- a party ---------------------------------------------------------------------------------

    /**
     * Players fighting it (survival or adventure, alive, within {@link #PARTY_RANGE} blocks) each
     * past the first add half its health, up to {@link #PARTY_MAX} counted, so a group doesn't
     * melt it in seconds and a lone player isn't asked for more.
     */
    public static final double PARTY_RANGE = 48, HEALTH_PER_EXTRA_PLAYER = 0.5;
    public static final int PARTY_MAX = 4;
    /** How often (ticks) it counts who's fighting it. */
    public static final int PARTY_CHECK_TICKS = 40;

    /** Its max-health multiplier for this many players nearby (1 for none or one). */
    public static double partyHealthScale(int players) {
        int n = Math.max(1, Math.min(PARTY_MAX, players));
        return 1 + HEALTH_PER_EXTRA_PLAYER * (n - 1);
    }

    // --- relics ----------------------------------------------------------------------------------

    /**
     * The relics it starts with: two Rares. Its Fabled relic awakens at its first mutation
     * ({@link #awakened}); at its second, all of them gain {@link #LEVEL_UP_AT_SECOND} levels.
     */
    public static final List<Rarity> START_RELICS = List.of(Rarity.RARE, Rarity.RARE);
    public static final Rarity AWAKENED = Rarity.FABLED;
    public static final int START_LEVEL = 3, LEVEL_UP_AT_SECOND = 3;

    /** The relic that awakens on reaching {@code stage}, or null. */
    public static Rarity awakened(int stage) {
        return stage == 1 ? AWAKENED : null;
    }

    // --- loot ------------------------------------------------------------------------------------

    /**
     * What it drops (never its own relics): heaps of lower-tier shards, steered by its body's
     * affinities. {@code looting} adds a few of each.
     */
    public record Loot(int uncommonShards, int rareShards) {}

    public static Loot loot(SeededRandom rng, int looting) {
        int l = Math.max(0, looting);
        return new Loot(18 + rng.nextInt(7) + 2 * l, 8 + rng.nextInt(5) + l);
    }

    // --- spawning --------------------------------------------------------------------------------

    /** Chance a natural Facsimile spawn this deep becomes a mutant instead. */
    public static final double SPAWN_CHANCE = 0.02;
    /** Only this deep (below this Y). */
    public static final int SPAWN_BELOW_Y = 0;
    /** Never within this many blocks of another one. */
    public static final double SPAWN_SPACING = 160;
    /** It rises out of the ground for this long, ticks, untouchable and still. */
    public static final int EMERGE_TICKS = 70;

    /**
     * Polish package 10: a natural one (a deep spawn's stand-in, not an effigy's, a Behemoth or a named one) that nobody
     * is fighting sinks away once no player has come within {@link #LONELY_RANGE} blocks for {@link #LONELY_TICKS}, so
     * they don't pile up in the deep where the spacing check can't see the ones in unloaded chunks. Checked every
     * {@link #LONELY_CHECK} ticks.
     */
    public static final double LONELY_RANGE = 128;
    public static final long LONELY_TICKS = 12000;
    public static final int LONELY_CHECK = 100;

    /** Whether a natural one that last had company at {@code lastNear} should sink away at {@code now}. */
    public static boolean sinksAway(long lastNear, long now, boolean fighting) {
        return !fighting && now - lastNear >= LONELY_TICKS;
    }

    // --- the body --------------------------------------------------------------------------------

    /**
     * A mutant's body: rolled like any other from the seed (skipping plans too long or low for its
     * size), then grown to boss size, stripped of freezing quirks and given at least one growth.
     */
    public static BodyGenome body(BodyPool pool, long seed) {
        return body(pool, seed, List.of());
    }

    /** A Sunken Facsimile's body grown into a Behemoth (rf135): about the size of a great one, so it can be ridden. */
    public static final double SEA_MOUNT_MIN = 2.2, SEA_MOUNT_MAX = 2.6;

    /**
     * A Behemoth's body (rf135, core.rank.BehemothCalamity): {@code "sky"} is a mutant's body that always has
     * wings, {@code "sea"} a Sunken Facsimile's fish or eel grown to {@link #SEA_MOUNT_MIN}, anything else
     * {@link #body(BodyPool, long)}.
     */
    public static BodyGenome mountBody(BodyPool pool, long seed, String kind) {
        if (kind.equals("sky")) return body(pool, seed, BodyGenerator.variantGrowths("aerial", seed));
        // Abyss step 6: a Leviathan relic's Behemoth is a small Leviathan.
        if (kind.equals("leviathan")) return com.jams.relicforge.core.backrooms.boss.LeviathanBody.small(pool, seed);
        if (!kind.equals("sea")) return body(pool, seed);
        BodyGenome g = BodyGenerator.sea(pool, seed, 99);
        SeededRandom rng = new SeededRandom(seed ^ 0x6D757461L);
        List<String> quirks = new ArrayList<>();
        for (String q : g.quirks()) if (QUIRKS.contains(q)) quirks.add(q);
        double scale = SEA_MOUNT_MIN + rng.nextDouble() * (SEA_MOUNT_MAX - SEA_MOUNT_MIN);
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                g.growths(), g.skin(), g.gait(), List.copyOf(quirks), scale, g.tint(), g.fixtures());
    }

    private static BodyGenome body(BodyPool pool, long seed, List<String> required) {
        BodyGenome g = null;
        for (int i = 0; i < 64; i++) {
            long s = seed + i * 0x9E3779B97F4A7C15L;
            BodyGenome c = required.isEmpty() ? BodyGenerator.generate(pool, s) : BodyGenerator.generate(pool, s, required);
            boolean grew = required.stream().allMatch(id -> c.growths().stream().anyMatch(gr -> gr.part().equals(id)));
            if (PLANS.contains(c.plan()) && grew || i == 63) {
                g = c;
                break;
            }
        }
        SeededRandom rng = new SeededRandom(seed ^ 0x6D757461L);
        List<String> quirks = new ArrayList<>();
        for (String q : g.quirks()) if (QUIRKS.contains(q)) quirks.add(q);
        double scale = SCALE_MIN + rng.nextDouble() * (SCALE_MAX - SCALE_MIN);
        g = new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                g.growths(), g.skin(), g.gait(), List.copyOf(quirks), scale, g.tint(), g.fixtures());
        if (g.growths().isEmpty()) {
            BodyGenome grown = addGrowth(pool, g, rng, false);
            if (grown != null) g = grown;
        }
        return g;
    }

    /**
     * A mutation: the body grows something new, preferring what gives it a move it lacks: blade or
     * grasping arms, a lamprey head, a spit gland or a brood sac; failing that, any new growth.
     * Deterministic for a seed; returns the body unchanged if nothing can change.
     */
    public static BodyGenome mutate(BodyPool pool, BodyGenome g, long seed, int stage) {
        SeededRandom rng = new SeededRandom(seed * 31 + stage);
        Set<FacsimileKit.Move> has = movesOf(pool, g);
        List<BodyGenome> withMove = new ArrayList<>();
        List<Integer> moveWeights = new ArrayList<>();
        // New arms, both sides.
        if (g.armL() != null) {
            for (String arm : List.of("blade", "grasping")) {
                BodyPart p = pool.get(BodyPart.Slot.ARM, arm).orElse(null);
                if (p == null || has.containsAll(FacsimileKit.kit(p.attacks()))) continue;
                withMove.add(new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), arm, arm, g.legL(), g.legR(),
                        g.growths(), g.skin(), g.gait(), g.quirks(), g.scale(), g.tint(), g.fixtures()));
                moveWeights.add(4);
            }
        }
        // A new head that lunges (its growths fall away with the old one).
        if (!has.contains(FacsimileKit.Move.LUNGE)) {
            for (String head : List.of("lamprey", "long_neck")) {
                if (pool.get(BodyPart.Slot.HEAD, head).isEmpty() || head.equals(g.head())) continue;
                List<BodyGenome.Growth> kept = new ArrayList<>();
                for (BodyGenome.Growth gr : g.growths()) if (gr.segment() >= 0) kept.add(gr);
                List<BodyGenome.Growth> keptFixtures = new ArrayList<>();
                for (BodyGenome.Growth fx : g.fixtures()) if (fx.segment() >= 0) keptFixtures.add(fx);
                withMove.add(new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), head, g.armL(), g.armR(), g.legL(), g.legR(),
                        List.copyOf(kept), g.skin(), g.gait(), g.quirks(), g.scale(), g.tint(), List.copyOf(keptFixtures)));
                moveWeights.add(3);
            }
        }
        // A growth with a move of its own.
        BodyGenome growth = addGrowth(pool, g, rng, true);
        if (growth != null) {
            withMove.add(growth);
            moveWeights.add(5);
        }
        if (!withMove.isEmpty()) {
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < withMove.size(); i++) idx.add(i);
            return withMove.get(rng.pickWeighted(idx, moveWeights::get));
        }
        BodyGenome any = addGrowth(pool, g, rng, false);
        return any != null ? any : g;
    }

    /** The moves a body's parts give it (not counting a mutant's own). */
    public static Set<FacsimileKit.Move> movesOf(BodyPool pool, BodyGenome g) {
        List<String> attacks = new ArrayList<>();
        for (BodyPart p : BodyStats.parts(pool, g)) attacks.addAll(p.attacks());
        return FacsimileKit.kit(attacks);
    }

    /** Every tag the body's parts carry, as the generator saw them. */
    private static Set<String> tags(BodyPool pool, BodyGenome g) {
        Set<String> tags = new HashSet<>();
        for (BodyPart p : BodyStats.parts(pool, g)) {
            tags.addAll(p.provides());
            tags.add(p.slot().id() + ":" + p.id());
        }
        return tags;
    }

    /**
     * The body with one more growth on a free socket (one that fits its tags), or null.
     *
     * @param moving only growths that give a move it doesn't have yet
     */
    private static BodyGenome addGrowth(BodyPool pool, BodyGenome g, SeededRandom rng, boolean moving) {
        BodyPart torso = pool.get(BodyPart.Slot.TORSO, g.torso()).orElse(null);
        BodyPart head = pool.get(BodyPart.Slot.HEAD, g.head()).orElse(null);
        if (torso == null) return null;
        Set<String> used = g.takenSockets();   // (fixtures' sockets too)
        List<String[]> free = new ArrayList<>();
        for (int s = 0; s < Math.max(1, g.segments()); s++) {
            for (String name : torso.sockets().keySet()) {
                if (BodyAssembly.isGrowthSocket(name) && !used.contains(s + "/" + name)) free.add(new String[]{Integer.toString(s), name});
            }
        }
        if (head != null) {
            for (String name : head.sockets().keySet()) {
                if (BodyAssembly.isGrowthSocket(name) && !used.contains("-1/" + name)) free.add(new String[]{"-1", name});
            }
        }
        if (free.isEmpty()) return null;
        Set<String> tags = tags(pool, g);
        Set<FacsimileKit.Move> has = movesOf(pool, g);
        List<BodyPart> options = new ArrayList<>();
        for (BodyPart p : pool.parts(BodyPart.Slot.GROWTH)) {
            if (p.weight() <= 0 || !p.fits(tags)) continue;
            if (free.stream().noneMatch(s -> p.attach().contains(s[1]))) continue;
            Set<FacsimileKit.Move> gives = FacsimileKit.kit(p.attacks());
            if (moving && (gives.isEmpty() || has.containsAll(gives))) continue;
            options.add(p);
        }
        if (options.isEmpty()) return null;
        BodyPart p = rng.pickWeighted(options, BodyPart::weight);
        List<String[]> spots = free.stream().filter(s -> p.attach().contains(s[1])).toList();
        String[] spot = rng.pick(spots);
        List<BodyGenome.Growth> growths = new ArrayList<>(g.growths());
        growths.add(new BodyGenome.Growth(p.id(), Integer.parseInt(spot[0]), spot[1]));
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                List.copyOf(growths), g.skin(), g.gait(), g.quirks(), g.scale(), g.tint(), g.fixtures());
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
