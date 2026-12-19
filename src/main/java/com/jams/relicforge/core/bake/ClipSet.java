package com.jams.relicforge.core.bake;

/**
 * Every clip of one rig (horde rework W1), sampled into keyframes: rotation offsets per part, and a root channel. Built
 * once per rig by {@link ClipLibrary}; immutable after, shared by every body of that rig, read by {@link Pose}.
 */
public final class ClipSet {
    public static final int WALK = 0, LIMP = 1, SPRINT = 2, CRAWL = 3, IDLE_STAND = 4, IDLE_SWAY = 5, IDLE_SLUMP = 6,
            IDLE_LEAN = 7, LUNGE = 8, GRAB = 9, CLIMB = 10, HIT = 11, FALL = 12, TWITCH_HEAD = 13, TWITCH_ARM = 14, COUNT = 15;
    public static final String[] NAMES = {"walk", "limp", "sprint", "crawl", "idle_stand", "idle_sway", "idle_slump",
            "idle_lean", "lunge", "grab", "climb", "hit", "fall", "twitch_head", "twitch_arm"};
    /**
     * Clips that use the arms as authored (crawl on them, lunge and grab with them, climb, fall onto them): a body's arm
     * carriage ({@link BakedBody#carry}) is taken back while they play.
     */
    public static boolean usesArms(int clip) {
        return clip == CRAWL || clip == LUNGE || clip == GRAB || clip == CLIMB || clip == FALL;
    }

    /** Keyframes in every clip. */
    public static final int FRAMES = 16;

    public final int frames;
    public final int parts;
    /** [clip][frame][part][3] flattened: rotation offsets, degrees (added to the part's rest rotation). */
    public final float[] rot;
    /** [clip][frame][4]: root y shift (pixels), pitch, roll, yaw (degrees). */
    public final float[] root;
    /**
     * [part][3]: the offsets of a body standing still (no stride, no move): what an additive one-shot is measured
     * against, so a lunge laid over a walk adds only the lunge.
     */
    public final float[] base;
    private final boolean[] loops;

    ClipSet(int parts, float[] rot, float[] root, float[] base, boolean[] loops) {
        this.frames = FRAMES;
        this.parts = parts;
        this.rot = rot;
        this.root = root;
        this.base = base;
        this.loops = loops;
    }

    /** Whether a clip loops (phase wraps) or plays once (LUNGE, GRAB, HIT, FALL: phase clamps). */
    public boolean loops(int clip) {
        return loops[clip];
    }

    /** Offset {@code axis} of {@code part} at keyframe {@code frame} of {@code clip}. */
    public float offset(int clip, int frame, int part, int axis) {
        return rot[((clip * frames + frame) * parts + part) * 3 + axis];
    }

    public float rootChannel(int clip, int frame, int channel) {
        return root[(clip * frames + frame) * 4 + channel];
    }
}
