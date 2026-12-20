package com.jams.relicforge.core.bake;

/**
 * How much of each clip's trunk turn a body takes (horde rework A3, Jams's playtest 2026-12-20: a hunched body hunting
 * folded at the waist like a hinge). A clip's chest and hips turns land on top of the body's posture; per body and clip
 * they are scaled down, once at bake, so the chest never bends {@link #BEND} or more over the hips and the trunk never
 * leans {@link #LEAN} or more forward, at any phase. Clips on hands or the ground (crawl, claw crawl, clamber, climb,
 * fall) are left whole: lying or clambering is what they are for.
 */
public final class TrunkRoom {
    private TrunkRoom() {}

    /** Limits, degrees (under the test's 45 and 60, for the blends between frames and a listing body's roll). */
    public static final float BEND = 44, LEAN = 57;

    /** Whether a clip has the body on its hands or the ground (no limit on its trunk). */
    public static boolean grounded(int clip) {
        return clip == ClipSet.CRAWL || clip == ClipSet.CLAW_CRAWL || clip == ClipSet.CLAMBER || clip == ClipSet.CLIMB
                || clip == ClipSet.FALL || clip >= ClipSet.PILE_BRACE && clip <= ClipSet.PILE_DROP;
    }

    /** Per clip, the share of its trunk turns body b takes (0..1); null when every clip fits whole. */
    static float[] of(BakedBody b) {
        int to = b.part(BakedBody.TORSO), ch = b.part(BakedBody.CHEST);
        if (to < 0 || ch < 0 || b.clips == null) return null;
        ClipSet cs = b.clips;
        int parts = cs.parts, frames = cs.frames;
        float restT = b.restRot[to * 3], restC = b.restRot[ch * 3];
        float[] out = new float[ClipSet.COUNT];
        boolean any = false;
        for (int clip = 0; clip < ClipSet.COUNT; clip++) {
            float s = 1;
            if (!grounded(clip)) {
                for (int f = 0; f < frames; f++) {
                    int r = ((clip * frames + f) * parts) * 3;
                    float ct = cs.rot[r + to * 3] - cs.base[to * 3], cc = cs.rot[r + ch * 3] - cs.base[ch * 3];
                    float rp = cs.root[(clip * frames + f) * 4 + 1];
                    // Forward is - about X: the chest's bend over the hips, and the trunk's lean (root, hips, chest).
                    s = Math.min(s, room(-restC, -cc, BEND));
                    s = Math.min(s, room(-(rp + restT + restC), -(ct + cc), LEAN));
                }
            }
            out[clip] = s;
            any |= s < 1;
        }
        return any ? out : null;
    }

    /** The largest share s (0..1) with base + s x add under limit (1 when add doesn't push toward it). */
    private static float room(float base, float add, float limit) {
        if (base + add <= limit || add <= 0) return 1;
        return Math.max(0, Math.min(1, (limit - base) / add));
    }
}
