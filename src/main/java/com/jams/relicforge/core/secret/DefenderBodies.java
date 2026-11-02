package com.jams.relicforge.core.secret;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.List;
import java.util.Locale;

/**
 * The Research Floor's defenders (plan 3, Jams 2026-10-31: "a suite of more sci-fi robotic defender facsimiles"): Facsimile
 * bodies the building built for itself out of what it learnt, in the parts only the floor's security is made of (the
 * "level:research_floor" pool, tools/gen_research_staff.py). Four kinds, each its own silhouette and its own job:
 * <ul>
 *   <li>{@link Role#SENTINEL}: upright, a visor helm, a stun baton and a riot shield; it holds a corridor.</li>
 *   <li>{@link Role#SEEKER}: low on four piston legs, a scanner dome and two clamps; fast, and what it sees, every
 *       defender sees (it lights its quarry up).</li>
 *   <li>{@link Role#SENTRY}: upright, one red lens and two arc emitters; it never leaves its post and fires along its
 *       sight once its lens has charged.</li>
 *   <li>{@link Role#WARDEN}: hunched and big, a riot shield on each arm and a plated chest; slow and hard to move.</li>
 * </ul>
 * Plating is fixtures over a plain body, never flesh: no growths, a servo's even, dead-stopping gait (rf700; the stutter read as lag). Pure.
 */
public final class DefenderBodies {
    private DefenderBodies() {}

    public static final String TAG = BodyGenerator.LEVEL_TAG + "research_floor";
    public static final String SKIN = "lab_white", TORSO = "slender";

    public enum Role {
        SENTINEL("upright", "visor_helm", "stun_baton", "riot_shield", "strut_leg", "servo", 1.0, List.of("power_cell"), "shoulder_lamp"),
        SEEKER("crawler", "scanner_dome", "clamp_arm", "clamp_arm", "piston_leg", "servo", 0.95, List.of("sensor_mast"), null),
        SENTRY("upright", "sentry_lens", "arc_emitter", "arc_emitter", "strut_leg", "servo", 1.05, List.of("sensor_mast"), "chest_plate"),
        WARDEN("hunched", "visor_helm", "riot_shield", "riot_shield", "piston_leg", "servo", 1.25, List.of("chest_plate", "power_cell"), null);

        public final String plan, head, armL, armR, leg, gait;
        public final double scale;
        public final List<String> kit;
        /** A piece of kit it wears half the time, or null. */
        public final String extra;

        Role(String plan, String head, String armL, String armR, String leg, String gait, double scale, List<String> kit, String extra) {
            this.plan = plan;
            this.head = head;
            this.armL = armL;
            this.armR = armR;
            this.leg = leg;
            this.gait = gait;
            this.scale = scale;
            this.kit = kit;
            this.extra = extra;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Role of(String id) {
            for (Role r : values()) if (r.id().equals(id)) return r;
            return null;
        }
    }

    /** Which kind stands at a dock, by the part of the floor it's in and its place in the plan's list. */
    public static Role forDock(String zone, int index) {
        return switch (zone) {
            case "lobby" -> Role.SENTINEL;
            case "containment" -> Role.SEEKER;
            case "security" -> index % 3 == 0 ? Role.WARDEN : Role.SENTRY;
            // The unstable floor's department wings (Jams 2026-11-02): each keeps its own kind; Robotics a mix, and the most.
            case "dept_runics", "dept_linguistics" -> Role.SEEKER;
            case "dept_biology", "dept_plant" -> Role.SENTINEL;
            case "dept_physics" -> index % 2 == 0 ? Role.SENTRY : Role.SEEKER;
            default -> switch (index % 3) { case 0 -> Role.SENTINEL; case 1 -> Role.SENTRY; default -> Role.SEEKER; };
        };
    }

    /**
     * A defender of {@code role} grown from {@code seed}: the plain body its plan grows, every growth gone, dressed in its
     * kind's head, hands, legs, plating and kit. The same seed always builds the same defender.
     */
    public static BodyGenome body(BodyPool pool, Role role, long seed) {
        SeededRandom r = new SeededRandom(seed ^ 0x5EC0817DL);
        // A body of the right plan: the first the seed's stream grows (every plan turns up within a few tries).
        BodyGenome g = null;
        for (int i = 0; i < 400 && g == null; i++) {
            BodyGenome tried = BodyGenerator.generate(pool, seed + i * 0x9E3779B97F4A7C15L);
            if (role.plan.equals(tried.plan())) g = tried;
        }
        if (g == null) g = BodyGenerator.generate(pool, seed);
        String torso = pool.get(BodyPart.Slot.TORSO, TORSO).isPresent() ? TORSO : g.torso();
        String skin = pool.get(BodyPart.Slot.SKIN, SKIN).isPresent() ? SKIN : g.skin();
        List<Integer> tints = pool.get(BodyPart.Slot.SKIN, skin).map(p -> p.skin().tints()).orElse(List.of(g.tint()));
        int segments = g.plan().equals(role.plan) ? g.segments() : 1;
        BodyGenome out = new BodyGenome(seed, g.plan(), torso, segments, has(pool, BodyPart.Slot.HEAD, role.head) ? role.head : g.head(),
                g.armL() == null ? null : has(pool, BodyPart.Slot.ARM, role.armL) ? role.armL : g.armL(),
                g.armR() == null ? null : has(pool, BodyPart.Slot.ARM, role.armR) ? role.armR : g.armR(),
                g.legL() == null ? null : has(pool, BodyPart.Slot.LEG, role.leg) ? role.leg : g.legL(),
                g.legR() == null ? null : has(pool, BodyPart.Slot.LEG, role.leg) ? role.leg : g.legR(),
                List.of(), skin, role.gait, List.of(), role.scale * r.nextDouble(0.96, 1.04), tints.get(r.nextInt(tints.size())), List.of());
        for (String k : role.kit) out = BodyGenerator.withFixture(pool, out, k, r.fork("kit:" + k));
        if (role.extra != null && r.chance(0.5)) out = BodyGenerator.withFixture(pool, out, role.extra, r.fork("extra"));
        return out;
    }

    private static boolean has(BodyPool pool, BodyPart.Slot slot, String id) {
        return pool.get(slot, id).isPresent();
    }
}
