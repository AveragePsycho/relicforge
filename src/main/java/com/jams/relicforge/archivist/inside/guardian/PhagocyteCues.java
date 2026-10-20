package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Phagocyte's own visual cues, server side (ids from {@link InsideCues#PHAGOCYTE_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.PhagocyteVfx.
 */
public final class PhagocyteCues {
    private PhagocyteCues() {}

    static final int BASE = InsideCues.PHAGOCYTE_CUES;
    public static final int ROLL_TELL = BASE, ROLL_DUST = BASE + 1, ROLL_HIT = BASE + 2, ROLL_STOP = BASE + 3, SLAM_TELL = BASE + 4,
            SLAM = BASE + 5, IRIS_OPEN = BASE + 6, IRIS_GLOW = BASE + 7, IRIS_SHUT = BASE + 8, REFUSE = BASE + 9, LUNGE_TELL = BASE + 10,
            SWALLOW = BASE + 11, NUCLEUS_HIT = BASE + 12, INSIDE = BASE + 13, SPIT = BASE + 14, DIGEST = BASE + 15;

    /** How far its cues are seen. */
    static final double RANGE = 64;

    /** Winding up a roll: the floor scuffed and kicked up under it, {@code half} its half-width, toward {@code dir} (+1/-1 along x). */
    static void rollTell(ServerLevel level, Vec3 feet, double half, int dir, BlockState under) {
        InsideCues.near(level, ROLL_TELL, feet, RANGE, (float) half, dir, Block.getId(under));
    }

    /** Rolling: a dust trail behind it, its chips of floor. */
    static void rollDust(ServerLevel level, Vec3 feet, double half, int dir, BlockState under) {
        InsideCues.near(level, ROLL_DUST, feet, RANGE, (float) half, dir, Block.getId(under));
    }

    /** It rolls through someone (at their middle), running {@code dir}. */
    static void rollHit(ServerLevel level, Vec3 at, int dir) {
        InsideCues.near(level, ROLL_HIT, at, RANGE, 0, dir, 0);
    }

    /** It brakes (at its arena's edge, a wall, or run out), its front at {@code front}. */
    static void rollStop(ServerLevel level, Vec3 front, double half, BlockState under) {
        InsideCues.near(level, ROLL_STOP, front, RANGE, (float) half, 0, Block.getId(under));
    }

    /** Rearing to slam: the shockwave's reach marked on the floor round it, {@code k} (0..1) how far into the wind-up. */
    static void slamTell(ServerLevel level, Vec3 feet, double r, float k) {
        InsideCues.near(level, SLAM_TELL, feet, RANGE, (float) r, k, 0);
    }

    /** The slam lands: a blue-white shockwave running out {@code r}. */
    static void slam(ServerLevel level, Vec3 feet, double r, BlockState under) {
        InsideCues.near(level, SLAM, feet, RANGE, (float) r, 0, Block.getId(under));
    }

    /** Its iris shield slides open at {@code iris} (the aperture's middle), facing {@code face}. */
    static void irisOpen(ServerLevel level, Vec3 iris, Vec3 face) {
        InsideCues.near(level, IRIS_OPEN, iris, RANGE, 0, 0, 0, iris.add(face));
    }

    /** The lattice glow from its open iris, now and then while it stays open. */
    static void irisGlow(ServerLevel level, Vec3 iris, Vec3 face) {
        InsideCues.near(level, IRIS_GLOW, iris, RANGE, 0, 0, 0, iris.add(face));
    }

    /** It shuts. */
    static void irisShut(ServerLevel level, Vec3 iris) {
        InsideCues.near(level, IRIS_SHUT, iris, RANGE, 0, 0, 0);
    }

    /** A hit from outside turned by its shut shield, where it struck. */
    static void refuse(ServerLevel level, Vec3 at) {
        InsideCues.near(level, REFUSE, at, 32, 0, 0, 0);
    }

    /** Its pods reaching for the grab point: where they'll catch marked on the floor, {@code r} round, {@code k} (0..1) the wind-up. */
    static void lungeTell(ServerLevel level, Vec3 grab, double r, float k) {
        InsideCues.near(level, LUNGE_TELL, grab, RANGE, (float) r, k, 0);
    }

    /** It swallows someone at {@code at}. */
    static void swallow(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SWALLOW, at, RANGE, 0, 0, 0);
    }

    /** Its nucleus struck from inside, at {@code nucleus}; {@code k} (0..1) how near the swallowed one is to bursting out. */
    static void nucleusHit(ServerLevel level, Vec3 nucleus, float k) {
        InsideCues.near(level, NUCLEUS_HIT, nucleus, RANGE, k, 0, 0);
    }

    /** What the swallowed player sees inside: motes round the nucleus lighting the membrane (theirs alone). */
    static void inside(ServerPlayer p, Vec3 nucleus, float k) {
        InsideCues.to(p, INSIDE, nucleus.x, nucleus.y, nucleus.z, k, 0, 0);
    }

    /** Someone spat or bursting out of its front at {@code at}, going {@code face}; {@code burst} when they fought their way out. */
    static void spit(ServerLevel level, Vec3 at, Vec3 face, boolean burst) {
        InsideCues.near(level, SPIT, at, RANGE, 0, 0, burst ? 1 : 0, at.add(face));
    }

    /** It digests whoever it holds (at their middle). */
    static void digest(ServerLevel level, Vec3 at) {
        InsideCues.near(level, DIGEST, at, 32, 0, 0, 0);
    }
}
