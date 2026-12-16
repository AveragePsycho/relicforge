package com.jams.relicforge.core;

import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GaitLean;
import com.jams.relicforge.core.gore.GaitPick;
import com.jams.relicforge.core.gore.LimbEffects;
import com.jams.relicforge.core.gore.LimbLookup;
import com.jams.relicforge.core.gore.LimbRules;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundMarks;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.Splat;
import com.jams.relicforge.core.gore.AnatomyMatch;
import com.jams.relicforge.core.gore.Carve;
import com.jams.relicforge.core.gore.WoundStyle;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The limb layer's core: packed state, stage rules (Jams Q4: 250% one-blow sever), hit lookup, effects, gaits. */
class GoreLimbTest {

    static final BodyPlan ZOMBIE = BodyPlan.humanoid("zombie", true, true);
    static final BodyPlan SKELETON = BodyPlan.humanoid("skeleton", false, true);
    static final int HEAD = 0, TRUNK = 1, R_ARM = 2, L_ARM = 3, R_LEG = 4, L_LEG = 5;

    static float[] fresh(BodyPlan p) {
        float[] h = new float[p.size()];
        Arrays.fill(h, 1f);
        return h;
    }

    @Test
    void packingRoundTrips() {
        long s = 0;
        for (int i = 0; i < LimbState.MAX; i++) {
            s = LimbState.with(s, i, i & 3, WoundFamily.of(i + 5), (i * 3) & 3);
        }
        for (int i = 0; i < LimbState.MAX; i++) {
            assertEquals(i & 3, LimbState.stage(s, i));
            assertEquals(WoundFamily.of(i + 5), LimbState.family(s, i));
            assertEquals((i * 3) & 3, LimbState.side(s, i));
        }
        assertEquals(LimbState.GONE, LimbState.worst(s));
        assertTrue(WoundFamily.values().length <= 16, "a family must fit in 4 bits");
    }

    @Test
    void stagesFollowHealthLeft() {
        assertEquals(LimbState.WHOLE, LimbRules.stageFor(0.9));
        assertEquals(LimbState.HURT, LimbRules.stageFor(0.6));
        assertEquals(LimbState.BROKEN, LimbRules.stageFor(0.3));
    }

    @Test
    void ordinaryBlowsWalkALimbDownTheStages() {
        float[] h = fresh(ZOMBIE);
        // 20 max health: an arm holds 3. A 1.5 blow halves it.
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, 0, R_ARM, 1.5, 20, WoundFamily.CUT, LimbState.FRONT);
        assertEquals(LimbState.HURT, o.after());
        o = LimbRules.apply(ZOMBIE, h, o.state(), R_ARM, 1.0, 20, WoundFamily.CUT, LimbState.FRONT);
        assertEquals(LimbState.BROKEN, o.after());
        o = LimbRules.apply(ZOMBIE, h, o.state(), R_ARM, 1.0, 20, WoundFamily.CUT, LimbState.LEFT);
        assertTrue(o.gone());
        assertEquals(LimbState.LEFT, LimbState.side(o.state(), R_ARM));
        assertFalse(o.killed());
    }

    @Test
    void oneBlowSeversOnlyAtTwoHundredFiftyPercent() {
        float[] h = fresh(ZOMBIE);
        // Arm health 3: 7 is 233% -> held at Broken.
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, 0, R_ARM, 7, 20, WoundFamily.CUT, LimbState.FRONT);
        assertEquals(LimbState.BROKEN, o.after());
        assertTrue(h[R_ARM] > 0);
        // 7.5 is exactly 250% -> off.
        h = fresh(ZOMBIE);
        o = LimbRules.apply(ZOMBIE, h, 0, R_ARM, 7.5, 20, WoundFamily.CUT, LimbState.FRONT);
        assertEquals(LimbState.GONE, o.after());
    }

    @Test
    void familiesThatCannotTakeALimbStopAtBroken() {
        float[] h = fresh(ZOMBIE);
        long s = 0;
        for (int i = 0; i < 5; i++) {
            s = LimbRules.apply(ZOMBIE, h, s, R_LEG, 10, 20, WoundFamily.PIERCE, LimbState.FRONT).state();
        }
        assertEquals(LimbState.BROKEN, LimbState.stage(s, R_LEG));
    }

    @Test
    void trunkNeverGoesAndStagesNeverFall() {
        float[] h = fresh(ZOMBIE);
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, 0, TRUNK, 100, 20, WoundFamily.BLAST, LimbState.FRONT);
        assertEquals(LimbState.BROKEN, o.after());
        o = LimbRules.apply(ZOMBIE, h, o.state(), TRUNK, 100, 20, WoundFamily.CUT, LimbState.FRONT);
        assertEquals(LimbState.BROKEN, o.after());
        assertFalse(o.changed());
    }

    @Test
    void frozenBrokenLimbShattersOnACrush() {
        float[] h = fresh(ZOMBIE);
        long s = LimbRules.apply(ZOMBIE, h, 0, L_ARM, 2.4, 20, WoundFamily.FREEZE, LimbState.FRONT).state();
        assertEquals(LimbState.BROKEN, LimbState.stage(s, L_ARM));
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, s, L_ARM, 0.5, 20, WoundFamily.CRUSH, LimbState.FRONT);
        assertTrue(o.gone());
        assertEquals(WoundFamily.FREEZE, LimbState.family(o.state(), L_ARM));
    }

    @Test
    void vitalHeadGoneKillsAndMindOnlyDazes() {
        float[] h = fresh(ZOMBIE);
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, 0, HEAD, 50, 20, WoundFamily.MIND, LimbState.FRONT);
        assertEquals(LimbState.BROKEN, o.after());
        assertFalse(o.killed());
        assertTrue(LimbEffects.of(ZOMBIE, o.state()).dazed());
        // MIND never touches other limbs.
        assertFalse(LimbRules.apply(ZOMBIE, h, o.state(), R_ARM, 50, 20, WoundFamily.MIND, 0).changed());
        o = LimbRules.apply(ZOMBIE, h, o.state(), HEAD, 4, 20, WoundFamily.CRUSH, LimbState.FRONT);
        assertTrue(o.gone());
        assertTrue(o.killed());
        // A head can't be finished early: on a creature above half health, small blows hold it at Broken.
        float[] g = fresh(ZOMBIE);
        long hs = 0;
        for (int i = 0; i < 6; i++) {
            boolean may = LimbRules.headMayGo(20 - i, 1, 20);
            LimbRules.Outcome p = LimbRules.apply(ZOMBIE, g, hs, HEAD, 1, 20, WoundFamily.CRUSH, LimbState.FRONT, false, may);
            hs = p.state();
            assertFalse(p.killed(), "punch " + (i + 1) + " at " + (20 - i) + " health");
        }
        assertEquals(LimbState.BROKEN, LimbState.stage(hs, HEAD));
        assertTrue(LimbRules.headMayGo(10, 1, 20), "at half health the next blow may take it");
        assertTrue(LimbRules.headMayGo(20, 10, 20), "or one blow of half its health");
        // A fungal body's head is not vital.
        BodyPlan fungal = BodyPlan.humanoid("fungal", true, false);
        float[] f = fresh(fungal);
        assertFalse(LimbRules.apply(fungal, f, 0, HEAD, 50, 20, WoundFamily.CUT, 0).killed());
    }

    @Test
    void raysFindTheLimbTheyMeet() {
        // From in front at chest height, a zombie's outstretched arm is met before the trunk.
        assertEquals(R_ARM, LimbLookup.ray(ZOMBIE, new double[]{6, 22, -40}, new double[]{0, 0, 1}));
        // A skeleton's arms hang at its sides: the same shot in the middle finds the trunk.
        assertEquals(TRUNK, LimbLookup.ray(SKELETON, new double[]{0, 18, -40}, new double[]{0, 0, 1}));
        assertEquals(HEAD, LimbLookup.ray(SKELETON, new double[]{0, 28, -40}, new double[]{0, 0, 1}));
        assertEquals(L_LEG, LimbLookup.ray(SKELETON, new double[]{-2, 4, -40}, new double[]{0, 0, 1}));
        // From the side at shoulder height, the near arm.
        assertEquals(L_ARM, LimbLookup.ray(SKELETON, new double[]{-40, 18, 0}, new double[]{1, 0, 0}));
        // A miss above the head takes the nearest limb (the head).
        assertEquals(HEAD, LimbLookup.ray(SKELETON, new double[]{0, 40, -40}, new double[]{0, 0, 1}));
        assertEquals(R_LEG, LimbLookup.point(SKELETON, new double[]{3, 1, 0}));
    }

    @Test
    void blastsFaceAndSidesRead() {
        float[] w = new float[SKELETON.size()];
        LimbLookup.facing(SKELETON, new double[]{40, 16, 0}, w);
        assertTrue(w[R_ARM] > w[L_ARM]);
        assertTrue(w[L_ARM] >= 0.35f - 1e-6);
        assertEquals(LimbState.FRONT, LimbLookup.side(0, -1));
        assertEquals(LimbState.BACK, LimbLookup.side(0.2, 1));
        assertEquals(LimbState.RIGHT, LimbLookup.side(1, 0.1));
        assertEquals(LimbState.LEFT, LimbLookup.side(-1, 0));
    }

    @Test
    void effectsSlowAndWeaken() {
        assertSame(LimbEffects.WHOLE, LimbEffects.of(ZOMBIE, 0));
        long s = LimbState.with(0, R_LEG, LimbState.GONE, WoundFamily.CUT, 0);
        LimbEffects e = LimbEffects.of(ZOMBIE, s);
        assertTrue(e.speed() < 0.7 && e.speed() > 0.3);
        assertFalse(e.crawling());
        s = LimbState.with(s, L_LEG, LimbState.BROKEN, WoundFamily.CRUSH, 0);
        e = LimbEffects.of(ZOMBIE, s);
        assertTrue(e.crawling());
        assertEquals(LimbEffects.CRAWL, e.speed(), 1e-9, "hauls itself by its arms at half pace");
        long armless = LimbState.with(LimbState.with(s, R_ARM, LimbState.GONE, WoundFamily.CUT, 0), L_ARM, LimbState.BROKEN, WoundFamily.CUT, 0);
        assertEquals(LimbEffects.SQUIRM, LimbEffects.of(ZOMBIE, armless).speed(), 1e-9);
        s = LimbState.with(LimbState.with(0, R_ARM, LimbState.GONE, WoundFamily.CUT, 0), L_ARM, LimbState.GONE, WoundFamily.CUT, 0);
        e = LimbEffects.of(SKELETON, s);
        assertEquals(0.35, e.attack(), 1e-9);
        assertFalse(e.canRanged());
    }

    @Test
    void gaitsComeFromTheLegInventory() {
        assertEquals(GaitPick.ANIMATED, GaitPick.of(ZOMBIE, 0));
        assertEquals(GaitPick.LIMP, GaitPick.of(ZOMBIE, LimbState.with(0, R_LEG, LimbState.HURT, WoundFamily.CUT, 0)));
        assertEquals(GaitPick.DRAG, GaitPick.of(ZOMBIE, LimbState.with(0, R_LEG, LimbState.BROKEN, WoundFamily.CUT, 0)));
        assertEquals(GaitPick.HOP, GaitPick.of(ZOMBIE, LimbState.with(0, R_LEG, LimbState.GONE, WoundFamily.CUT, 0)));
        long noLegs = LimbState.with(LimbState.with(0, R_LEG, LimbState.GONE, WoundFamily.CUT, 0), L_LEG, LimbState.GONE, WoundFamily.CUT, 0);
        assertEquals(GaitPick.CRAWL, GaitPick.of(ZOMBIE, noLegs));
        long nothing = LimbState.with(LimbState.with(noLegs, R_ARM, LimbState.GONE, WoundFamily.CUT, 0), L_ARM, LimbState.GONE, WoundFamily.CUT, 0);
        assertEquals(GaitPick.FALLEN, GaitPick.of(ZOMBIE, nothing));

        BodyPlan cow = quadruped();
        int[] legs = cow.of(BodyPlan.Role.LEG);
        assertEquals(GaitPick.TRIPOD, GaitPick.of(cow, LimbState.with(0, legs[0], LimbState.GONE, WoundFamily.CUT, 0)));
        long front = LimbState.with(LimbState.with(0, legs[0], LimbState.GONE, WoundFamily.CUT, 0), legs[1], LimbState.GONE, WoundFamily.CUT, 0);
        assertEquals(GaitPick.SCOOT, GaitPick.of(cow, front));
        long rightSide = LimbState.with(LimbState.with(0, legs[0], LimbState.GONE, WoundFamily.CUT, 0), legs[2], LimbState.BROKEN, WoundFamily.CUT, 0);
        assertEquals(GaitPick.ON_SIDE, GaitPick.of(cow, rightSide));
    }

    @Test
    void wholeBodiesLeanTowardWhatTheyLost() {
        BodyPlan cow = quadruped();
        int[] legs = cow.of(BodyPlan.Role.LEG);
        assertEquals(1, cow.limb(legs[0]).side(), "plan order: front right first");
        long frontRight = LimbState.with(0, legs[0], LimbState.GONE, WoundFamily.CUT, 0);
        GaitLean tripod = GaitLean.of(cow, frontRight, GaitPick.of(cow, frontRight));
        assertTrue(tripod.roll() > 0, "lists toward the gap on its right");
        assertTrue(tripod.pitch() > 0, "dips toward the gap in front");
        long front = LimbState.with(frontRight, legs[1], LimbState.GONE, WoundFamily.CUT, 0);
        GaitLean scoot = GaitLean.of(cow, front, GaitPick.of(cow, front));
        assertTrue(scoot.pitch() > 0 && scoot.roll() == 0, "chest down, level");
        long leftSide = LimbState.with(LimbState.with(0, legs[1], LimbState.GONE, WoundFamily.CUT, 0), legs[3], LimbState.GONE, WoundFamily.CUT, 0);
        GaitLean fallen = GaitLean.of(cow, leftSide, GaitPick.of(cow, leftSide));
        assertTrue(fallen.roll() < -1, "lies on its left side");
        assertEquals(GaitLean.NONE, GaitLean.of(cow, 0, GaitPick.of(cow, 0)));

        BodyPlan spider = BodyPlan.manyLegged("spider", 22, 14);
        int[] sl = spider.of(BodyPlan.Role.LEG);
        long s = 0;
        for (int k : sl) if (spider.limb(k).side() < 0) s = LimbState.with(s, k, LimbState.GONE, WoundFamily.CUT, 0);
        assertEquals(GaitPick.REGROUPED, GaitPick.of(spider, s));
        GaitLean tip = GaitLean.of(spider, s, GaitPick.REGROUPED);
        assertTrue(tip.roll() < 0 && tip.roll() >= -GaitLean.REGROUP_MAX, "tips toward the bare left side, held");
    }

    @Test
    void woundMarksSitOnTheStruckFace() {
        double[] min = {-2, -2, -2}, max = {2, 10, 2};
        for (WoundFamily f : WoundFamily.values()) {
            for (int stage = LimbState.HURT; stage <= LimbState.BROKEN; stage++) {
                java.util.List<WoundMarks.Mark> out = new java.util.ArrayList<>();
                WoundMarks.wound(min, max, 4, stage, f, false, 7, out);
                if (!f.wounds()) {
                    assertTrue(out.isEmpty(), f + " leaves no mark");
                    continue;
                }
                assertFalse(out.isEmpty(), f + " stage " + stage);
                for (WoundMarks.Mark m : out) {
                    // On the front (-Z) face: touching it, standing out of it, within the face's width and height.
                    assertTrue(m.max()[2] >= min[2] - 1e-6 && m.max()[2] <= min[2] + 0.02, f + " touches the face");
                    assertTrue(m.min()[2] < min[2], f + " stands out");
                    assertTrue(m.min()[0] >= min[0] - 1e-6 && m.max()[0] <= max[0] + 1e-6, f + " within x");
                    assertTrue(m.min()[1] >= min[1] - 1e-6 && m.max()[1] <= max[1] + 1e-6, f + " within y");
                }
            }
        }
        // A corroded trunk eaten through shows its ribs (several bone bars).
        java.util.List<WoundMarks.Mark> ribs = new java.util.ArrayList<>();
        WoundMarks.wound(new double[]{-4, 0, -2}, new double[]{4, 12, 2}, 4, LimbState.BROKEN, WoundFamily.CORRODE, true, 3, ribs);
        assertTrue(ribs.stream().filter(m -> m.mat() == WoundMarks.Mat.BONE).count() >= 3);
    }

    @Test
    void stumpsShowARawEndAndBone() {
        java.util.List<WoundMarks.Mark> out = new java.util.ArrayList<>();
        WoundMarks.stump(new double[]{-2, -2, -2}, new double[]{2, 10, 2}, 1, true, 3, WoundFamily.CUT, GoreFluid.RED, 1, out);
        WoundMarks.Mark stub = out.get(0);
        assertEquals(WoundMarks.Mat.SKIN, stub.mat());
        assertEquals(WoundMarks.Mat.FLESH, stub.faceMat());
        assertEquals(3, stub.face(), "the cut face is the far (+Y) end");
        assertEquals(1 + WoundMarks.STUMP_LIFT, stub.max()[1], 1e-9, "cut face lifted off the part's own end");
        assertEquals(-2 - WoundMarks.STUMP_LIFT, stub.min()[1], 1e-9, "joint end sunk into what it hangs from");
        WoundMarks.Mark bone = out.get(1);
        assertEquals(WoundMarks.Mat.BONE, bone.mat());
        assertTrue(bone.max()[1] > stub.max()[1], "bone pokes past the cut");
        out.clear();
        WoundMarks.stump(new double[]{-2, -2, -2}, new double[]{2, 10, 2}, 1, true, 3, WoundFamily.BURN, GoreFluid.RED, 1, out);
        assertEquals(WoundMarks.Mat.CHAR, out.get(0).faceMat(), "burnt ends are charred");
    }

    @Test
    void splatsGrowWithAmountAndRepeatForASeed() {
        long[] small = Splat.mask(5, 8, 8, 0.05), big = Splat.mask(5, 8, 8, 1);
        assertTrue(Splat.get(small, 8, 8) && Splat.get(big, 8, 8), "centred where it landed");
        assertTrue(Splat.count(big) > Splat.count(small) * 3);
        assertArrayEquals(big, Splat.mask(5, 8, 8, 1), "same on every client");
        java.util.List<int[]> runs = new java.util.ArrayList<>();
        Splat.runs(big, runs);
        int px = 0;
        for (int[] r : runs) px += r[2] - r[1];
        assertEquals(Splat.count(big), px, "runs cover every pixel once");
        assertTrue(runs.size() < Splat.count(big), "fewer quads than pixels");
    }

    @Test
    void plansMatchAnyModelsPartsByPlace() {
        // A cow: front legs are the model's legs at -Z, its right is the model's -X.
        BodyPlan cow = BodyPlan.quadruped("cow", 14.4, 22.4);
        int[] m = AnatomyMatch.match(cow, BlightMangleTest.cow());
        assertArrayEquals(new int[]{0, 1, 4, 5, 2, 3}, m);
        // A zombie by its banded plan: head, body, and legs low on their own side.
        BodyPlan banded = BodyPlan.bands("x", 9.6, 31.2);
        int[] z = AnatomyMatch.match(banded, BlightMangleTest.zombie());
        assertEquals(0, z[0]);
        assertEquals(2, z[1]);
        assertEquals(5, z[4], "right leg");
        assertEquals(6, z[5], "left leg");
        // A spider: six of its eight legs are matched, each once.
        int[] sp = AnatomyMatch.match(BodyPlan.manyLegged("spider", 22.4, 14.4), BlightMangleTest.spider());
        java.util.Set<Integer> legs = new java.util.HashSet<>();
        for (int i = 2; i < sp.length; i++) if (sp[i] >= 0) assertTrue(legs.add(sp[i]));
        assertEquals(6, legs.size());
        // A creeper (CreeperModel: head, body, then hind right/left, front right/left legs): upright, four stubs.
        var creeper = com.jams.relicforge.core.blight.Anatomy.of(List.of(
                BlightMangleTest.part(-1, "root", 0, 0, 0, 0),
                BlightMangleTest.part(0, "head", 0, 6, 0, 0, -4, -8, -4, 8, 8, 8),
                BlightMangleTest.part(0, "body", 0, 6, 0, 0, -4, 0, -2, 8, 12, 4),
                BlightMangleTest.part(0, "right_hind_leg", -2, 18, 4, 0, -2, 0, -2, 4, 6, 4),
                BlightMangleTest.part(0, "left_hind_leg", 2, 18, 4, 0, -2, 0, -2, 4, 6, 4),
                BlightMangleTest.part(0, "right_front_leg", -2, 18, -4, 0, -2, 0, -2, 4, 6, 4),
                BlightMangleTest.part(0, "left_front_leg", 2, 18, -4, 0, -2, 0, -2, 4, 6, 4)));
        assertArrayEquals(new int[]{1, 2, 5, 6, 3, 4}, AnatomyMatch.match(BodyPlan.creeper("creeper"), creeper));
        // A villager (VillagerModel): arms folded as one piece. A leg never stands in for an arm.
        var villager = com.jams.relicforge.core.blight.Anatomy.of(List.of(
                BlightMangleTest.part(-1, "root", 0, 0, 0, 0),
                BlightMangleTest.part(0, "head", 0, 0, 0, 0, -4, -10, -4, 8, 10, 8),
                BlightMangleTest.part(0, "body", 0, 0, 0, 0, -4, 0, -3, 8, 12, 6),
                BlightMangleTest.part(0, "arms", 0, 3, -1, -43, -8, -2, -2, 4, 8, 4, 4, -2, -2, 4, 8, 4, -4, 2, -2, 8, 4, 4),
                BlightMangleTest.part(0, "right_leg", -2, 12, 0, 0, -2, 0, -2, 4, 12, 4),
                BlightMangleTest.part(0, "left_leg", 2, 12, 0, 0, -2, 0, -2, 4, 12, 4)));
        int[] banded2 = AnatomyMatch.match(BodyPlan.bands("v", 9.6, 31.2), villager);
        assertTrue(banded2[3] != 4 && banded2[3] != 5 && banded2[2] != 4 && banded2[2] != 5, "no leg as an arm");
        assertArrayEquals(new int[]{1, 2, 3, 4, 5}, AnatomyMatch.match(BodyPlan.armsCrossed("v"), villager));
    }

    @Test
    void bossesNeverLoseTheirHeadOrLastLimb() {
        float[] h = fresh(ZOMBIE);
        LimbRules.Outcome o = LimbRules.apply(ZOMBIE, h, 0, HEAD, 1000, 20, WoundFamily.CUT, 0, true);
        assertEquals(LimbState.BROKEN, o.after());
        o = LimbRules.apply(ZOMBIE, h, o.state(), HEAD, 1000, 20, WoundFamily.CUT, 0, true);
        assertFalse(o.killed());
        // No one-blow severs: the arm breaks first, then comes off.
        long s = LimbRules.apply(ZOMBIE, h, 0, R_ARM, 1000, 20, WoundFamily.CUT, 0, true).state();
        assertEquals(LimbState.BROKEN, LimbState.stage(s, R_ARM));
        s = LimbRules.apply(ZOMBIE, h, s, R_ARM, 1000, 20, WoundFamily.CUT, 0, true).state();
        assertEquals(LimbState.GONE, LimbState.stage(s, R_ARM));
        s = LimbRules.apply(ZOMBIE, h, s, L_ARM, 1000, 20, WoundFamily.CUT, 0, true).state();
        s = LimbRules.apply(ZOMBIE, h, s, L_ARM, 1000, 20, WoundFamily.CUT, 0, true).state();
        assertEquals(LimbState.BROKEN, LimbState.stage(s, L_ARM), "the last arm stays on");
    }

    static BodyPlan quadruped() {
        java.util.List<BodyPlan.Limb> l = new java.util.ArrayList<>();
        l.add(new BodyPlan.Limb(BodyPlan.Role.HEAD, 0, new double[]{-4, 12, -14}, new double[]{4, 20, -8}, 0.2));
        l.add(new BodyPlan.Limb(BodyPlan.Role.TRUNK, 0, new double[]{-6, 12, -8}, new double[]{6, 22, 10}, 0.4));
        l.add(new BodyPlan.Limb(BodyPlan.Role.LEG, 1, new double[]{2, 0, -6}, new double[]{6, 12, -2}, 0.15));
        l.add(new BodyPlan.Limb(BodyPlan.Role.LEG, -1, new double[]{-6, 0, -6}, new double[]{-2, 12, -2}, 0.15));
        l.add(new BodyPlan.Limb(BodyPlan.Role.LEG, 1, new double[]{2, 0, 5}, new double[]{6, 12, 9}, 0.15));
        l.add(new BodyPlan.Limb(BodyPlan.Role.LEG, -1, new double[]{-6, 0, 5}, new double[]{-2, 12, 9}, 0.15));
        return new BodyPlan(l, BodyPlan.Kind.QUADRUPED, true, "cow");
    }

    @Test
    void woundsAreCutIntoTheCube() {
        int[] n = {4, 12, 4};
        float[] lo = {-1, -2, -2}, hi = {3, 10, 2};
        java.util.List<com.jams.relicforge.core.gore.Carve.Quad> whole = com.jams.relicforge.core.gore.Carve.mesh(lo, hi, n,
                java.util.List.of(), com.jams.relicforge.core.gore.Carve.Role.LIMB, WoundFamily.NONE, GoreFluid.RED);
        assertEquals(6, whole.size(), "an unwounded cube is its six faces");
        assertTrue(whole.stream().allMatch(q -> q.mat() == null));
        for (WoundFamily f : WoundFamily.values()) {
            java.util.List<com.jams.relicforge.core.gore.Carve.Op> ops = com.jams.relicforge.core.gore.Carve.wound(n, 4, LimbState.BROKEN, f,
                    com.jams.relicforge.core.gore.Carve.Role.LIMB, 11);
            if (!f.wounds()) {
                assertTrue(ops.isEmpty(), f + " cuts nothing");
                continue;
            }
            assertFalse(ops.isEmpty(), f + " leaves a wound");
            for (com.jams.relicforge.core.gore.Carve.Op op : ops) {
                for (int k = 0; k < 3; k++) assertTrue(op.min()[k] >= 0 && op.max()[k] <= n[k] && op.min()[k] < op.max()[k], f + " op in the grid");
            }
            java.util.List<com.jams.relicforge.core.gore.Carve.Quad> q = com.jams.relicforge.core.gore.Carve.mesh(lo, hi, n, ops,
                    com.jams.relicforge.core.gore.Carve.Role.LIMB, f, GoreFluid.RED);
            assertTrue(q.size() > 6, f + " changes the cube");
            assertTrue(q.stream().anyMatch(x -> x.mat() == null), f + " keeps its skin");
            for (com.jams.relicforge.core.gore.Carve.Quad x : q) {
                for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) {
                    float v = x.pos()[c * 3 + k];
                    assertTrue(v >= lo[k] - 1e-4 && v <= hi[k] + 1e-4, f + " quad inside the cube");
                }
            }
        }
        // A blast takes chunks out: there are holes (walls inside), not just paint.
        java.util.List<com.jams.relicforge.core.gore.Carve.Quad> blast = com.jams.relicforge.core.gore.Carve.mesh(lo, hi, n,
                com.jams.relicforge.core.gore.Carve.wound(n, 4, LimbState.BROKEN, WoundFamily.BLAST, com.jams.relicforge.core.gore.Carve.Role.LIMB, 3),
                com.jams.relicforge.core.gore.Carve.Role.LIMB, WoundFamily.BLAST, GoreFluid.RED);
        assertTrue(blast.stream().anyMatch(x -> x.mat() == WoundMarks.Mat.CHAR && x.shade() < 1), "burnt walls inside the bite");
    }

    @Test
    void everyBlowCarvesInsideItsCube() {
        int[] n = {4, 12, 4};
        float[] min = {-2, -2, -2}, max = {2, 10, 2};
        for (com.jams.relicforge.core.gore.WoundStyle st : com.jams.relicforge.core.gore.WoundStyle.values()) {
            for (int face = 0; face < 6; face++) {
                for (double k : new double[]{0.35, 1.0, 1.6}) {
                    java.util.List<com.jams.relicforge.core.gore.Carve.Op> ops = new java.util.ArrayList<>();
                    com.jams.relicforge.core.gore.Carve.hit(n, face, 0.9, 0.1, k, st, WoundFamily.CUT, WoundMarks.Mat.CHAR, k > 1, 100, true,
                            com.jams.relicforge.core.gore.Carve.Role.LIMB, 9, ops);
                    assertFalse(ops.isEmpty(), st + " face " + face);
                    for (var op : ops) for (int a = 0; a < 3; a++) {
                        assertTrue(op.min()[a] >= 0 && op.max()[a] <= n[a], st + " op out of the grid");
                    }
                    for (var q : com.jams.relicforge.core.gore.Carve.mesh(min, max, n, ops, com.jams.relicforge.core.gore.Carve.Role.LIMB, WoundFamily.CUT, GoreFluid.RED)) {
                        for (int c = 0; c < 4; c++) for (int a = 0; a < 3; a++) {
                            float v = q.pos()[c * 3 + a];
                            assertTrue(v >= min[a] - 1e-4 && v <= max[a] + 1e-4, st + " quad pokes out of the cube");
                        }
                    }
                }
            }
        }
        // A punch with a sword still cuts; a fist only bruises (paint first).
        java.util.List<com.jams.relicforge.core.gore.Carve.Op> slash = new java.util.ArrayList<>();
        com.jams.relicforge.core.gore.Carve.hit(n, 4, 0.5, 0.5, 0.35, com.jams.relicforge.core.gore.WoundStyle.SLASH, WoundFamily.CUT, null, false, 0, false,
                com.jams.relicforge.core.gore.Carve.Role.LIMB, 1, slash);
        assertTrue(slash.stream().anyMatch(com.jams.relicforge.core.gore.Carve.Op::remove));
        // An arrow leaves its shaft out of the face it entered.
        float[][] shaft = com.jams.relicforge.core.gore.Carve.lodged(min, max, n, 4, 0.5, 0.5, com.jams.relicforge.core.gore.WoundStyle.ARROW);
        assertNotNull(shaft);
        assertTrue(shaft[0][2] < min[2] - 3, "sticks out the front");
        assertNull(com.jams.relicforge.core.gore.Carve.lodged(min, max, n, 4, 0.5, 0.5, com.jams.relicforge.core.gore.WoundStyle.SLASH));
    }

    @Test
    void weaponsAndDeliveriesPickTheirLook() {
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.CHOP, com.jams.relicforge.core.gore.WoundStyle.forCategory("battleaxe"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.CLEAVE, com.jams.relicforge.core.gore.WoundStyle.forCategory("claymore"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.SLASH, com.jams.relicforge.core.gore.WoundStyle.forCategory("katana"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.STAB, com.jams.relicforge.core.gore.WoundStyle.forCategory("dagger"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.PUNCTURE, com.jams.relicforge.core.gore.WoundStyle.forCategory("spear"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.CRATER, com.jams.relicforge.core.gore.WoundStyle.forCategory("mace"));
        assertNull(com.jams.relicforge.core.gore.WoundStyle.forCategory("bow"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.BORE, com.jams.relicforge.core.gore.WoundStyle.forDelivery("searing_lance", "BEAM"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.THOUSAND_NICKS, com.jams.relicforge.core.gore.WoundStyle.forDelivery("thousand_cuts", "MARTIAL"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.SWAP, com.jams.relicforge.core.gore.WoundStyle.forDelivery("cut_and_paste", "SELF"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.BLOWOUT, com.jams.relicforge.core.gore.WoundStyle.forDelivery("nova", "AROUND_SELF"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.PELLETS, com.jams.relicforge.core.gore.WoundStyle.forDelivery("bolt", "PROJECTILE"));
        assertEquals(com.jams.relicforge.core.gore.WoundStyle.SURFACE, com.jams.relicforge.core.gore.WoundStyle.forDelivery("dragons_breath", "CONE"));
    }

    @Test
    void aBlowEntersTheFaceItStruck() {
        BodyPlan plan = BodyPlan.humanoid("zombie", false, true);
        int head = plan.of(BodyPlan.Role.HEAD)[0];
        double[] c = plan.limb(head).centre();
        // From in front (front is -Z), level with the head's top half.
        double[] e = com.jams.relicforge.core.gore.LimbLookup.entry(plan, head, new double[]{c[0], c[1] + 2, c[2] - 20}, new double[]{0, 0, 1});
        assertEquals(4, (int) e[0]);
        assertEquals(0, e[3], 1e-6);
        assertTrue(e[2] > 0.5);
        // From the creature's right side.
        e = com.jams.relicforge.core.gore.LimbLookup.entry(plan, head, new double[]{c[0] + 20, c[1], c[2]}, new double[]{-1, 0, 0});
        assertEquals(1, (int) e[0]);
    }

    @Test
    void overkillTakesThePieceItHit() {
        BodyPlan plan = BodyPlan.humanoid("zombie", false, true);
        int head = plan.of(BodyPlan.Role.HEAD)[0], arm = plan.of(BodyPlan.Role.ARM)[0], trunk = plan.of(BodyPlan.Role.TRUNK)[0];
        // A crushing kill with little to spare leaves the arm on; with half the creature's health over, it's off.
        assertEquals(LimbState.WHOLE, LimbState.stage(LimbRules.overkill(plan, 0, arm, null, WoundFamily.CRUSH, 0, 3, 20, false), arm));
        assertEquals(LimbState.GONE, LimbState.stage(LimbRules.overkill(plan, 0, arm, null, WoundFamily.CRUSH, 0, 10, 20, false), arm));
        // A cutting kill to the head takes it, however close.
        assertEquals(LimbState.GONE, LimbState.stage(LimbRules.overkill(plan, 0, head, null, WoundFamily.CUT, 0, 0.5, 20, false), head));
        // Never the trunk, never a boss.
        assertEquals(LimbState.WHOLE, LimbState.stage(LimbRules.overkill(plan, 0, trunk, null, WoundFamily.CUT, 0, 40, 20, false), trunk));
        assertEquals(0, LimbRules.overkill(plan, 0, arm, null, WoundFamily.CUT, 0, 40, 20, true));
        // A blast kill throws what faced it.
        float[] w = new float[plan.size()];
        java.util.Arrays.fill(w, 0.4f);
        w[arm] = 0.9f;
        w[trunk] = 1f;
        long s = LimbRules.overkill(plan, 0, -1, w, WoundFamily.BLAST, 0, 6, 20, false);
        assertEquals(LimbState.GONE, LimbState.stage(s, arm));
        assertEquals(LimbState.WHOLE, LimbState.stage(s, trunk));
        assertEquals(LimbState.WHOLE, LimbState.stage(s, head));
    }

    @Test
    void overlayLayersTakeHolesButNoPaint() {
        int[] head = {8, 8, 8};
        for (WoundFamily f : new WoundFamily[]{WoundFamily.CRUSH, WoundFamily.BLAST, WoundFamily.BURN, WoundFamily.CORRODE}) {
            java.util.List<com.jams.relicforge.core.gore.Carve.Quad> q = com.jams.relicforge.core.gore.Carve.mesh(new float[]{-4.5f, -8.5f, -4.5f}, new float[]{4.5f, 0.5f, 4.5f}, head,
                    com.jams.relicforge.core.gore.Carve.wound(head, 4, LimbState.BROKEN, f, com.jams.relicforge.core.gore.Carve.Role.HEAD, 3),
                    com.jams.relicforge.core.gore.Carve.Role.HEAD, f, GoreFluid.RED, true);
            assertFalse(q.isEmpty(), f.name());
            for (com.jams.relicforge.core.gore.Carve.Quad x : q) assertNull(x.mat(), f + " paints the hat");
        }
    }

    @Test
    void corrosionLeavesTheBones() {
        int[] trunk = {8, 12, 4};
        java.util.List<com.jams.relicforge.core.gore.Carve.Quad> q = com.jams.relicforge.core.gore.Carve.mesh(new float[]{-4, 0, -2}, new float[]{4, 12, 2}, trunk,
                com.jams.relicforge.core.gore.Carve.wound(trunk, 4, LimbState.BROKEN, WoundFamily.CORRODE, com.jams.relicforge.core.gore.Carve.Role.TRUNK, 5),
                com.jams.relicforge.core.gore.Carve.Role.TRUNK, WoundFamily.CORRODE, GoreFluid.RED);
        assertTrue(q.stream().filter(x -> x.mat() == WoundMarks.Mat.BONE).count() >= 3, "ribs and spine show");
        int[] limb = {4, 12, 4};
        java.util.List<com.jams.relicforge.core.gore.Carve.Quad> l = com.jams.relicforge.core.gore.Carve.mesh(new float[]{0, 0, 0}, new float[]{4, 12, 4}, limb,
                com.jams.relicforge.core.gore.Carve.wound(limb, 4, LimbState.BROKEN, WoundFamily.CORRODE, com.jams.relicforge.core.gore.Carve.Role.LIMB, 5),
                com.jams.relicforge.core.gore.Carve.Role.LIMB, WoundFamily.CORRODE, GoreFluid.RED);
        assertTrue(l.stream().anyMatch(x -> x.mat() == WoundMarks.Mat.BONE), "the bone core stands in the hole");
        // A hat layer gets holes but no inside.
        java.util.List<com.jams.relicforge.core.gore.Carve.Op> head = com.jams.relicforge.core.gore.Carve.wound(new int[]{8, 8, 8}, 4, LimbState.BROKEN,
                WoundFamily.BLAST, com.jams.relicforge.core.gore.Carve.Role.HEAD, 9);
        java.util.List<com.jams.relicforge.core.gore.Carve.Quad> hat = com.jams.relicforge.core.gore.Carve.mesh(new float[]{-4.5f, -8.5f, -4.5f},
                new float[]{4.5f, 0.5f, 4.5f}, new int[]{9, 9, 9}, com.jams.relicforge.core.gore.Carve.rescale(head, new int[]{8, 8, 8}, new int[]{9, 9, 9}),
                com.jams.relicforge.core.gore.Carve.Role.HEAD, WoundFamily.BLAST, GoreFluid.RED, true);
        assertTrue(hat.stream().allMatch(x -> x.mat() == null || x.shade() == 1), "only skin and paint on a hat");
        assertTrue(hat.size() > 6);
    }

    @Test
    void corpsesRestAgainstWhatStandsThere() {
        double[] flat = new double[12];
        java.util.Arrays.fill(flat, 0);
        var lie = com.jams.relicforge.core.gore.CorpseRest.of(flat, 0.25, 1.9, 0.3, true);
        assertEquals(Math.PI / 2, lie.angle(), 1e-9, "open flat ground: lies flat");
        assertFalse(lie.sit());
        double[] wall = new double[12];
        java.util.Arrays.fill(wall, 3);
        wall[0] = 0;
        wall[1] = 0;
        var slump = com.jams.relicforge.core.gore.CorpseRest.of(wall, 0.25, 1.9, 0.3, true);
        assertTrue(slump.angle() < Math.toRadians(40), "a wall half a block out holds it up");
        assertTrue(slump.sit(), "a biped against a wall sits slumped");
        assertFalse(com.jams.relicforge.core.gore.CorpseRest.of(wall, 0.25, 1.9, 0.3, false).sit(), "a beast only leans");
        double[] step = new double[12];
        java.util.Arrays.fill(step, 0.5);
        var onStep = com.jams.relicforge.core.gore.CorpseRest.of(step, 0.25, 1.9, 0.3, true);
        assertTrue(onStep.angle() < Math.PI / 2 && onStep.angle() > Math.toRadians(50), "a step props it a little");
        assertFalse(onStep.sit());
    }

    @Test
    void aPieceOfManyBoxesIsCarvedAsOne() {
        // A Facsimile limb: an upper box and a narrower lower box meeting at y 6, side by side in one frame.
        java.util.List<float[]> boxes = java.util.List.of(new float[]{0, 0, 0, 4, 6, 4}, new float[]{0.5f, 6, 0.5f, 3.5f, 12, 3.5f});
        var whole = Carve.meshPiece(boxes, java.util.List.of(), Carve.Role.LIMB, WoundFamily.CUT, GoreFluid.RED);
        for (var q : whole) assertNull(q.quad().mat(), "unhurt: all skin, no seam drawn between the boxes");
        assertTrue(whole.stream().anyMatch(q -> q.box() == 0) && whole.stream().anyMatch(q -> q.box() == 1), "each box's skin is its own");
        // A blow on the front (-Z) right at the join cuts one wound through both boxes, starting at the narrow box's own surface.
        java.util.List<Carve.Op> ops = new java.util.ArrayList<>();
        Carve.hitPiece(boxes, new double[]{2, 9, 0.5}, 4, 1.2, WoundStyle.BITE, WoundFamily.CRUSH, null, true, 0, false, Carve.Role.LIMB, 7, ops);
        assertFalse(ops.isEmpty());
        for (Carve.Op op : ops) if (op.remove()) assertTrue(op.max()[2] > 1, "bites in past the narrow box's front");
        var cut = Carve.meshPiece(boxes, ops, Carve.Role.LIMB, WoundFamily.CRUSH, GoreFluid.RED);
        assertTrue(cut.stream().anyMatch(q -> q.quad().mat() != null), "the inside shows");
    }

    @Test
    void aLyingBodyDrapesOverWhatsUnderIt() {
        double[] flat = new double[12];
        double[] d = com.jams.relicforge.core.gore.CorpseRest.drape(flat, 0.25, 1.9, 0.3);
        for (double a : d) assertEquals(90, Math.toDegrees(a), 3.1, "flat ground: all three lie flat");
        // Off a ledge just past its hips: legs on top, body bending down over it, head hanging lower.
        double[] ledge = new double[12];
        for (int k = 2; k < 12; k++) ledge[k] = -1;
        double[] over = com.jams.relicforge.core.gore.CorpseRest.drape(ledge, 0.25, 1.9, 0.3);
        assertTrue(over[0] < Math.toRadians(100), "legs stay on the top");
        assertTrue(over[1] > over[0] + Math.toRadians(15), "the body bends down over the edge");
        assertTrue(over[2] >= over[1], "the head hangs at least as low");
        // A step under the head: the head lifts off the body's line, the body stays flat.
        double[] step = new double[12];
        for (int k = 6; k < 12; k++) step[k] = 0.4;
        double[] lifted = com.jams.relicforge.core.gore.CorpseRest.drape(step, 0.25, 1.9, 0.3);
        assertTrue(lifted[2] < lifted[1] - Math.toRadians(8), "the head rests up on the step");
    }

    @Test
    void aBodyPushedIntoATreeGoesDownAnotherWay() {
        double[] tree = new double[12], open = new double[12];
        java.util.Arrays.fill(tree, 0);
        for (int k = 4; k < 7; k++) tree[k] = 6;  // a trunk a block out
        // A beast pushed into it falls over its other side instead of leaning stiff on the trunk.
        var beast = com.jams.relicforge.core.gore.CorpseRest.choose(i -> i == 0 ? tree : open, 3, 0.25, 1.9, 0.3, false);
        assertEquals(1, beast.way());
        assertEquals(Math.PI / 2, beast.rest().angle(), 1e-9);
        // Hemmed in every way, a biped sits down where it stands.
        var boxed = com.jams.relicforge.core.gore.CorpseRest.choose(i -> tree, 3, 0.25, 1.9, 0.3, true);
        assertTrue(boxed.rest().sit());
        // Down a slope it goes on over past flat, lying along the ground.
        double[] slope = new double[12];
        for (int k = 0; k < 12; k++) slope[k] = -0.25 * (k + 1);
        var down = com.jams.relicforge.core.gore.CorpseRest.of(slope, 0.25, 1.9, 0.3, true);
        assertTrue(down.angle() > Math.PI / 2 + 0.2, "lies down the slope, not over it");
    }

    @Test
    void aRoundGoesOnThroughEveryLimbOnItsLine() {
        // Side to side through a zombie's two reaching arms.
        var line = LimbLookup.through(ZOMBIE, new double[]{-40, 22, -8}, new double[]{1, 0, 0});
        assertEquals(2, line.size(), "both arms");
        assertEquals(L_ARM, (int) line.get(0)[0]);
        assertEquals(R_ARM, (int) line.get(1)[0]);
        for (int i = 1; i < line.size(); i++) assertTrue(line.get(i)[1] >= line.get(i - 1)[1], "nearest first");
        for (double[] r : line) {
            assertEquals(0, (int) r[3] / 2, "enters on an X face");
            assertNotEquals((int) r[3], (int) r[7], "leaves by the opposite face");
        }
        assertEquals(1, com.jams.relicforge.core.gore.WoundStyle.BULLET.passes(0.3, false));
        assertEquals(0, com.jams.relicforge.core.gore.WoundStyle.ARROW.passes(0.3, false));
        assertTrue(com.jams.relicforge.core.gore.WoundStyle.BULLET.passes(0.05, true) > 3);
        assertEquals(0, com.jams.relicforge.core.gore.WoundStyle.SLASH.passes(1, true));
    }

    @Test
    void aHardBladeBlowCutsTheBodyInTwo() {
        int level = 0, overhead = 128;
        assertTrue(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, false, LimbState.WHOLE, 10, 3, level), "250% of what the trunk has left");
        assertTrue(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.CHOP,
                true, false, LimbState.BROKEN, 1, 3, level), "or a broken trunk");
        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                false, false, LimbState.BROKEN, 10, 3, level), "only a killing blow");
        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CRUSH, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, false, LimbState.BROKEN, 10, 3, level), "a blade");
        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.STAB,
                true, false, LimbState.BROKEN, 10, 3, level), "a cut, not a thrust");
        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, true, LimbState.BROKEN, 10, 3, level), "never a boss");
        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, HEAD, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, false, LimbState.BROKEN, 10, 3, level), "a level blow at the head takes the head");
        assertTrue(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, HEAD, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.CLEAVE,
                true, false, LimbState.BROKEN, 10, 3, overhead), "an overhead one splits it from the crown");

        assertFalse(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, false, LimbState.BROKEN, 7, 3, level, 0.4, 20), "a blow under 40% of max health doesn't");
        assertTrue(com.jams.relicforge.core.gore.Bisect.cleaves(ZOMBIE, TRUNK, WoundFamily.CUT, com.jams.relicforge.core.gore.WoundStyle.SLASH,
                true, false, LimbState.BROKEN, 8, 3, level, 0.4, 20), "one of 40% does");
        // Across the waist: the legs go, the head's half stays, the arms are cut through.
        var waist = com.jams.relicforge.core.gore.Bisect.of(SKELETON, false, new double[]{0, 16, -2}, 1);
        assertEquals(1, waist.axis());
        assertTrue(waist.keepPositive());
        assertEquals((1 << R_LEG) | (1 << L_LEG), com.jams.relicforge.core.gore.Bisect.awayMask(SKELETON, waist));
        assertTrue(com.jams.relicforge.core.gore.Bisect.straddles(SKELETON.limb(R_ARM), waist));
        assertTrue(com.jams.relicforge.core.gore.Bisect.straddles(SKELETON.limb(TRUNK), waist));
        // Down the middle: one side's arm and leg go, head and trunk split.
        var split = com.jams.relicforge.core.gore.Bisect.of(SKELETON, true, null, 0);
        assertEquals(0, split.axis());
        int gone = com.jams.relicforge.core.gore.Bisect.awayMask(SKELETON, split);
        assertEquals(2, Integer.bitCount(gone));
        assertTrue(com.jams.relicforge.core.gore.Bisect.straddles(SKELETON.limb(HEAD), split));
        // A beast is cut across its middle and loses its hind half; a creeper its legs.
        BodyPlan cow = BodyPlan.quadruped("cow", 14.4, 22.4);
        var mid = com.jams.relicforge.core.gore.Bisect.of(cow, false, null, 0);
        assertEquals(2, mid.axis());
        assertFalse(mid.keepPositive(), "the head is out front");
        assertEquals((1 << 4) | (1 << 5), com.jams.relicforge.core.gore.Bisect.awayMask(cow, mid), "hind legs");
        BodyPlan creeper = BodyPlan.creeper("creeper");
        assertEquals(0b111100, com.jams.relicforge.core.gore.Bisect.awayMask(creeper, com.jams.relicforge.core.gore.Bisect.of(creeper, false, null, 0)));

        // The two halves of a cube fit back together: every voxel taken from exactly one of them.
        int[] n = {8, 12, 4};
        boolean[] left = new boolean[8 * 12 * 4], right = new boolean[left.length];
        for (var op : com.jams.relicforge.core.gore.Bisect.ops(n, 1, 0.4, true, 9)) mark(op, n, left);
        for (var op : com.jams.relicforge.core.gore.Bisect.ops(n, 1, 0.4, false, 9)) mark(op, n, right);
        for (int i = 0; i < left.length; i++) assertTrue(left[i] ^ right[i], "voxel " + i);
    }

    private static void mark(com.jams.relicforge.core.gore.Carve.Op op, int[] n, boolean[] out) {
        for (int x = op.min()[0]; x < op.max()[0]; x++)
            for (int y = op.min()[1]; y < op.max()[1]; y++)
                for (int z = op.min()[2]; z < op.max()[2]; z++) out[(x * n[1] + y) * n[2] + z] = true;
    }

    @Test
    void blowsFindLimbsWhereTheyAreDrawn() {
        // A zombie with both legs gone crawls face down: a blow straight down at the middle of where it lies, two
        // blocks ahead of its feet, finds its trunk, not empty air above its legs; and its lost legs are never found.
        long state = LimbState.with(LimbState.with(0, R_LEG, LimbState.GONE, WoundFamily.CUT, LimbState.FRONT), L_LEG, LimbState.GONE, WoundFamily.CUT, LimbState.FRONT);
        var pose = com.jams.relicforge.core.gore.PosedPlan.of(ZOMBIE, state, true);
        assertFalse(pose.none(), "it lies down");
        double[] head = com.jams.relicforge.core.gore.PosedPlan.pose(pose, ZOMBIE.limb(HEAD).centre());
        assertTrue(head[1] < 8, "its head is near the ground: " + head[1]);
        double[] trunk = com.jams.relicforge.core.gore.PosedPlan.pose(pose, ZOMBIE.limb(TRUNK).centre());
        double[][] r = com.jams.relicforge.core.gore.PosedPlan.unposeRay(pose, new double[]{trunk[0], 40, trunk[2]}, new double[]{0, -1, 0});
        int gone = com.jams.relicforge.core.gore.PosedPlan.goneMask(ZOMBIE, state);
        assertEquals(TRUNK, LimbLookup.ray(ZOMBIE, r[0], r[1], gone));
        r = com.jams.relicforge.core.gore.PosedPlan.unposeRay(pose, new double[]{head[0], 40, head[2]}, new double[]{0, -1, 0});
        assertEquals(HEAD, LimbLookup.ray(ZOMBIE, r[0], r[1], gone));
        // Whatever the pose, drawing and undrawing a point gives it back.
        var lean = new com.jams.relicforge.core.gore.PosedPlan.Pose(0.3, -0.2, new double[]{1, -2, 3});
        double[] p = {2, 17, -3}, back = com.jams.relicforge.core.gore.PosedPlan.unpose(lean, com.jams.relicforge.core.gore.PosedPlan.pose(lean, p));
        assertArrayEquals(p, back, 1e-9);
        // A standing body isn't turned at all.
        assertTrue(com.jams.relicforge.core.gore.PosedPlan.of(ZOMBIE, 0, true).none());
    }

    @Test
    void aimingFindsOnlyTheLimbsNotTheAirBetween() {
        // Level with the zombie's waist, just past its side: inside its box's corner, but no limb there.
        assertNull(LimbLookup.first(ZOMBIE, new double[]{-40, 6, -4}, new double[]{1, 0, 0}, 0), "between the legs, in front");
        // Its arm reaching out in front, past the end of its box, is struck.
        double[] f = LimbLookup.first(ZOMBIE, new double[]{6, 40, -12}, new double[]{0, -1, 0}, 0);
        assertNotNull(f);
        assertEquals(R_ARM, (int) f[0]);
        assertEquals(40 - 24 - 0.5, f[1], 1e-9, "how far along it met the arm's top (padded half a pixel)");
        // A gone arm isn't there to hit; a claim near a limb is believed, one far off isn't.
        assertNull(LimbLookup.first(ZOMBIE, new double[]{6, 40, -12}, new double[]{0, -1, 0}, 1 << R_ARM));
        assertTrue(LimbLookup.near(ZOMBIE, HEAD, new double[]{12, 28, -40}, new double[]{0, 0, 1}, 12));
        assertFalse(LimbLookup.near(ZOMBIE, HEAD, new double[]{30, 28, -40}, new double[]{0, 0, 1}, 12));
    }
}
