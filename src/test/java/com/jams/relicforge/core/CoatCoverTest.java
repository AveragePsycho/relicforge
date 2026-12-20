package com.jams.relicforge.core;

import com.jams.relicforge.client.crowd.hero.HeroCarve;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.BakedMesh;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.bake.BonedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.crowd.WoundDecals;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.gore.WoundStyle;
import com.jams.relicforge.core.horde.AgentEvents;
import com.jams.relicforge.core.horde.WoundRecord;
import com.jams.relicforge.core.infected.BloomMould;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Jams's playtest 2026-12-20: a hit on a Bloomed's face blanked the face. The plain head is one box and its eyes and
 * mouth are coat rects (MOULD quads) on it; a carve replaced the whole box and dropped every rect on it. Now a wound
 * keeps every coat quad whose surface still runs under it: on heroes (HeroCarve), on near Bloomed (BonedBody.carved),
 * and the crowd body (decals over the face, the face rects untouched).
 */
class CoatCoverTest {
    /** The front (-Z, bake face 0) coat quads of a mesh: the plain head's eyes and mouth. */
    private static int frontCoat(BakedMesh m) {
        int n = 0;
        for (int i = 0; i < m.quads; i++) if ((m.flags[i] & BakedMesh.MOULD) != 0 && m.q[i * BakedMesh.STRIDE + 2] < -0.9f) n++;
        return n;
    }

    private static BakeMeshTest.Ref plain() throws IOException {
        for (BakeMeshTest.Ref r : BakeMeshTest.refs()) if (BloomMould.PLAIN_HEAD.equals(r.g().head())) return r;
        return fail("no plain-headed reference body");
    }

    @Test
    void aHeroHitOnTheHeadKeepsItsEyesAndMouth() throws IOException {
        BakedBody b = plain().baked();
        int head = b.headPart;
        int before = frontCoat(b.full[head]);
        assertTrue(before >= 2, "eyes and mouth on the plain head: " + before);
        float[] rest = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, rest);
        float hx = rest[head * 12 + 3], hy = rest[head * 12 + 7], hz = rest[head * 12 + 11];
        float s = b.scale;
        float[] box = b.full[head].box;
        // A blow on the crown of the head: nothing on the face is opened, so every face rect stays.
        int crown = AgentEvents.hit(AgentEvents.LOST_HEAD, Math.round(-hx * s), Math.round((hy + box[4]) * s), Math.round(-hz * s),
                WoundStyle.SLASH.ordinal(), WoundFamily.CUT.ordinal(), false);
        BakedBody c = HeroCarve.carve(b, new int[]{crown}, 0, 1);
        assertNotSame(b.full[head], c.full[head], "the head was carved");
        assertEquals(before, frontCoat(c.full[head]), "a blow on the crown took face rects");
        // A blow on the face: only the rects over the wound go.
        int face = AgentEvents.hit(AgentEvents.LOST_HEAD, Math.round(-(hx + box[0] + 1) * s), Math.round((hy + box[1] + 1) * s),
                Math.round(-(hz + box[2]) * s), WoundStyle.STAB.ordinal(), WoundFamily.PIERCE.ordinal(), false);
        BakedBody d = HeroCarve.carve(b, new int[]{face}, 0, 1);
        assertTrue(frontCoat(d.full[head]) >= 1, "a small stab at the face's corner blanked the face");
    }

    @Test
    void aNearBloomedCarvedHeadKeepsTheCoatItsSurfaceStillCarries() throws IOException {
        BakeMeshTest.Ref r = plain();
        BakedBody baked = r.baked();
        int bone = baked.bone[baked.headPart];
        BonedBody b = BodyBaker.bakeBones(r.body(), r.g(), r.skin());
        BakedMesh m = b.mesh[bone];
        int before = frontCoat(m);
        assertTrue(before >= 2);
        float stretch = (float) r.body().bones().get(bone).stretch();
        boolean[] replaced = new boolean[r.body().bones().get(bone).cubes().size()];
        replaced[0] = true;
        // The carve gives back the head's own front face whole (no hole on it): its rects all stay.
        List<BonedBody.CarvedQuad> front = new ArrayList<>();
        for (int i = 0; i < m.quads; i++) {
            if ((m.flags[i] & BakedMesh.MOULD) != 0 || (m.src[i] >> 3 & 0x1FFF) != 0) continue;
            int o = i * BakedMesh.STRIDE;
            if (m.q[o + 2] > -0.9f) continue;
            float[] pos = new float[12], uv = new float[8];
            for (int k = 0; k < 4; k++) {
                pos[k * 3] = m.q[o + 3 + k * 5];
                pos[k * 3 + 1] = m.q[o + 4 + k * 5] / stretch;
                pos[k * 3 + 2] = m.q[o + 5 + k * 5];
                uv[k * 2] = m.q[o + 6 + k * 5];
                uv[k * 2 + 1] = m.q[o + 7 + k * 5];
            }
            front.add(new BonedBody.CarvedQuad(pos, uv, "skin", 1f, 4));
        }
        assertFalse(front.isEmpty());
        assertEquals(before, frontCoat(b.carved(bone, replaced, front)), "face rects dropped with the cube");
        // No surface left on that face (a wound through all of it): its rects go.
        assertEquals(0, frontCoat(b.carved(bone, replaced, List.of())));
    }

    @Test
    void aCrowdBodysFaceKeepsItsRectsUnderAWound() throws IOException {
        BakedBody b = plain().baked();
        int head = b.headPart;
        float[] rest = new float[b.parts * 12];
        Pose.compute(b, b.clips, ClipSet.IDLE_STAND, 0, rest);
        CrowdBodies cb = new CrowdBodies();
        int s = cb.add(1, 0);
        float sc = b.scale;
        cb.setHits(s, new int[]{AgentEvents.hit(AgentEvents.LOST_HEAD, Math.round(-rest[head * 12 + 3] * sc),
                Math.round((rest[head * 12 + 7] + 4) * sc), Math.round(-(rest[head * 12 + 11] - 4) * sc), WoundStyle.SLASH.ordinal(),
                WoundFamily.CUT.ordinal(), false)});
        new WoundDecals().place(cb, s, b);
        assertEquals(1, cb.decalN[s]);
        // The crowd body draws its own full mesh (eyes and mouth included) and the decal over it.
        CrowdFrameTest.Grab g = new CrowdFrameTest.Grab();
        BodyEmitter e = new BodyEmitter();
        e.view(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1});
        e.decals(cb.decalPos, cb.decalAux, s * WoundRecord.KEEP, cb.decalN[s]);
        int with = e.body(g, b, Governor.FULL, rest, 0, 0, 3, 1f, 0, 0, 1, 0, false, true);
        assertEquals(b.vertsFull + 8, with, "whole mesh (face rects kept) plus one gash");
    }
}
