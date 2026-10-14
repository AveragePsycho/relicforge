package com.jams.relicforge.core.facsimile;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Rolls a Facsimile's body from a seed: plan, torso, head, limbs (sometimes mismatched left and
 * right), a few growths on free sockets, skin, gait and one or two quirks. Each pick must fit the
 * tags of everything picked before it. Fixtures are never rolled: a boss's builder adds them
 * ({@link #withFixture}), and a level's own heads and legs never come up ({@link #levelGated}).
 */
public final class BodyGenerator {
    private BodyGenerator() {}

    /** Chance the right arm (or leg) is a different part from the left. */
    public static final double MISMATCH_CHANCE = 0.25;
    public static final double SECOND_QUIRK_CHANCE = 0.35;
    private static final int[] GROWTH_WEIGHTS = {30, 40, 20, 10}; // none, one, two, three

    public static BodyGenome generate(BodyPool pool, long seed) {
        return generate(pool, seed, false);
    }

    /**
     * A brood sac's spawn: a small body (about half size, so frail), from the same parts but never
     * one that births more (parts that exclude "minion"), with at most one growth and no quirks.
     */
    public static BodyGenome minion(BodyPool pool, long seed) {
        return generate(pool, seed, true);
    }

    /**
     * A body made for somewhere: rolled as usual, but grown {@code required} first (each on a free
     * socket it fits; a part that can't fit is left out), then up to its usual count of others.
     * The sunken ones are grown gills (and often a fin); the winged ones, wings.
     */
    public static BodyGenome generate(BodyPool pool, long seed, List<String> required) {
        return generate(pool, seed, false, required);
    }

    /** What a variant grows: {@code "aerial"} wings. (The sunken kind is a fish now: see {@link #sea}.) */
    public static List<String> variantGrowths(String variant, long seed) {
        return switch (variant) {
            case "aerial" -> List.of("wings");
            default -> List.of();
        };
    }

    /**
     * How big a sea body grows. Each has a range of scale and a weight; the bigger ones need deeper
     * water ({@code room}, blocks of it top to bottom where it spawns), and an eel never grows past great.
     */
    public enum Size {
        // (rf55: all of them bigger; a common one is half again a person's size.)
        SMALL(0.9, 1.25, 12, 0), COMMON(1.4, 1.9, 46, 3), GREAT(2.1, 2.8, 30, 6), MEGALODON(3.2, 4.2, 12, 12);

        public final double min, max, room;
        public final int weight;

        Size(double min, double max, int weight, double room) {
            this.min = min;
            this.max = max;
            this.weight = weight;
            this.room = room;
        }

        /** Which size a body of this scale counts as. */
        public static Size of(double scale) {
            if (scale >= 3.0) return MEGALODON;
            if (scale >= 2.0) return GREAT;
            if (scale < 1.3) return SMALL;
            return COMMON;
        }
    }

    private static final int[] SEA_GROWTH_WEIGHTS = {25, 40, 25, 10}; // none, one, two, three besides fins, tail and remnants
    /** How often a fish's fins match, differ, or one is torn off. */
    private static final double PECS_MATCH = 0.45, PECS_DIFFER = 0.4;

    /**
     * A Sunken Facsimile: a fish or an eel, from sea parts only (the "sea" tag every land part
     * excludes). Always pectoral fins (as often mismatched, or one torn to a stump, as a pair) and a
     * tail on the end of the body; one to three remnants of the people it took (a face, an arm, a
     * wound...); then up to three more growths; a size from {@link Size}, as deep water allows.
     */
    public static BodyGenome sea(BodyPool pool, long seed, double room) {
        return sea(pool, seed, room, SeaForm.FISH, false);
    }

    /** How often each {@link Size} turns up in the Abyss, where the water is always wide and deep: the big ones far more often. */
    private static final int[] ABYSS_SIZE_WEIGHTS = {6, 30, 38, 26};
    /** A fry's scale: smaller than any other Sunken Facsimile. */
    public static final double FRY_MIN = 0.5, FRY_MAX = 0.75;

    /**
     * A Sunken Facsimile grown as {@code form} (Abyss step 3, see {@link SeaForm}); {@code abyss}: grown in the Abyss, where
     * sizes skew big. A fish is grown exactly as {@link #sea(BodyPool, long, double)} always grew one. A bell gets stinging
     * tendrils round its rim (and its remnants trail under it); a crab two pincers, two legs and more legs down its flanks;
     * a fry a face for a head and nothing more than its fins and tail; an angler the angler's head and its lure.
     */
    public static BodyGenome sea(BodyPool pool, long seed, double room, SeaForm form, boolean abyss) {
        SeededRandom rng = new SeededRandom(seed ^ 0x5EA5EA5EAL);
        Set<String> tags = new HashSet<>();
        tags.add("sea");
        if (form == SeaForm.BELL) tags.add("bell_form");
        if (form == SeaForm.CRAWLER) tags.add("crab_form");
        BodyPart plan = forced(pool, BodyPart.Slot.PLAN, form.plan(), tags, rng);
        BodyPart torso = pick(pool, BodyPart.Slot.TORSO, tags, rng, null);
        int[] range = plan.plan().segments();
        int segments = range[0] + (range[1] > range[0] ? rng.nextInt(range[1] - range[0] + 1) : 0);
        BodyPart head = form == SeaForm.ANGLER ? forced(pool, BodyPart.Slot.HEAD, "angler", tags, rng)
                : form == SeaForm.FRY ? faceHead(pool, tags, rng) : pick(pool, BodyPart.Slot.HEAD, tags, rng, null);
        String armL = null, armR = null, legL = null, legR = null;
        if (form == SeaForm.CRAWLER) {
            armL = armR = pick(pool, BodyPart.Slot.ARM, tags, rng, null).id();
            legL = legR = pick(pool, BodyPart.Slot.LEG, tags, rng, null).id();
        }

        List<BodyGenome.Growth> growths = new ArrayList<>();
        List<String[]> free = freeSockets(pool, torso, head, segments);
        boolean finned = form == SeaForm.FISH || form == SeaForm.FRY || form == SeaForm.ANGLER;
        if (finned) {
            // Its fins: a pair, or (more often than not) two that don't match, or one torn away to a stump.
            BodyPart pec = pickGrowth(pool, tags, rng, "pec_l");
            if (pec != null) {
                BodyPart right = pec;
                double r = rng.nextDouble();
                if (r >= PECS_MATCH + PECS_DIFFER) right = pool.get(BodyPart.Slot.GROWTH, "stump").filter(g -> g.fits(tags)).orElse(pec);
                else if (r >= PECS_MATCH) right = pickGrowth(pool, tags, rng, "pec_l");
                if (right == null) right = pec;
                boolean flip = rng.chance(0.5);   // (whichever side)
                growths.add(new BodyGenome.Growth((flip ? right : pec).id(), 0, "pec_l"));
                growths.add(new BodyGenome.Growth((flip ? pec : right).id(), 0, "pec_r"));
                tags.addAll(pec.provides());
                tags.addAll(right.provides());
            }
            BodyPart tail = pickGrowth(pool, tags, rng, "fluke");
            if (tail != null) {
                growths.add(new BodyGenome.Growth(tail.id(), segments - 1, "fluke"));
                tags.addAll(tail.provides());
            }
            free.removeIf(s -> s[1].equals("pec_l") || s[1].equals("pec_r") || s[1].equals("fluke"));
        }
        // A bell's rim is hung with stinging tendrils all the way round; a crab has more legs down its flanks; an
        // angler has its lure.
        if (form == SeaForm.BELL) fill(pool, tags, free, growths, "stinging_tendrils", "rim_a", "rim_b", "rim_c", "rim_d");
        if (form == SeaForm.CRAWLER) fill(pool, tags, free, growths, "crab_legs", "side_l", "side_r");
        if (form == SeaForm.ANGLER) fill(pool, tags, free, growths, "lure", "crown");
        // What's left of the people it took: always one, often two, now and then three (a bell, always two: it trails them).
        int remnants = 1 + (rng.chance(0.55) ? 1 : 0) + (rng.chance(0.2) ? 1 : 0);
        int wanted = rng.pickWeighted(List.of(0, 1, 2, 3), c -> SEA_GROWTH_WEIGHTS[c]);
        if (form == SeaForm.BELL) remnants = Math.max(2, remnants);
        if (form == SeaForm.FRY) remnants = wanted = 0;   // (one face each: its head)
        for (int i = 0; i < remnants + wanted && !free.isEmpty(); i++) {
            boolean remnant = i < remnants;
            List<BodyPart> options = new ArrayList<>();
            for (BodyPart g : pool.parts(BodyPart.Slot.GROWTH)) {
                if (g.weight() > 0 && g.fits(tags) && !g.attach().contains("pec_l") && !g.attach().contains("fluke")
                        && (!remnant || g.provides().contains("remnant"))
                        && free.stream().anyMatch(s -> g.attach().contains(s[1]))) options.add(g);
            }
            if (options.isEmpty()) continue;
            BodyPart g = rng.pickWeighted(options, BodyPart::weight);
            List<String[]> spots = free.stream().filter(s -> g.attach().contains(s[1])).toList();
            String[] spot = rng.pick(spots);
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
            tags.addAll(g.provides());
        }

        BodyPart skin = pick(pool, BodyPart.Slot.SKIN, tags, rng, null);
        BodyPart gait = form == SeaForm.CRAWLER ? forced(pool, BodyPart.Slot.GAIT, "sea_scuttle", tags, rng)
                : form == SeaForm.BELL ? forced(pool, BodyPart.Slot.GAIT, "sway", tags, rng) : pick(pool, BodyPart.Slot.GAIT, tags, rng, null);
        List<String> quirks = new ArrayList<>();
        BodyPart q1 = pick(pool, BodyPart.Slot.QUIRK, tags, rng, null);
        quirks.add(q1.mode());
        if (rng.chance(SECOND_QUIRK_CHANCE)) {
            BodyPart second = pool.get(BodyPart.Slot.QUIRK, pickOther(pool, BodyPart.Slot.QUIRK, tags, rng, q1)).orElse(q1);
            if (!quirks.contains(second.mode())) quirks.add(second.mode());
        }
        List<Integer> tints = skin.skin().tints();
        int tint = tints.get(rng.nextInt(tints.size()));
        double scale;
        if (form == SeaForm.FRY) {
            scale = rng.nextDouble(FRY_MIN, FRY_MAX);
        } else {
            // An eel never grows to a megalodon, nor does a bell or a crab.
            boolean capped = plan.provides().contains("eel_body") || form == SeaForm.BELL || form == SeaForm.CRAWLER;
            List<Size> sizes = new ArrayList<>();
            for (Size z : Size.values()) if (z.room <= room && !(capped && z == Size.MEGALODON)) sizes.add(z);
            Size size = rng.pickWeighted(sizes, z -> abyss ? ABYSS_SIZE_WEIGHTS[z.ordinal()] : z.weight);
            scale = rng.nextDouble(size.min, size.max);
        }
        return new BodyGenome(seed, plan.id(), torso.id(), segments, head.id(), armL, armR, legL, legR, List.copyOf(growths),
                skin.id(), gait.mode(), List.copyOf(quirks), scale, tint);
    }

    /** The part by id if there is one ({@code id} null: picked as usual); its tags taken on either way. */
    private static BodyPart forced(BodyPool pool, BodyPart.Slot slot, String id, Set<String> tags, SeededRandom rng) {
        BodyPart p = id == null ? null : pool.get(slot, id).orElse(null);
        if (p == null) return pick(pool, slot, tags, rng, null);
        tags.addAll(p.provides());
        tags.add(slot.id() + ":" + p.id());
        return p;
    }

    /** A head that is someone's face (a fry's: one face each). */
    private static BodyPart faceHead(BodyPool pool, Set<String> tags, SeededRandom rng) {
        List<BodyPart> options = new ArrayList<>();
        for (BodyPart h : pool.parts(BodyPart.Slot.HEAD)) if (h.weight() > 0 && h.fits(tags) && h.provides().contains("face")) options.add(h);
        if (options.isEmpty()) return pick(pool, BodyPart.Slot.HEAD, tags, rng, null);
        BodyPart h = rng.pickWeighted(options, BodyPart::weight);
        tags.addAll(h.provides());
        tags.add(BodyPart.Slot.HEAD.id() + ":" + h.id());
        return h;
    }

    /** {@code id} in every one of these sockets that is free (a right-hand one mirrored, as everywhere). */
    private static void fill(BodyPool pool, Set<String> tags, List<String[]> free, List<BodyGenome.Growth> growths, String id, String... sockets) {
        BodyPart g = pool.get(BodyPart.Slot.GROWTH, id).filter(p -> p.fits(tags)).orElse(null);
        if (g == null) return;
        for (String socket : sockets) {
            String[] spot = free.stream().filter(s -> s[1].equals(socket)).findFirst().orElse(null);
            if (spot == null) continue;
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
        }
        tags.addAll(g.provides());
    }

    /** A growth for a socket the sea generator fills itself (the fins' or the tail's), weighted; null if none fits. */
    private static BodyPart pickGrowth(BodyPool pool, Set<String> tags, SeededRandom rng, String socket) {
        List<BodyPart> options = new ArrayList<>();
        for (BodyPart g : pool.parts(BodyPart.Slot.GROWTH)) if (g.weight() > 0 && g.fits(tags) && g.attach().contains(socket)) options.add(g);
        return options.isEmpty() ? null : rng.pickWeighted(options, BodyPart::weight);
    }

    private static BodyGenome generate(BodyPool pool, long seed, boolean minion) {
        return generate(pool, seed, minion, List.of());
    }

    private static BodyGenome generate(BodyPool pool, long seed, boolean minion, List<String> required) {
        SeededRandom rng = new SeededRandom(seed);
        Set<String> tags = new HashSet<>();
        if (minion) tags.add("minion");
        BodyPart plan = pick(pool, BodyPart.Slot.PLAN, tags, rng, null);
        BodyPart torso = pick(pool, BodyPart.Slot.TORSO, tags, rng, null);
        int[] range = plan.plan().segments();
        int segments = range[0] + (range[1] > range[0] ? rng.nextInt(range[1] - range[0] + 1) : 0);
        BodyPart head = pick(pool, BodyPart.Slot.HEAD, tags, rng, null);

        boolean arms = usesLimb(plan, "arm"), legs = usesLimb(plan, "leg");
        String armL = null, armR = null, legL = null, legR = null;
        if (arms) {
            BodyPart l = pick(pool, BodyPart.Slot.ARM, tags, rng, null);
            armL = l.id();
            armR = rng.chance(MISMATCH_CHANCE) ? pickOther(pool, BodyPart.Slot.ARM, tags, rng, l) : armL;
        }
        if (legs) {
            BodyPart l = pick(pool, BodyPart.Slot.LEG, tags, rng, null);
            legL = l.id();
            legR = rng.chance(MISMATCH_CHANCE) ? pickOther(pool, BodyPart.Slot.LEG, tags, rng, l) : legL;
        }

        List<BodyGenome.Growth> growths = new ArrayList<>();
        int wanted = rollCount(rng);
        if (minion) wanted = Math.min(wanted, 1);
        List<String[]> free = freeSockets(pool, torso, head, segments);
        for (String id : required) {
            // (Its own stream, so a body without requirements rolls exactly as it always did.)
            BodyPart g = pool.get(BodyPart.Slot.GROWTH, id).orElse(null);
            if (g == null || !g.fits(tags)) continue;
            List<String[]> spots = free.stream().filter(s -> g.attach().contains(s[1])).toList();
            if (spots.isEmpty()) continue;
            String[] spot = new SeededRandom(seed ^ Seeds.ofString(id)).pick(spots);
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
            tags.addAll(g.provides());
            wanted = Math.max(0, wanted - 1);
        }
        for (int i = 0; i < wanted && !free.isEmpty(); i++) {
            List<BodyPart> options = new ArrayList<>();
            for (BodyPart g : pool.parts(BodyPart.Slot.GROWTH)) {
                if (g.weight() > 0 && g.fits(tags) && free.stream().anyMatch(s -> g.attach().contains(s[1]))) options.add(g);
            }
            if (options.isEmpty()) break;
            BodyPart g = rng.pickWeighted(options, BodyPart::weight);
            List<String[]> spots = free.stream().filter(s -> g.attach().contains(s[1])).toList();
            String[] spot = rng.pick(spots);
            free.remove(spot);
            growths.add(new BodyGenome.Growth(g.id(), Integer.parseInt(spot[0]), spot[1]));
            tags.addAll(g.provides());
        }

        BodyPart skin = pick(pool, BodyPart.Slot.SKIN, tags, rng, null);
        BodyPart gait = pick(pool, BodyPart.Slot.GAIT, tags, rng, null);
        List<String> quirks = new ArrayList<>();
        BodyPart q1 = pick(pool, BodyPart.Slot.QUIRK, tags, rng, null);
        if (!minion) quirks.add(q1.mode());
        if (!minion && rng.chance(SECOND_QUIRK_CHANCE)) {
            String q2 = pickOther(pool, BodyPart.Slot.QUIRK, tags, rng, q1);
            BodyPart second = pool.get(BodyPart.Slot.QUIRK, q2).orElse(q1);
            if (!quirks.contains(second.mode())) quirks.add(second.mode());
        }
        List<Integer> tints = skin.skin().tints();
        int tint = tints.get(rng.nextInt(tints.size()));
        double scale = minion ? rng.nextDouble(0.45, 0.55) : rng.nextDouble(0.92, 1.12);
        BodyGenome body = new BodyGenome(seed, plan.id(), torso.id(), segments, head.id(), armL, armR, legL, legR, List.copyOf(growths),
                skin.id(), gait.mode(), List.copyOf(quirks), scale, tint);
        return sizeWings(pool, body);
    }

    /** The fixtures made of one level's furniture: those that provide {@code levelTag} ("level:lobby"), in id order. */
    public static List<BodyPart> fixtures(BodyPool pool, String levelTag) {
        List<BodyPart> out = new ArrayList<>();
        for (BodyPart p : pool.parts(BodyPart.Slot.FIXTURE)) if (p.provides().contains(levelTag)) out.add(p);
        return out;
    }

    /**
     * The body with a fixture grown on: on the first socket name in the fixture's {@code attach} list (it's in order of
     * preference) that's free on some torso or the head, the torso picked by {@code rng} if more than one has it free.
     * Growths and fixtures share sockets, so a taken one is never doubled up. Unchanged if the fixture is unknown or
     * nowhere is free.
     */
    public static BodyGenome withFixture(BodyPool pool, BodyGenome g, String fixtureId, SeededRandom rng) {
        BodyPart fx = pool.get(BodyPart.Slot.FIXTURE, fixtureId).orElse(null);
        if (fx == null) return g;
        List<String[]> free = fixtureSockets(pool, g);
        for (String name : fx.attach()) {
            List<String[]> spots = free.stream().filter(s -> s[1].equals(name)).toList();
            if (spots.isEmpty()) continue;
            String[] spot = spots.size() == 1 ? spots.get(0) : rng.pick(spots);
            return add(g, new BodyGenome.Growth(fx.id(), Integer.parseInt(spot[0]), spot[1]));
        }
        return g;
    }

    /** The body with a fixture on exactly that socket ({@code segment} -1 for the head's), if it's free and the fixture takes it. */
    public static BodyGenome withFixture(BodyPool pool, BodyGenome g, String fixtureId, int segment, String socket) {
        BodyPart fx = pool.get(BodyPart.Slot.FIXTURE, fixtureId).orElse(null);
        if (fx == null || !fx.attach().contains(socket)) return g;
        for (String[] s : fixtureSockets(pool, g)) {
            if (s[1].equals(socket) && Integer.parseInt(s[0]) == segment) return add(g, new BodyGenome.Growth(fx.id(), segment, socket));
        }
        return g;
    }

    private static BodyGenome add(BodyGenome g, BodyGenome.Growth fixture) {
        List<BodyGenome.Growth> fixtures = new ArrayList<>(g.fixtures());
        fixtures.add(fixture);
        return g.withFixtures(fixtures);
    }

    /** Free sockets a fixture could take (torsos', then the head's, each in name order), as (segment, name). */
    private static List<String[]> fixtureSockets(BodyPool pool, BodyGenome g) {
        Set<String> taken = g.takenSockets();
        List<String[]> out = new ArrayList<>();
        BodyPart torso = pool.get(BodyPart.Slot.TORSO, g.torso()).orElse(null);
        BodyPart head = pool.get(BodyPart.Slot.HEAD, g.head()).orElse(null);
        if (torso != null) {
            for (int s = 0; s < Math.max(1, g.segments()); s++) {
                for (String name : new java.util.TreeSet<>(torso.sockets().keySet())) {
                    if (BodyAssembly.isFixtureSocket(name) && !taken.contains(s + "/" + name)) out.add(new String[]{Integer.toString(s), name});
                }
            }
        }
        if (head != null) {
            for (String name : new java.util.TreeSet<>(head.sockets().keySet())) {
                if (BodyAssembly.isFixtureSocket(name) && !taken.contains("-1/" + name)) out.add(new String[]{"-1", name});
            }
        }
        return out;
    }

    /** Wing sizes, by how much bigger than the plain pair (see tools/gen_facsimile.py). */
    private static final String[] WINGS = {"wings", "wings_broad", "wings_vast"};
    private static final double[] WING_SIZE = {1.0, 1.3, 1.65};
    /** How long one wing should be against the body it carries, and how long the plain one is (pixels). */
    static final double WING_TO_BODY = 0.75, WING_LENGTH = 30;

    /**
     * Wings that suit the body: each one about three quarters of the body's length, so a long or tall
     * one gets the broad or the vast pair instead of the plain one.
     */
    static BodyGenome sizeWings(BodyPool pool, BodyGenome g) {
        int at = -1;
        for (int i = 0; i < g.growths().size(); i++) if (java.util.Arrays.asList(WINGS).contains(g.growths().get(i).part())) at = i;
        if (at < 0) return g;
        List<BodyGenome.Growth> without = new ArrayList<>(g.growths());
        BodyGenome.Growth wing = without.remove(at);
        BodyAssembly.Assembled a = BodyAssembly.assemble(pool, new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(),
                g.armL(), g.armR(), g.legL(), g.legR(), List.copyOf(without), g.skin(), g.gait(), g.quirks(), 1, g.tint(), g.fixtures()));
        double length = Math.max(a.max()[1] - a.min()[1], Math.max(a.max()[0] - a.min()[0], a.max()[2] - a.min()[2]));
        double want = length * WING_TO_BODY / WING_LENGTH;
        int best = 0;
        for (int i = 1; i < WINGS.length; i++) if (Math.abs(WING_SIZE[i] - want) < Math.abs(WING_SIZE[best] - want)) best = i;
        if (pool.get(BodyPart.Slot.GROWTH, WINGS[best]).isEmpty()) return g;
        List<BodyGenome.Growth> growths = new ArrayList<>(g.growths());
        growths.set(at, new BodyGenome.Growth(WINGS[best], wing.segment(), wing.socket()));
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                List.copyOf(growths), g.skin(), g.gait(), g.quirks(), g.scale(), g.tint(), g.fixtures());
    }

    static boolean usesLimb(BodyPart plan, String kind) {
        return plan.plan().limbs().values().stream().anyMatch(l -> l.kind().equals(kind))
                || plan.plan().extraLimbs().values().stream().anyMatch(l -> l.kind().equals(kind));
    }

    private static int rollCount(SeededRandom rng) {
        List<Integer> counts = List.of(0, 1, 2, 3);
        return rng.pickWeighted(counts, c -> GROWTH_WEIGHTS[c]);
    }

    /** Growth sockets on every torso and on the head, as (segment, name); the head is segment -1. */
    private static List<String[]> freeSockets(BodyPool pool, BodyPart torso, BodyPart head, int segments) {
        // (In name order: a part's sockets are an immutable map, whose order changes from one run of the
        // game to the next, and a seed has to grow the same body every time.)
        List<String[]> out = new ArrayList<>();
        for (int s = 0; s < segments; s++) {
            for (String name : new java.util.TreeSet<>(torso.sockets().keySet())) {
                if (BodyAssembly.isGrowthSocket(name)) out.add(new String[]{Integer.toString(s), name});
            }
        }
        for (String name : new java.util.TreeSet<>(head.sockets().keySet())) if (BodyAssembly.isGrowthSocket(name)) out.add(new String[]{"-1", name});
        return out;
    }

    /**
     * A part only one level's bodies are made of (the Lobby's monitor head, its office-chair legs): it requires a
     * "level:" tag that only the level's own parts provide, so it never rolls on an ordinary body, not even as a
     * last resort.
     */
    public static boolean levelGated(BodyPart p) {
        for (String t : p.requiresAny()) if (t.startsWith(LEVEL_TAG)) return true;
        return false;
    }

    /** The prefix of the tags a level's parts provide (and its gated parts require): "level:lobby". */
    public static final String LEVEL_TAG = "level:";

    private static BodyPart pick(BodyPool pool, BodyPart.Slot slot, Set<String> tags, SeededRandom rng, BodyPart not) {
        List<BodyPart> options = new ArrayList<>();
        for (BodyPart p : pool.parts(slot)) if (p.weight() > 0 && p.fits(tags) && p != not) options.add(p);
        if (options.isEmpty()) {
            // Nothing fits what's been picked: take anything in the slot rather than fail (but never a level's own part).
            for (BodyPart p : pool.parts(slot)) if (p.weight() > 0 && p != not && !levelGated(p)) options.add(p);
        }
        if (options.isEmpty() && not != null) options.add(not);
        if (options.isEmpty()) throw new IllegalStateException("no Facsimile parts for " + slot.id());
        BodyPart p = rng.pickWeighted(options, BodyPart::weight);
        tags.addAll(p.provides());
        tags.add(slot.id() + ":" + p.id());
        return p;
    }

    private static String pickOther(BodyPool pool, BodyPart.Slot slot, Set<String> tags, SeededRandom rng, BodyPart not) {
        return pick(pool, slot, tags, rng, not).id();
    }
}
