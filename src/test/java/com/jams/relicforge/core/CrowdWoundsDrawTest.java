package com.jams.relicforge.core;

import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CorpseFit;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.HangingArms;
import com.jams.relicforge.core.crowd.WoundDecals;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.WoundRecord;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** Crowd wounds, client side: decals from the kept record, caps, the halved body, hanging arms, corpse fit. */
class CrowdWoundsDrawTest {
    private static final float[] I34 = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, I33 = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    private static BakedBody body() throws IOException {
        return BakeMeshTest.refs().get(0).baked();
    }

    /** A HIT at a part's joint (rest pose), as the server writes it (world px: x to its left, y up, z to its front). */
    private static int hitAt(BakedBody b, float[] rest, byte role, int limb, int style, boolean broken) {
        int p = b.part(role);
        float x = rest[p * 12 + 3], y = rest[p * 12 + 7] - 2, z = rest[p * 12 + 11];
        float s = b.scale;
        return AgentEvents.hit(limb, Math.round(-x * s), Math.round(y * s), Math.round(-z * s), style, WoundFamily.CUT.ordinal(), broken);
    }

    @Test
    void aLateJoinerSeesTheSameWoundsAsOneWhoWatched() throws IOException {
        BakedBody b = body();
        float[] rest = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, rest);
        int[] blows = {
                hitAt(b, rest, BakedBody.ARM_UPPER_L, AgentEvents.LOST_ARM_L, WoundStyle.SLASH.ordinal(), false),
                hitAt(b, rest, BakedBody.CHEST, 0, WoundStyle.ARROW.ordinal(), false),
                hitAt(b, rest, BakedBody.LEG_UPPER_R, AgentEvents.LOST_LEG_R, WoundStyle.BULLET.ordinal(), true),
                hitAt(b, rest, BakedBody.HEAD, AgentEvents.LOST_HEAD, WoundStyle.STAB.ordinal(), false),
                hitAt(b, rest, BakedBody.ARM_LOWER_R, AgentEvents.LOST_ARM_R, WoundStyle.CHOP.ordinal(), false),
                hitAt(b, rest, BakedBody.TORSO, 0, WoundStyle.BORE.ordinal(), true)};
        // The server's record (Horde keeps it with WoundRecord.push).
        int[] server = new int[WoundRecord.KEEP];
        int n = 0;
        for (int a : blows) n = WoundRecord.push(server, 0, n, a);
        // One viewer saw every HIT; one joined late and got the record with the seed.
        CrowdBodies watched = new CrowdBodies(), late = new CrowdBodies();
        int sw = watched.add(7, 0), sl = late.add(7, 0);
        for (int a : blows) watched.hit(sw, a);
        late.setHits(sl, java.util.Arrays.copyOf(server, n));
        assertEquals(n, watched.nHits[sw]);
        assertEquals(n, late.nHits[sl]);
        for (int k = 0; k < n; k++) assertEquals(late.hits[sl * WoundRecord.KEEP + k], watched.hits[sw * WoundRecord.KEEP + k]);
        WoundDecals d = new WoundDecals();
        d.place(watched, sw, b);
        d.place(late, sl, b);
        assertEquals(n, watched.decalN[sw]);
        for (int k = 0; k < n; k++) {
            assertEquals(watched.decalPos[sw * WoundRecord.KEEP + k], late.decalPos[sl * WoundRecord.KEEP + k]);
            assertEquals(watched.decalAux[sw * WoundRecord.KEEP + k], late.decalAux[sl * WoundRecord.KEEP + k]);
        }
    }

    @Test
    void aBlowLandsOnTheLimbItStruckAndTheWeaponPicksTheMark() throws IOException {
        BakedBody b = body();
        float[] rest = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, rest);
        byte[] roles = {BakedBody.ARM_UPPER_L, BakedBody.LEG_UPPER_R, BakedBody.HEAD, BakedBody.CHEST};
        int[] limbs = {AgentEvents.LOST_ARM_L, AgentEvents.LOST_LEG_R, AgentEvents.LOST_HEAD, 0};
        for (int i = 0; i < roles.length; i++) {
            int arg = hitAt(b, rest, roles[i], limbs[i], WoundStyle.SLASH.ordinal(), false);
            int pos = WoundDecals.placeOne(b, BodyEmitter.meshes(b, Governor.FULL), rest, arg);
            assertTrue(pos >= 0);
            byte got = b.role[WoundDecals.part(pos)];
            if (limbs[i] == 0) assertTrue(got == BakedBody.CHEST || got == BakedBody.TORSO, "trunk blow on " + got);
            else assertEquals(BodyEmitter.lostRole(roles[i], limbs[i]), BodyEmitter.lostRole(got, limbs[i]), "on role " + got);
        }
        assertEquals(WoundDecals.SHAFT, WoundDecals.kind(AgentEvents.hit(0, 0, 10, 0, WoundStyle.ARROW.ordinal(), 3, false)));
        assertEquals(WoundDecals.BULLET, WoundDecals.kind(AgentEvents.hit(0, 0, 10, 0, WoundStyle.BULLET.ordinal(), 3, false)));
        assertEquals(WoundDecals.BURN, WoundDecals.kind(AgentEvents.hit(0, 0, 10, 0, 0, WoundFamily.BURN.ordinal(), false)));
        assertEquals(WoundDecals.GASH, WoundDecals.kind(AgentEvents.hit(0, 0, 10, 0, WoundStyle.SLASH.ordinal(), 1, false)));
    }

    @Test
    void decalsDrawOnFullOnlyAndCapsAndTheHalfOnEveryTier() throws IOException {
        BakedBody b = body();
        float[] world = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.WALK, 0.3f, world);
        CrowdBodies cb = new CrowdBodies();
        int s = cb.add(1, 0);
        float[] rest = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, rest);
        cb.setHits(s, new int[]{hitAt(b, rest, BakedBody.CHEST, 0, WoundStyle.SLASH.ordinal(), false),
                hitAt(b, rest, BakedBody.CHEST, 0, WoundStyle.ARROW.ordinal(), false),
                hitAt(b, rest, BakedBody.LEG_UPPER_L, AgentEvents.LOST_LEG_L, WoundStyle.SLASH.ordinal(), true)});
        new WoundDecals().place(cb, s, b);
        assertEquals(3, cb.decalN[s]);
        BodyEmitter e = new BodyEmitter();
        e.view(I34, I33);
        CrowdFrameTest.Count c = new CrowdFrameTest.Count();
        int plain = e.body(c, b, Governor.FULL, world, 3, 0, 3, 1f, 0, 0, 1, 0, false, true);
        e.decals(cb.decalPos, cb.decalAux, s * WoundRecord.KEEP, cb.decalN[s]);
        int wounded = e.body(c, b, Governor.FULL, world, 3, 0, 3, 1f, 0, 0, 1, 0, false, true);
        // A gash (rim + flesh), a shaft (rim + two sticks), a Broken gash (rim + flesh + bone): 8 + 12 + 12.
        assertEquals(plain + 32, wounded);
        // Forgotten after one body; and never on MID.
        assertEquals(plain, e.body(c, b, Governor.FULL, world, 3, 0, 3, 1f, 0, 0, 1, 0, false, true));
        e.decals(cb.decalPos, cb.decalAux, s * WoundRecord.KEEP, cb.decalN[s]);
        assertEquals(b.vertsMid, e.body(c, b, Governor.MID, world, 3, 0, 3, 1f, 0, 0, 1, 0, false, true));
        // Cut in two: the chest and all above it hidden, one cap at the waist, on every tier.
        for (int tier : new int[]{Governor.FULL, Governor.MID, Governor.FAR}) {
            int whole = e.body(c, b, tier, world, 3, 0, 3, 1f, 0, 0, 1, 0, false, true);
            int above = 0;
            for (int p = 0; p < b.parts; p++) {
                boolean up = false;
                for (int q = p; q >= 0; q = b.parent[q]) if (b.role[q] == BakedBody.CHEST) up = true;
                if (up) above += BodyEmitter.meshes(b, tier)[p].vertices();
            }
            assertTrue(above > 0);
            int half = e.body(c, b, tier, world, 3, 0, 3, 1f, 0, 0, 1, AgentEvents.LOST_HALF, false, true);
            assertEquals(whole - above + 4, half, "tier " + tier);
            // A hero's carved socket (NO_STUMP) still caps the waist; extras() draws the same caps without the meshes.
            assertEquals(4, e.extras(c, b, tier, world, 3, 0, 3, 1f, 0, 0, 1, AgentEvents.LOST_HALF | BodyEmitter.NO_STUMP));
            assertEquals(0, e.extras(c, b, tier, world, 3, 0, 3, 1f, 0, 0, 1, AgentEvents.LOST_ARM_L | BodyEmitter.NO_STUMP));
            assertEquals(4, e.extras(c, b, tier, world, 3, 0, 3, 1f, 0, 0, 1, AgentEvents.LOST_ARM_L));
        }
    }

    @Test
    void aBrokenArmHangsWhateverItsClipDoes() throws IOException {
        BakedBody b = body();
        float[] world = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.GRAB, 0.5f, world);
        int up = b.part(BakedBody.ARM_UPPER_L), other = b.part(BakedBody.ARM_UPPER_R);
        float[] before = world.clone();
        HangingArms h = new HangingArms();
        h.apply(b, world, AgentEvents.LOST_ARM_L, 3.0, 0.15f, 100, 42L);
        // Its long axis (part +Y) points up/down in body space, swinging at most ~35 degrees.
        assertTrue(Math.abs(world[up * 12 + 5]) > 0.8f, "upper arm Y axis y " + world[up * 12 + 5]);
        // Its joint stays where the pose put it; the other arm is untouched.
        assertEquals(before[up * 12 + 3], world[up * 12 + 3], 1e-5);
        assertEquals(before[up * 12 + 7], world[up * 12 + 7], 1e-5);
        for (int k = 0; k < 12; k++) assertEquals(before[other * 12 + k], world[other * 12 + k], 1e-6);
        // The lower arm hangs from the upper arm's end (its joint moved with it).
        int low = b.part(BakedBody.ARM_LOWER_L);
        if (low >= 0) assertTrue(world[low * 12 + 7] < world[up * 12 + 7], "elbow below the shoulder");
        // Stateless: the same inputs give the same swing.
        float[] again = before.clone();
        h.apply(b, again, AgentEvents.LOST_ARM_L, 3.0, 0.15f, 100, 42L);
        assertArrayEquals(world, again, 0f);
    }

    @Test
    void aCorpseOnASlopeLiesAlongIt() throws IOException {
        BakedBody b = body();
        float[] world = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.FALL, 1f, world);
        float[] out = new float[3];
        // Ground rising 0.4 a block along +x, 0.2 a block along +z, half a block under the feet at the origin.
        CorpseFit.Ground slope = (x, y, z) -> (float) (-0.5 + 0.4 * x + 0.2 * z);
        float yaw = 0.7f;
        assertTrue(CorpseFit.fit(b, world, 0, 0, 0, yaw, slope, out));
        float[] flat = world.clone();
        CorpseFit.apply(b, world, out[0], out[1], out[2]);
        // Every joint keeps its height over the ground as it had lying on flat ground (within a fraction of a block).
        float s = b.scale / 16f;
        float th = (float) (Math.PI * 1.5 - yaw), c = (float) Math.cos(th), sn = (float) Math.sin(th);
        double worst = 0;
        for (int p = 0; p < b.parts; p++) {
            float bx = world[p * 12 + 3], by = world[p * 12 + 7], bz = world[p * 12 + 11];
            double wx = (c * bx + sn * bz) * s, wy = by * s, wz = (-sn * bx + c * bz) * s;
            double over = wy - (-0.5 + 0.4 * wx + 0.2 * wz);
            worst = Math.max(worst, Math.abs(over - flat[p * 12 + 7] * s));
        }
        assertTrue(worst < 0.12, "joints off the slope by " + worst + " blocks");
        assertTrue(Math.abs(out[0]) > 0.05 || Math.abs(out[1]) > 0.05, "tilted");
        // No ground: no fit.
        assertFalse(CorpseFit.fit(b, world, 0, 0, 0, yaw, (x, y, z) -> Float.NaN, out));
    }
}
