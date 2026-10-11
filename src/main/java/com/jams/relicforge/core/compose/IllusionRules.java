package com.jams.relicforge.core.compose;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Senses and illusions (rf225; runtime in effect.Illusions, client.SenseRenderer, client.form.ClientScry and
 * client.form.ClientImages), for seers and illusionists. All are players' only: a relic-bearing mob never reveals,
 * scries or throws illusions.
 * <ul>
 *   <li>{@code reveal} [what, radius, seconds, blocks]: for seconds you see through walls what's within radius:
 *   "creatures", "monsters", "players", "ores", or "blocks" (the ids and #tags in blocks). Outlines only you see,
 *   as ore sense and life sense draw them.</li>
 *   <li>{@code scry} [seconds]: your sight goes into the creature hit and you see what it sees for seconds,
 *   standing still meanwhile. Sneaking, being hurt, or it dying or going far brings you back.</li>
 *   <li>{@code decoy} [seconds, radius, hits, count]: a double of you stands where the power lands ("point") or where
 *   you are ("self"); creatures within radius hunting you (and monsters hunting nobody) go after it instead, and won't
 *   be drawn off it while it stands. hits blows break it. Truesight isn't fooled. With count (rf258), that many stand
 *   in a ring there, and each creature goes for the double nearest it.</li>
 *   <li>{@code images} [count, seconds]: count mirror images of you circle you for seconds; each blow aimed at you
 *   by a creature or a shot has count in count + 1 odds of striking one instead, which breaks.</li>
 * </ul>
 */
public final class IllusionRules {
    private IllusionRules() {}

    public static final Set<String> REVEAL = Set.of("creatures", "monsters", "players", "ores", "blocks");
    /** How far a reveal of creatures reaches at most; ores and blocks are scanned, so less. */
    public static final double MAX_SIGHT = 48, MAX_SCAN = 16;
    public static final double MAX_REVEAL_SECONDS = 60, MAX_SCRY_SECONDS = 15, MAX_DECOY_SECONDS = 30, MAX_IMAGE_SECONDS = 60;
    public static final double MAX_DECOY_RADIUS = 16;
    public static final int MAX_HITS = 5, MAX_IMAGES = 5;
    /** Doubles one player can have standing at once; a new one sends the oldest away. */
    public static final int MAX_DECOYS = 5;
    /** A single double (phantom_double, sleight) keeps the old cap of three standing at once. */
    public static final int MAX_SINGLE_DECOYS = 3;

    /** How many doubles a player may have standing once a decoy of {@code count} is raised. */
    public static int decoyCap(int count) {
        return count > 1 ? MAX_DECOYS : MAX_SINGLE_DECOYS;
    }
    /** Most doubles one decoy effect raises at once (rf258), and how far from where it lands they stand. */
    public static final int MAX_DECOY_COUNT = 4;
    public static final double DECOY_RING = 2.5;
    /** How far a scried creature may be before the sight snaps back. */
    public static final double SCRY_RANGE = 96;
    /** How far mirror images stand from you, and how fast they circle (radians a tick). */
    public static final double IMAGE_RADIUS = 1.6, IMAGE_TURN = 0.025;

    private static final Pattern ID_OR_TAG = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+|#?[a-z0-9_./-]+");

    /** Whether a reveal scans blocks (and so is held to {@link #MAX_SCAN}). */
    public static boolean scans(String what) {
        return what.equals("ores") || what.equals("blocks");
    }

    /** What a reveal sees, by default creatures. */
    public static String what(EffectSpec e) {
        return e.str("what", "creatures");
    }

    public static double radius(EffectSpec e) {
        return e.num("radius", scans(what(e)) ? 10 : 24);
    }

    /** A reveal's block list as full ids and #tags ("chest" as "minecraft:chest"). */
    public static List<String> blocks(EffectSpec e) {
        return Conditions.words(e.params().get("blocks")).stream()
                .map(w -> w.startsWith("#") ? "#" + MobRules.full(w.substring(1)) : MobRules.full(w)).toList();
    }

    /**
     * Where double {@code i} of {@code count} stands from where a decoy lands: {x, z}, evenly in a ring of
     * {@link #DECOY_RING}, turned by {@code yaw} (radians) so the first stands in front; one stands on the spot.
     */
    public static double[] decoyOffset(int i, int count, double yaw) {
        if (count <= 1) return new double[]{0, 0};
        double a = yaw + i * (Math.PI * 2 / count);
        return new double[]{-Math.sin(a) * DECOY_RING, Math.cos(a) * DECOY_RING};
    }

    /** The odds a blow aimed at you strikes one of {@code count} images instead. */
    public static double deflectChance(int count) {
        return count <= 0 ? 0 : count / (count + 1.0);
    }

    /**
     * Where image {@code i} of {@code count} stands from you at {@code time} (ticks): {x, z}, evenly round you and
     * turning slowly, so they keep weaving about you.
     */
    public static double[] imageOffset(int i, int count, double time) {
        double a = time * IMAGE_TURN + i * (Math.PI * 2 / Math.max(1, count));
        // A slow breath in and out, out of step for each, so they don't read as a wheel.
        double r = IMAGE_RADIUS * (1 + 0.12 * Math.sin(time * 0.07 + i * 2.1));
        return new double[]{Math.cos(a) * r, Math.sin(a) * r};
    }

    /** Why a sense or illusion effect can't be used, or null. */
    public static String problem(EffectSpec e) {
        String t = e.target();
        switch (e.type()) {
            case "reveal", "images" -> { if (!t.equals("self")) return e.type() + " is for you: give it \"target\": \"self\""; }
            case "scry" -> { if (!t.equals("target")) return "scry looks through what the power hits (\"target\")"; }
            case "decoy" -> { if (!t.equals("self") && !t.equals("point")) return "decoy stands where you are (\"self\") or where the power lands (\"point\")"; }
            default -> {}
        }
        switch (e.type()) {
            case "reveal" -> {
                String what = what(e);
                if (!REVEAL.contains(what)) return "reveal's \"what\" is creatures, monsters, players, ores or blocks";
                double cap = scans(what) ? MAX_SCAN : MAX_SIGHT;
                double r = radius(e);
                if (r <= 0 || r > cap) return "reveal of " + what + " reaches 1 to " + (int) cap + " blocks";
                double s = e.num("seconds", 10);
                if (s <= 0 || s > MAX_REVEAL_SECONDS) return "reveal lasts 1 to " + (int) MAX_REVEAL_SECONDS + " seconds";
                List<String> words = Conditions.words(e.params().get("blocks"));
                if (what.equals("blocks") && words.isEmpty()) return "reveal of blocks needs a \"blocks\" list (ids or #tags)";
                if (!what.equals("blocks") && !words.isEmpty()) return "reveal only reads \"blocks\" with \"what\": \"blocks\"";
                for (String w : words) if (!ID_OR_TAG.matcher(w).matches()) return "reveal can't read \"" + w + "\"";
            }
            case "scry" -> {
                double s = e.num("seconds", 6);
                if (s <= 0 || s > MAX_SCRY_SECONDS) return "scry lasts 1 to " + (int) MAX_SCRY_SECONDS + " seconds";
            }
            case "decoy" -> {
                double s = e.num("seconds", 8);
                if (s <= 0 || s > MAX_DECOY_SECONDS) return "a decoy stands 1 to " + (int) MAX_DECOY_SECONDS + " seconds";
                double r = e.num("radius", 10);
                if (r < 0 || r > MAX_DECOY_RADIUS) return "a decoy draws creatures from 0 to " + (int) MAX_DECOY_RADIUS + " blocks";
                int hits = e.integer("hits", 1);
                if (hits < 1 || hits > MAX_HITS) return "a decoy takes 1 to " + MAX_HITS + " hits";
                int count = e.integer("count", 1);
                if (count < 1 || count > MAX_DECOY_COUNT) return "a decoy raises 1 to " + MAX_DECOY_COUNT + " doubles";
            }
            case "images" -> {
                int count = e.integer("count", 3);
                if (count < 1 || count > MAX_IMAGES) return "images makes 1 to " + MAX_IMAGES + " of you";
                double s = e.num("seconds", 20);
                if (s <= 0 || s > MAX_IMAGE_SECONDS) return "images last 1 to " + (int) MAX_IMAGE_SECONDS + " seconds";
            }
            default -> {}
        }
        return null;
    }
}
