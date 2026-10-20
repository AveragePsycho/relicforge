package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideCues;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Scrivener's own visual cues, server side (ids from {@link InsideCues#SCRIVENER_CUES}, twenty of them), sent through
 * {@link InsideCues#near}/{@link InsideCues#to} and drawn by client.archivist.inside.ScrivenerVfx.
 */
public final class ScrivenerCues {
    private ScrivenerCues() {}

    static final int BASE = InsideCues.SCRIVENER_CUES;
    /** Ids: a stroke's guide line, ink spattered off the nib, the nib striking, a wall rising and dissolving, a line's burn. */
    public static final int GUIDE = BASE, SPATTER = BASE + 1, HIT = BASE + 2, WALL_RISE = BASE + 3, WALL_FALL = BASE + 4, BURN = BASE + 5;
    /** A patch about to be wiped (dust lifting off it), the palm's wipe, the page written back. */
    public static final int ERASE_TELL = BASE + 6, WIPE_DUST = BASE + 7, REWRITE = BASE + 8;
    /** The well: the nib dipping, the well opening to the Font, Font in it, choking, its seal blazing, a faller spat back. */
    public static final int DIP_SPLASH = BASE + 9, WELL_OPEN = BASE + 10, FONT_IN = BASE + 11, CHOKE = BASE + 12, SEAL = BASE + 13, SPAT = BASE + 14;

    static final double SEE = 64;

    private static Vec3 a(double[] l, double y) {
        return new Vec3(l[0], y, l[1]);
    }

    private static Vec3 b(double[] l, double y) {
        return new Vec3(l[2], y, l[3]);
    }

    /** A stroke's guide line, faint, firming as the nib comes ({@code k} 0..1 through the wind-up). */
    static void guide(ServerLevel level, double[] line, double y, float k) {
        InsideCues.near(level, GUIDE, a(line, y + 0.05), SEE, k, 0, 0, b(line, y + 0.05));
    }

    static void spatter(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SPATTER, at, SEE, 0, 0, 0);
    }

    static void hit(ServerLevel level, Vec3 at) {
        InsideCues.near(level, HIT, at, SEE, 0, 0, 0);
    }

    static void wallRise(ServerLevel level, Scrivener.Line l) {
        InsideCues.near(level, WALL_RISE, new Vec3(l.x0(), Scrivener.STAND, l.z0()), SEE, 0, 0, 0, new Vec3(l.x1(), Scrivener.STAND, l.z1()));
    }

    static void wallFall(ServerLevel level, Scrivener.Line l) {
        InsideCues.near(level, WALL_FALL, new Vec3(l.x0(), Scrivener.STAND, l.z0()), SEE, 0, 0, 0, new Vec3(l.x1(), Scrivener.STAND, l.z1()));
    }

    /** A written line's burn: blue embers along it (along a wall's foot). */
    static void burn(ServerLevel level, Scrivener.Line l, double y, boolean wall) {
        InsideCues.near(level, BURN, new Vec3(l.x0(), y, l.z0()), SEE, 0, 0, wall ? 1 : 0, new Vec3(l.x1(), y, l.z1()));
    }

    /** The patch about to be wiped, its four corners {x, z} by turns, {@code k} through the wind-up. */
    static void eraseTell(ServerLevel level, double[] corners, double y, float k) {
        Vec3 c0 = new Vec3(corners[0], y, corners[1]);
        InsideCues.near(level, ERASE_TELL, c0, SEE, k, 0, 0, new Vec3(corners[2], y, corners[3]), new Vec3(corners[4], y, corners[5]),
                new Vec3(corners[6], y, corners[7]));
    }

    /** Dust and loose letters thrown off before the palm, which sweeps along {@code yaw}'s -x. */
    static void wipeDust(ServerLevel level, Vec3 at, float yaw) {
        InsideCues.near(level, WIPE_DUST, at, SEE, yaw, 0, 0);
    }

    /** The page written back where it was erased: each column's top. */
    static void rewrite(ServerLevel level, List<BlockPos> cells, double y) {
        for (int i = 0; i < cells.size(); i += 32) {
            int n = Math.min(32, cells.size() - i);
            Vec3[] pts = new Vec3[n];
            for (int k = 0; k < n; k++) {
                BlockPos c = cells.get(i + k);
                pts[k] = new Vec3(c.getX() + 0.5, y, c.getZ() + 0.5);
            }
            InsideCues.near(level, REWRITE, pts[0], SEE, 0, 0, 0, pts);
        }
    }

    static void dipSplash(ServerLevel level, Vec3 mouth) {
        InsideCues.near(level, DIP_SPLASH, mouth, SEE, 0, 0, 0);
    }

    /** The well opens to the Font while the nib is in it: a ring of gold round its mouth, a beacon of motes. */
    static void wellOpen(ServerLevel level, Vec3 mouth) {
        InsideCues.near(level, WELL_OPEN, mouth, SEE, 0, 0, 0);
    }

    /** Font in the well, {@code share} of what chokes it. */
    static void fontIn(ServerLevel level, Vec3 mouth, float share) {
        InsideCues.near(level, FONT_IN, mouth, SEE, share, 0, 0);
    }

    static void chokeBurst(ServerLevel level, Vec3 mouth) {
        InsideCues.near(level, CHOKE, mouth, InsideCues.FAR, 0, 0, 0);
    }

    static void seal(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SEAL, at, SEE, 0, 0, 0);
    }

    static void spat(ServerLevel level, Vec3 at) {
        InsideCues.near(level, SPAT, at, SEE, 0, 0, 0);
    }
}
