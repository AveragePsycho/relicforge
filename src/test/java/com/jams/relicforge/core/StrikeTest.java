package com.jams.relicforge.core;

import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.Mat4;
import com.jams.relicforge.core.facsimile.Reach;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Going for prey: reaching, striking, rearing up, and a neck that turns with the head. */
class StrikeTest {
    private static final LimbRig.Ground FLAT = (x, z, near) -> 0;

    private static double dist(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static BodyGenome body(String plan, String arms, String legs, String head) {
        return new BodyGenome(7, plan, "slender", 1, head, arms, arms, legs, legs, List.of(), "waxy", "offbeat",
                List.of("stare"), 1.0, 0xFFFFFF);
    }

    /** A body standing at the origin facing +Z (yaw 0), its rigs ticked {@code ticks} times with this aim. */
    private record Stand(BodyAssembly.Assembled body, BodyPose.Rigging r, BodyFrame f) {
        Mat4[] pose() {
            return BodyPose.pose(body, null, r, f, 1f);
        }

        void tick(Reach.Aim aim, int ticks) {
            for (int t = 0; t < ticks; t++) {
                if (r.rig() != null) r.rig().tick(f, 0, 0, true, false, "offbeat", FLAT);
                double lift = r.rig() == null ? 0 : r.rig().fit(1f, f).dy() / 16;
                if (r.hands() != null) r.hands().tick(f, lift, 0, 0, aim.at() != null, false, FLAT);
                r.reach().tick(f, lift, aim, r.rig());
            }
        }
    }

    private static Stand stand(BodyPool pool, BodyGenome g) {
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        Stand s = new Stand(body, BodyPose.Rigging.build(body), new BodyFrame(0, 0, 0, 0, 1));
        s.tick(Reach.Aim.NONE, 6);
        return s;
    }

    @Test
    void rushingHandsGoForYouAndHoldStraightWhenYoureOutOfReach() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("upright", "gaunt", "human", "blank"));
        BodyAssembly.Assembled b = s.body();
        double chest = b.heightBlocks() * 0.6;
        // Inside its reach it doesn't grope (it would strike instead).
        s.tick(new Reach.Aim(new double[]{0, chest, 0.5}, false, false, false, false), 8);
        for (int i = 0; i < s.r().arms().size(); i++) assertEquals(0, s.r().reach().weight(i, 1f), 1e-9, "no reaching in reach");
        // Just out of reach: hands up at it, held there.
        double armLen = s.r().arms().get(0).length() / 16;
        double[] near = {0, chest, armLen * 1.4};
        s.tick(new Reach.Aim(near, false, false, false, false), 8);
        for (int i = 0; i < s.r().arms().size(); i++) assertEquals(1, s.r().reach().weight(i, 1f), 1e-9, "reaching firmly");
        Mat4[] frames = s.pose();
        double[] at = s.f().toBody(near[0], near[1], near[2]);
        for (int i = 0; i < s.r().arms().size(); i++) {
            BodyLimbs.Limb arm = s.r().arms().get(i);
            double[] wrist = frames[arm.chain()[arm.chain().length - 1]].origin();
            double[] shoulder = frames[arm.chain()[0]].origin();
            assertTrue(dist(wrist, at) < dist(shoulder, at), "hand " + i + " is out towards it");
            assertTrue(dist(wrist, at) < armLen * 16 * 0.6, "hand " + i + " is as near it as it gets: " + dist(wrist, at));
        }
        // Far: arms straight out at it.
        double[] far = {0, chest, 9};
        s.tick(new Reach.Aim(far, false, true, false, false), 8);
        frames = s.pose();
        double[] there = s.f().toBody(far[0], far[1], far[2]);
        for (int i = 0; i < s.r().arms().size(); i++) {
            BodyLimbs.Limb arm = s.r().arms().get(i);
            double[] wrist = frames[arm.chain()[arm.chain().length - 1]].origin();
            double[] shoulder = frames[arm.chain()[0]].origin();
            double reach = dist(wrist, shoulder);
            assertTrue(reach > arm.length() * 0.9, "hand " + i + " held out straight: " + reach / arm.length());
            double[] toTarget = norm(sub(there, shoulder)), toHand = norm(sub(wrist, shoulder));
            assertTrue(dot(toTarget, toHand) > 0.97, "hand " + i + " pointing at it: " + dot(toTarget, toHand));
        }
        // Gone: the hands come back to the animation.
        s.tick(Reach.Aim.NONE, 10);
        for (int i = 0; i < s.r().arms().size(); i++) assertEquals(0, s.r().reach().weight(i, 1f), 1e-9);
    }

    @Test
    void windingUpSpreadsTheHandsWiderThanRushing() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand rush = stand(pool, body("upright", "gaunt", "human", "blank"));
        Stand wind = stand(pool, body("upright", "gaunt", "human", "blank"));
        double[] at = {0, rush.body().heightBlocks() * 0.6, 3};
        rush.tick(new Reach.Aim(at, false, true, false, false), 10);
        wind.tick(new Reach.Aim(at, true, false, false, false), 10);
        assertTrue(spread(wind) > spread(rush) + 4, "wound up: " + spread(wind) + " vs rushing " + spread(rush));
    }

    private static double spread(Stand s) {
        Mat4[] frames = s.pose();
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (BodyLimbs.Limb arm : s.r().arms()) {
            double x = frames[arm.chain()[arm.chain().length - 1]].origin()[0];
            lo = Math.min(lo, x);
            hi = Math.max(hi, x);
        }
        return hi - lo;
    }

    @Test
    void eachBlowIsTheOtherHandAndTheBodyLeansInWithItsFeetPlanted() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("upright", "gaunt", "human", "blank"));
        double[] at = {0, s.body().heightBlocks() * 0.6, 1.2};
        int[] strikers = new int[2];
        for (int blow = 0; blow < 2; blow++) {
            s.tick(new Reach.Aim(at, false, false, true, false), 4);
            assertTrue(s.r().reach().lean(1f) < -5, "leaning into the blow: " + s.r().reach().lean(1f));
            int best = -1;
            double most = 0;
            for (int i = 0; i < s.r().arms().size(); i++) {
                if (s.r().reach().weight(i, 1f) > most + 0.2) {
                    most = s.r().reach().weight(i, 1f);
                    best = i;
                }
            }
            strikers[blow] = best;
            // Feet stay on their footholds while it leans.
            Mat4[] frames = s.pose();
            for (int i = 0; i < s.r().limbs().size(); i++) {
                BodyLimbs.Limb l = s.r().limbs().get(i);
                double[] foot = s.r().rig().foot(i, 1f);
                double[] want = s.f().toBody(foot[0], foot[1], foot[2]);
                want[1] += l.drop();
                assertEquals(0, dist(frames[l.chain()[l.chain().length - 1]].origin(), want), 0.6, "foot " + i + " planted");
            }
            s.tick(new Reach.Aim(at, false, false, false, false), 8);
        }
        assertTrue(strikers[0] >= 0 && strikers[1] >= 0 && strikers[0] != strikers[1], "a different hand each blow " + strikers[0] + "," + strikers[1]);
    }

    @Test
    void aCrawlerRearsUpToClawAndComesBackDownOnItsHands() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("crawler", "gaunt", "human", "blank"));
        List<BodyLimbs.Limb> limbs = s.r().limbs();
        double[] at = {0, 1.0, 1.4};
        s.tick(new Reach.Aim(at, false, false, true, false), 8);
        assertTrue(s.r().reach().lean(1f) > 5, "rears back: " + s.r().reach().lean(1f));
        Mat4[] frames = s.pose();
        int up = 0;
        for (int i = 0; i < limbs.size(); i++) {
            BodyLimbs.Limb l = limbs.get(i);
            double[] end = frames[l.chain()[l.chain().length - 1]].origin();
            double[] foot = s.r().rig().foot(i, 1f);
            double[] want = s.f().toBody(foot[0], foot[1], foot[2]);
            want[1] += l.drop();
            if (l.kind() == BodyAssembly.Kind.ARM) {
                assertTrue(s.r().rig().held(i), "arm " + i + " held up");
                if (end[1] > want[1] + 3) up++;
            } else {
                assertEquals(0, dist(end, want), 0.6, "leg " + i + " holds it up, planted");
            }
        }
        assertEquals(2, up, "both arms up off the ground");
        // Prey gone: down it comes, the hands stepping back onto the ground.
        s.tick(Reach.Aim.NONE, 25);
        for (int i = 0; i < limbs.size(); i++) {
            assertFalse(s.r().rig().held(i));
            assertFalse(s.r().rig().stepping(i), "settled");
        }
        assertEquals(0, s.r().reach().lean(1f), 0.5);
    }

    @Test
    void frozenMidReachItStaysThatWay() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("upright", "gaunt", "human", "blank"));
        double[] at = {0, 1.2, 2};
        s.tick(new Reach.Aim(at, false, true, false, false), 2);
        double before = s.r().reach().weight(0, 1f);
        assertTrue(before > 0.2 && before < 1);
        s.tick(new Reach.Aim(null, false, false, false, true), 10);
        assertEquals(before, s.r().reach().weight(0, 1f), 1e-9, "caught mid-reach");
    }

    @Test
    void aLongNeckTurnsWithTheHead() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyAssembly.Assembled b = BodyAssembly.assemble(pool, body("upright", "gaunt", "human", "long_neck"));
        BodyAnimator.Input look = new BodyAnimator.Input(0, 0, 0, 60, 0, true, false, false, false, 0, 1, "offbeat", false);
        double[][] anim = BodyAnimator.pose(b, look);
        int necks = 0;
        for (int i = 0; i < b.bones().size(); i++) {
            BodyAssembly.Placed p = b.bones().get(i);
            if (p.role().equals("neck")) {
                necks++;
                assertTrue(Math.abs(anim[i][1]) > 3, "neck link " + i + " turns too");
            }
        }
        assertTrue(necks > 0);
        // The face ends up turned the whole way, shared out or not.
        Mat4 rest = BodyPose.fk(b, null).world()[b.head()], turned = BodyPose.fk(b, anim).world()[b.head()];
        double[] a = rest.rotation(), c = turned.rotation();
        // The head's facing (-Z), flattened.
        double ya = Math.toDegrees(Math.atan2(-a[2], -a[8])), yc = Math.toDegrees(Math.atan2(-c[2], -c[8]));
        double d = Math.abs(((yc - ya) + 540) % 360 - 180);
        assertEquals(60, d, 15, "the face turned " + d);
    }

    private static Reach.Aim moving(double[] at, FacsimileKit.Move m, FacsimileKit.Phase p, double progress) {
        return new Reach.Aim(at, false, false, false, false, m, p, progress);
    }

    @Test
    void aBladeArmGoesUpThenSweepsAcrossTheFront() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("upright", "blade", "human", "blank"));
        s.r().reach().armMoves(java.util.Set.of(FacsimileKit.Move.BLADE), java.util.Set.of(FacsimileKit.Move.BLADE));
        double[] at = {0, s.body().heightBlocks() * 0.6, 1.6};
        s.tick(moving(at, FacsimileKit.Move.BLADE, FacsimileKit.Phase.WINDUP, 0.5), 6);
        Mat4[] up = s.pose();
        BodyLimbs.Limb left = s.r().arms().stream().filter(a -> a.side() < 0).findFirst().orElseThrow();
        double[] hand = up[left.chain()[left.chain().length - 1]].origin(), shoulder = up[left.chain()[0]].origin();
        assertTrue(hand[1] > shoulder[1] + 5, "raised: " + (hand[1] - shoulder[1]));
        s.tick(moving(at, FacsimileKit.Move.BLADE, FacsimileKit.Phase.ACTIVE, 0), 1);
        double startX = s.pose()[left.chain()[left.chain().length - 1]].origin()[0];
        s.tick(moving(at, FacsimileKit.Move.BLADE, FacsimileKit.Phase.ACTIVE, 1), 2);
        double endX = s.pose()[left.chain()[left.chain().length - 1]].origin()[0];
        assertTrue(endX > startX + 6, "the left blade sweeps across to the right: " + startX + " -> " + endX);
    }

    @Test
    void aLampreyCoilsThenShootsItsHeadOutToBite() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        Stand s = stand(pool, body("upright", "gaunt", "human", "lamprey"));
        int head = s.body().head();
        double[] rest = s.pose()[head].origin();
        double[] at = {0, s.body().heightBlocks() * 0.6, 4};
        s.tick(moving(at, FacsimileKit.Move.LUNGE, FacsimileKit.Phase.WINDUP, 1), 3);
        Mat4[] coil = s.pose();
        double[] coiled = coil[head].origin();
        assertTrue(coiled[2] > rest[2] + 1, "draws back: " + rest[2] + " -> " + coiled[2]);
        // Coiled, not stretched: every link keeps its length.
        for (int i = 0; i < s.body().bones().size(); i++) {
            if (!s.body().bones().get(i).role().equals("neck")) continue;
            assertEquals(1, size(coil[i]), 1e-6, "link " + i + " unstretched");
        }
        s.tick(moving(at, FacsimileKit.Move.LUNGE, FacsimileKit.Phase.ACTIVE, 4.0 / FacsimileKit.Move.LUNGE.active), 3);
        double[] bite = s.pose()[head].origin();
        double[] want = s.f().toBody(at[0], at[1], at[2]);
        assertTrue(dist(bite, want) < 2, "the mouth is at it, " + dist(bite, want) + " off, " + dist(rest, want) + " from rest");
    }

    @Test
    void aSacSwellsBeforeItBirthsAndAGlandBeforeItSpits() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        BodyGenome g = new BodyGenome(7, "upright", "slender", 1, "blank", "gaunt", "gaunt", "human", "human",
                List.of(new BodyGenome.Growth("brood_sac", 0, "back"), new BodyGenome.Growth("spit_gland", 0, "chest")),
                "waxy", "offbeat", List.of("stare"), 1.0, 0xFFFFFF);
        Stand s = stand(pool, g);
        int sac = -1, gland = -1;
        for (int i = 0; i < s.body().bones().size(); i++) {
            if (s.body().bones().get(i).role().equals("sac")) sac = i;
            if (s.body().bones().get(i).role().equals("gland")) gland = i;
        }
        assertTrue(sac >= 0 && gland >= 0);
        double restSac = size(s.pose()[sac]), restGland = size(s.pose()[gland]);
        double[] at = {0, 1.2, 4};
        s.tick(moving(at, FacsimileKit.Move.BROOD, FacsimileKit.Phase.WINDUP, 0.9), 2);
        assertTrue(size(s.pose()[sac]) > restSac * 1.1, "the sac swells");
        s.tick(moving(at, FacsimileKit.Move.SPIT, FacsimileKit.Phase.WINDUP, 1), 2);
        Mat4[] frames = s.pose();
        assertTrue(size(frames[gland]) > restGland * 1.3, "the gland swells");
        double[] r = frames[s.body().head()].rotation();
        assertTrue(-r[5] > 0.3, "the head rears back: its front points up " + -r[5]);
    }

    private static double size(Mat4 m) {
        double[] r = m.rotation();
        return Math.sqrt(r[0] * r[0] + r[3] * r[3] + r[6] * r[6]);
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] norm(double[] a) {
        double l = Math.sqrt(dot(a, a));
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
