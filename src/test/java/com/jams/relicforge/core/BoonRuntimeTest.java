package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.BoonMotion;
import com.jams.relicforge.core.role.DashInput;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.role.RoleProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 2 of the role axis: the movement numbers, the dash detector and what a core's relics add up to. */
class BoonRuntimeTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static RelicGenome passive(Rarity r, String boon, String... elements) {
        return new RelicGenome(1, r, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of(elements), List.of(),
                List.of(), "x", List.of("passive"), "", boon);
    }

    @Test
    void glidingFallsSlowerTheStrongerItIs() {
        double last = Double.MAX_VALUE;
        for (double s = 0.5; s <= 1.0001; s += 0.05) {
            double f = BoonMotion.glideFall(s);
            assertTrue(f < last && f > 0);
            last = f;
        }
        assertTrue(BoonMotion.glideFall(1) < 0.1, "a perfect glide still sinks a little");
        assertTrue(BoonMotion.glideFall(0.55) < 0.4, "a weak glide still saves you");
        assertTrue(BoonMotion.glideFall(0.55) > BoonMotion.GLIDE_OPEN, "opening the glide always slows you");
    }

    @Test
    void kickOffLeapsAwayFromTheWallAndSteersWithTheLook() {
        double[] straight = BoonMotion.kick(1, 0, -1, 0); // looking into the wall: straight out
        assertEquals(BoonMotion.KICK_OUT, straight[0], 1e-9);
        assertEquals(0, straight[2], 1e-9);
        assertEquals(BoonMotion.KICK_UP, straight[1], 1e-9);
        double[] steered = BoonMotion.kick(1, 0, 0.7, 0.7);
        assertTrue(steered[0] > 0 && steered[2] > 0, "steers towards the look");
        assertEquals(BoonMotion.KICK_OUT, Math.hypot(steered[0], steered[2]), 1e-9);
    }

    @Test
    void aClingRunsItsMagnitudeAndNoFurther() {
        BoonMotion.Cling c = new BoonMotion.Cling(3);
        int ticks = 0;
        while (c.travel(0.25, 0)) ticks++;
        assertEquals(12, ticks);
        assertTrue(c.spent());
        assertTrue(new BoonMotion.Cling(3).travel(0, 0), "hanging still costs no run");
        assertEquals(1, BoonMotion.airJumps(1.9));
        assertEquals(3, BoonMotion.airJumps(3));
        assertEquals(1, BoonMotion.airJumps(0));
    }

    @Test
    void dashIsADoubleTapOfOneKey() {
        DashInput in = new DashInput();
        assertEquals(-1, in.tick(0, true, false, false, false));
        assertEquals(-1, in.tick(1, false, false, false, false));
        assertEquals(DashInput.FORWARD, in.tick(3, true, false, false, false));
        // Holding never dashes.
        DashInput hold = new DashInput();
        for (int t = 0; t < 40; t++) assertEquals(-1, hold.tick(t, true, false, false, false));
        // Too slow.
        DashInput slow = new DashInput();
        slow.tick(0, false, false, true, false);
        slow.tick(1, false, false, false, false);
        assertEquals(-1, slow.tick(1 + BoonMotion.DOUBLE_TAP_TICKS, false, false, true, false));
        // Two different keys.
        DashInput two = new DashInput();
        two.tick(0, false, false, true, false);
        two.tick(1, false, false, false, false);
        assertEquals(-1, two.tick(2, false, false, false, true));
        // A third tap after a dash starts over rather than dashing again.
        DashInput triple = new DashInput();
        triple.tick(0, true, false, false, false);
        triple.tick(1, false, false, false, false);
        assertEquals(DashInput.FORWARD, triple.tick(2, true, false, false, false));
        triple.tick(3, false, false, false, false);
        assertEquals(-1, triple.tick(4, true, false, false, false));
    }

    @Test
    void dashDirectionsFollowTheYaw() {
        double[] f = DashInput.direction(DashInput.FORWARD, 0);
        assertEquals(0, f[0], 1e-9);
        assertEquals(1, f[1], 1e-9);              // yaw 0 faces south (+Z)
        double[] r = DashInput.direction(DashInput.RIGHT, 0);
        assertEquals(-1, r[0], 1e-9);             // facing south, your right is west (-X)
        double[] l = DashInput.direction(DashInput.LEFT, 90);
        assertEquals(0, l[0], 1e-9);
        assertEquals(1, l[1], 1e-9);              // facing west, your left is south
    }

    @Test
    void duplicateBoonsDontStackAndReservesAreCapped() {
        RelicGenome[] slots = new RelicGenome[10];
        slots[0] = passive(Rarity.COMMON, "night_sight", "fire");
        slots[1] = passive(Rarity.MYTHIC, "night_sight", "ice");
        slots[2] = passive(Rarity.COMMON, "magnetism", "water");
        RoleLoadout l = RoleLoadout.of(slots, pool);
        assertEquals(1, l.boon("night_sight").slot(), "the stronger copy works");
        assertTrue(l.working(1) && !l.working(0) && l.working(2));
        assertEquals(Set.of("fire", "ice", "water"), l.riders());
        double ns = RoleProfile.of(slots[1], pool).reserveShare(), mg = RoleProfile.of(slots[2], pool).reserveShare();
        assertEquals(1 - (1 - ns) * (1 - mg), l.reserve(ResourceKind.MANA), 1e-9, "the idle copy reserves nothing");
        assertEquals(0, l.reserve(ResourceKind.STAMINA), 1e-9);

        RelicGenome[] greedy = new RelicGenome[10];
        String[] costly = {"fireproof", "smelting_touch", "ore_sense", "water_walk", "thorns", "long_reach", "gills", "life_sense", "night_sight", "magnetism"};
        for (int i = 0; i < 10; i++) greedy[i] = passive(Rarity.COMMON, costly[i]);
        double all = RoleLoadout.of(greedy, pool).reserve(ResourceKind.MANA);
        assertTrue(all > 0.6 && all <= RoleLoadout.MAX_TOTAL_RESERVE, "ten always-on boons leave a quarter or more: " + all);
    }

    @Test
    void reactiveSlotsAreListedWithTheirTriggers() {
        RelicGenerator gen = new RelicGenerator(pool);
        RelicGenome[] slots = new RelicGenome[10];
        int n = 0;
        for (long seed = 0; seed < 4000 && n < 10; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, Seeds.mix(seed), Set.of());
            if (g.isReactive()) slots[n++] = g;
        }
        RoleLoadout l = RoleLoadout.of(slots, pool);
        assertEquals(10, l.reactives().size());
        for (RoleLoadout.Reactive r : l.reactives()) {
            assertEquals(slots[r.slot()].trigger(), r.trigger());
            assertTrue(r.profile().triggerCooldownTicks() > 0 && r.profile().triggerCost() > 0);
        }
        assertTrue(RoleLoadout.of(new RelicGenome[10], pool).isEmpty());
    }

    @Test
    void mutedSlotsAreLeftOut() {
        RelicGenome[] slots = new RelicGenome[10];
        slots[0] = passive(Rarity.MYTHIC, "night_sight", "fire");
        slots[1] = passive(Rarity.COMMON, "night_sight", "ice");
        slots[2] = passive(Rarity.COMMON, "magnetism", "water");
        RoleLoadout muted = RoleLoadout.of(slots, pool, 1);
        assertEquals(1, muted.boon("night_sight").slot(), "muting the strong copy lets the other work");
        assertFalse(muted.rider("fire"));
        RoleLoadout off = RoleLoadout.of(slots, pool, 0b111);
        assertTrue(off.isEmpty() && off.riders().isEmpty());
        assertEquals(0, off.reserve(ResourceKind.MANA), 1e-9, "switched-off passives reserve nothing");
    }

    @Test
    void mobsOnlyGetBoonsTheyCanUse() {
        for (String boon : com.jams.relicforge.core.role.Boons.ids()) {
            boolean ok = com.jams.relicforge.core.bearer.BearerRules.rolesSuitMob(passive(Rarity.RARE, boon));
            assertEquals(com.jams.relicforge.core.bearer.BearerRules.MOB_BOONS.contains(boon), ok, boon);
        }
        assertTrue(com.jams.relicforge.core.role.Boons.ids().containsAll(com.jams.relicforge.core.bearer.BearerRules.MOB_BOONS));
        // A Sunken Facsimile never rolls water walking (it isn't a mob boon at all, and it's barred from swimmers besides).
        assertTrue(com.jams.relicforge.core.bearer.BearerRules.wrongForSwimmer(passive(Rarity.RARE, "water_walk")));
        assertFalse(com.jams.relicforge.core.bearer.BearerRules.MOB_BOONS.contains("water_walk"));
        var fast = com.jams.relicforge.core.bearer.BearerRules.facsimileBoonLean(1.4, 1.8, 0, 1);
        assertTrue(fast.contains("swiftness") && !fast.contains("bulwark"));
        var big = com.jams.relicforge.core.bearer.BearerRules.facsimileBoonLean(0.9, 3.2, 0.2, 1.5);
        assertTrue(big.contains("bulwark") && big.contains("bloodthirst") && !big.contains("swiftness"));
        for (String b : big) assertTrue(com.jams.relicforge.core.bearer.BearerRules.MOB_BOONS.contains(b));
    }
}
