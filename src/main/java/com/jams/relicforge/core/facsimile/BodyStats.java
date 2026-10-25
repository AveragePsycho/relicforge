package com.jams.relicforge.core.facsimile;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * A Facsimile's numbers, added up from its parts. Base values make it a mini-boss, about a
 * vindicator: rarer than the common monsters and a real fight for iron gear. Parts move them (a
 * bloated torso is tougher and slower, stilt legs faster, swollen arms hit harder), lean its relics
 * towards their affinities, and give it its moves ({@link FacsimileKit}).
 */
public record BodyStats(double health, double speed, double armor, double attack, double knockbackResistance,
                        double followRange, Set<String> affinity, double width, double height, double eyeHeight,
                        Set<FacsimileKit.Move> moves) {

    public static final double BASE_HEALTH = 44, BASE_SPEED = 0.24, BASE_ATTACK = 6, BASE_ARMOR = 2, BASE_FOLLOW = 40;
    /** A fish smells blood further off. */
    public static final double FISH_FOLLOW = 48;

    public static BodyStats of(BodyPool pool, BodyGenome g, BodyAssembly.Assembled body) {
        List<BodyPart> parts = parts(pool, g);
        double health = BASE_HEALTH, speed = BASE_SPEED, armor = BASE_ARMOR, attack = BASE_ATTACK, kb = 0;
        Set<String> affinity = new TreeSet<>();
        List<String> attacks = new ArrayList<>();
        for (BodyPart p : parts) {
            health += p.stat("health");
            speed += p.stat("speed");
            armor += p.stat("armor");
            attack += p.stat("attack");
            kb += p.stat("knockback");
            affinity.addAll(p.affinity());
            attacks.addAll(p.attacks());
        }
        double size = g.scale();
        if (body.family().equals("fish") || body.family().equals("bell")) {
            // (A bell grows as a fish does.) (Its health grows a little slower than its bulk: a common one is bigger than a person.)
            health *= Math.pow(size, 1.6);
            // A fish's numbers grow with it much further: a megalodon is a boss in all but name. Its hitbox is
            // the box round most of its length (its tail sweeps out of it), and its bite is its whole weight.
            double width = clamp(body.widthBlocks() * 0.75, 0.4, 8);
            double height = clamp(body.heightBlocks(), 0.3, 5);
            double eye = clamp(body.eyeY() * body.scale() / 16.0, 0.2, height - 0.05);
            return new BodyStats(clamp(health, 6, 420), clamp(speed, 0.14, 0.42), clamp(armor, 0, 20),
                    clamp(attack * (0.5 + 0.4 * size), 1, 30), clamp(kb + Math.max(0, size - 1) * 0.25, 0, 1), FISH_FOLLOW, affinity,
                    width, height, eye, FacsimileKit.kit(attacks));
        }
        health *= size * size;
        double width = clamp(body.widthBlocks(), 0.5, 2.4);
        double height = clamp(body.heightBlocks(), 0.5, 3.4);
        double eye = clamp(body.eyeY() * body.scale() / 16.0, 0.3, height - 0.05);
        // (A small body is frail: health goes with its size squared, so a brood's spawn has a fraction of it.)
        boolean aquatic = false; // gills, a fin or a sea plan: it swims, so its sea moves can come up
        for (BodyPart p : parts) aquatic |= p.provides().contains("aquatic");
        return new BodyStats(clamp(health, 6, 160), clamp(speed, 0.14, 0.38), clamp(armor, 0, 16), clamp(attack, 1, 16),
                clamp(kb, 0, 1), BASE_FOLLOW, affinity, width, height, eye, landKit(FacsimileKit.kit(attacks), g, aquatic));
    }

    /** Moves that only work in the water (drown, ram). */
    public static final Set<FacsimileKit.Move> SEA_ONLY = java.util.Collections.unmodifiableSet(
            java.util.EnumSet.of(FacsimileKit.Move.DROWN, FacsimileKit.Move.RAM));

    /**
     * rf557 (audit P11 B): a land body's moves. Nearly half of them used to roll none and fought with plain blows, and a few
     * rolled a sea move they could never make. Sea moves go unless it swims (gills, a fin, a crab's plan), and a body left
     * with nothing gets one move from its arms: a mantis, gaunt, bone or extra-jointed arm rakes (blade), many fingers
     * grab, swollen or shield arms come down in a slam, and a body with no arms rears and slams.
     */
    static Set<FacsimileKit.Move> landKit(Set<FacsimileKit.Move> kit, BodyGenome g, boolean aquatic) {
        if (!aquatic) kit.removeAll(SEA_ONLY);
        if (kit.isEmpty()) kit.add(fallback(g));
        return kit;
    }

    /** The one move a body gets from its arms when its parts give it none. */
    public static FacsimileKit.Move fallback(BodyGenome g) {
        for (String arm : new String[]{g.armL(), g.armR()}) {
            if (arm == null) continue;
            switch (arm) {
                case "many_fingers", "grasping", "extra_hand" -> { return FacsimileKit.Move.GRAB; }
                case "swollen", "bone_shield", "hammerfist" -> { return FacsimileKit.Move.SLAM; }
                case "mantis", "gaunt", "extra_joint", "bone_arm", "blade", "claws", "pincer" -> { return FacsimileKit.Move.BLADE; }
                default -> {}
            }
        }
        return g.armL() == null && g.armR() == null ? FacsimileKit.Move.SLAM : FacsimileKit.Move.BLADE;
    }

    /** Every part the genome names that the pool still has (arms and legs counted once per side, fixtures with the growths). */
    public static List<BodyPart> parts(BodyPool pool, BodyGenome g) {
        List<BodyPart> out = new ArrayList<>();
        pool.get(BodyPart.Slot.PLAN, g.plan()).ifPresent(out::add);
        for (int i = 0; i < Math.max(1, g.segments()); i++) pool.get(BodyPart.Slot.TORSO, g.torso()).ifPresent(out::add);
        pool.get(BodyPart.Slot.HEAD, g.head()).ifPresent(out::add);
        if (g.armL() != null) pool.get(BodyPart.Slot.ARM, g.armL()).ifPresent(out::add);
        if (g.armR() != null) pool.get(BodyPart.Slot.ARM, g.armR()).ifPresent(out::add);
        if (g.legL() != null) pool.get(BodyPart.Slot.LEG, g.legL()).ifPresent(out::add);
        if (g.legR() != null) pool.get(BodyPart.Slot.LEG, g.legR()).ifPresent(out::add);
        for (BodyGenome.Growth gr : g.growths()) pool.get(BodyPart.Slot.GROWTH, gr.part()).ifPresent(out::add);
        for (BodyGenome.Growth fx : g.fixtures()) pool.get(BodyPart.Slot.FIXTURE, fx.part()).ifPresent(out::add);
        pool.get(BodyPart.Slot.SKIN, g.skin()).ifPresent(out::add);
        for (BodyPart q : pool.parts(BodyPart.Slot.GAIT)) if (q.mode().equals(g.gait())) {
            out.add(q);
            break;
        }
        for (String quirk : g.quirks()) {
            for (BodyPart q : pool.parts(BodyPart.Slot.QUIRK)) if (q.mode().equals(quirk)) {
                out.add(q);
                break;
            }
        }
        return out;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
