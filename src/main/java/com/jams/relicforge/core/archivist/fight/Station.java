package com.jams.relicforge.core.archivist.fight;

import java.util.ArrayList;
import java.util.List;

/**
 * A field station (Act 1, F6 answer A): the Archivist's own, dropped into the dish like a seed, half overgrown by the
 * Blight's lattice. A pod on four long legs: the pale shell of the Archivist's making, lattice grown over half of it,
 * a lens underneath that harvests what is below, the heart inside it, and on each leg a node that holds the heart
 * shut. Break the four nodes and the heart can be broken; break the heart and the station dies. Pure: the pod's blocks
 * relative to its middle, the legs as lines down to where the server finds ground.
 */
public final class Station {
    private Station() {}

    public static final int SHELL = 0, LATTICE = 1, LENS = 2, HEART = 3, NODE = 4, LEG = 5, GLOW = 6, HOLLOW = 7;
    /** The pod's half sizes, how high it stands, and how far out its feet plant. */
    public static final int POD_R = 6, POD_H = 5, STAND = 24, SPLAY = 15;
    public static final int NODES = 4;

    public record Voxel(int x, int y, int z, int kind) {}

    /** The pod, round its middle: an egg of shell and lattice, hollow inside, the heart at its floor, a lens below. */
    public static List<Voxel> pod(int seed) {
        List<Voxel> out = new ArrayList<>();
        for (int y = -POD_H - 1; y <= POD_H + 1; y++) {
            for (int z = -POD_R - 1; z <= POD_R + 1; z++) {
                for (int x = -POD_R - 1; x <= POD_R + 1; x++) {
                    // an egg, wider below its middle
                    double ry = y < 0 ? POD_H * 0.85 : POD_H * 1.15;
                    double d = (x * x + z * z) / (double) (POD_R * POD_R) + (y * y) / (ry * ry);
                    if (d > 1.0) continue;
                    boolean shell = d > 0.55;
                    if (!shell) {
                        out.add(new Voxel(x, y, z, HOLLOW));
                        continue;
                    }
                    // the lattice takes one side of it, ragged
                    double side = Math.atan2(z, x) + (Noise.hash(x, z, seed + 3) - 0.5) * 0.9 + y * 0.12;
                    boolean lattice = Math.sin(side + seed % 7) > 0.15;
                    boolean glow = !lattice && Noise.hash(x * 3 + y, z, seed + 9) < 0.08;
                    out.add(new Voxel(x, y, z, glow ? GLOW : lattice ? LATTICE : SHELL));
                }
            }
        }
        out.add(new Voxel(0, -POD_H + 1, 0, HEART));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (Math.abs(x) + Math.abs(z) <= 1) out.add(new Voxel(x, -POD_H - 1, z, LENS));
            }
        }
        return out;
    }

    /** A leg: from under the pod's rim (top) out and down to its foot, whose height the server finds. */
    public record Leg(int topX, int topY, int topZ, int footX, int footZ) {}

    public static List<Leg> legs(int seed) {
        List<Leg> out = new ArrayList<>();
        double turn = Noise.hash(1, 2, seed) * Math.PI / 2;
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2;
            int tx = (int) Math.round(Math.cos(a) * (POD_R - 1)), tz = (int) Math.round(Math.sin(a) * (POD_R - 1));
            double splay = SPLAY * (0.85 + 0.3 * Noise.hash(i, 3, seed));
            out.add(new Leg(tx, -1, tz, (int) Math.round(Math.cos(a) * splay), (int) Math.round(Math.sin(a) * splay)));
        }
        return out;
    }

    /** The blocks of a straight line between two points, ends included, each step one block. */
    public static List<int[]> line(int x0, int y0, int z0, int x1, int y1, int z1) {
        List<int[]> out = new ArrayList<>();
        int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
        if (n == 0) {
            out.add(new int[]{x0, y0, z0});
            return out;
        }
        int[] last = null;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            int[] p = {(int) Math.round(x0 + (x1 - x0) * t), (int) Math.round(y0 + (y1 - y0) * t), (int) Math.round(z0 + (z1 - z0) * t)};
            if (last != null && last[0] == p[0] && last[1] == p[1] && last[2] == p[2]) continue;
            out.add(p);
            last = p;
        }
        return out;
    }

    /** Where on its leg's line a node sits: about halfway down. */
    public static int nodeIndex(int lineLength) {
        return Math.max(0, lineLength / 2);
    }
}
