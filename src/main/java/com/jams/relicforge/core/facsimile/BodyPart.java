package com.jams.relicforge.core.facsimile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One chunk a Facsimile can be built from: a body plan, a torso, a head, an arm or leg, a
 * growth, a skin, a gait or a quirk. Read from datapacks (see {@link BodyJson}); the geometry is
 * plain cubes on a small bone tree, in pixels (1/16 block), Y up, the body facing -Z with its left
 * on -X. Limbs are authored for the left side; the right side is mirrored.
 *
 * Parts combine the way relic axes do: each provides tags, and a part can only join a body whose
 * tags so far include one of its {@code requiresAny} (if any) and none of its {@code excludes}.
 *
 * @param stats    added to the body's base numbers: health, speed, armor, attack, knockback
 * @param affinity relic axis ids and tags the body leans its relics towards (eyes: beams and psychic)
 * @param attacks  what the part lets the body do in a fight (see {@link FacsimileKit.Move})
 */
public record BodyPart(String id, Slot slot, int weight, Set<String> provides, Set<String> requiresAny, Set<String> excludes,
                       Map<String, Double> stats, List<String> affinity, List<Bone> bones, Map<String, Socket> sockets,
                       Plan plan, Skin skin, List<String> attach, String mode, List<String> attacks) {

    public enum Slot {
        PLAN, TORSO, HEAD, ARM, LEG, GROWTH, SKIN, GAIT, QUIRK;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Slot byId(String id) {
            for (Slot s : values()) if (s.id().equals(id)) return s;
            return null;
        }
    }

    /**
     * A bone: a pivot (in its parent's space, or the socket's for a part's first bone), a rest
     * rotation in degrees, how far its length may stretch (rolled per body: proportions that are
     * just slightly off), an animation role and the cubes hung on it.
     *
     * Roles: torso, neck, head, jaw, upper, lower, end (a limb's segments, hand or foot), growth,
     * twitch (jerks now and then), sway (hangs and swings).
     */
    public record Bone(String name, String parent, double[] pivot, double[] rot, double[] stretch, String role, List<Cube> cubes) {}

    /**
     * A box from {@code from} to {@code to} in its bone's space. {@code mat} is a material on the
     * Facsimile atlas ("skin" means the body's own skin); {@code faces} overrides single faces
     * (north is the front): a face of eye on the front of a blank head.
     */
    public record Cube(double[] from, double[] to, String mat, Map<String, String> faces) {}

    /** Where another part attaches: on a bone, at a point, turned by {@code rot}. */
    public record Socket(String bone, double[] pos, double[] rot) {}

    /**
     * A body plan's layout.
     *
     * @param pitch      forward lean of the torso in degrees (0 upright, 90 lying along the ground)
     * @param chain      how further torsos join: "stack" (on the neck) or "line" (on the tail)
     * @param segments   how many torsos, min and max
     * @param limbs      for the first torso: socket pair ("shoulder", "hip") to what goes there
     * @param extraLimbs for each further torso
     * @param family     gait family: biped, crawler, dragger, many
     */
    public record Plan(double pitch, String chain, int[] segments, Map<String, Limb> limbs, Map<String, Limb> extraLimbs, String family) {}

    /**
     * What a pair of limb sockets holds: "arm", "leg" or "none". {@code upright} turns the limb
     * back against the torso's lean so it reaches the ground; {@code rot} adds a turn of its own.
     */
    public record Limb(String kind, boolean upright, double[] rot) {}

    /** A skin: its atlas material and the tints a body may roll for it (0xRRGGBB). */
    public record Skin(String material, List<Integer> tints) {}

    public boolean fits(Set<String> tags) {
        if (!requiresAny.isEmpty() && requiresAny.stream().noneMatch(tags::contains)) return false;
        return excludes.stream().noneMatch(tags::contains);
    }

    public double stat(String key) {
        return stats.getOrDefault(key, 0.0);
    }
}
