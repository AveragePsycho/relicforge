import com.jams.relicforge.core.horde.*;

/**
 * Nav build micro-benchmark (horde rework W0, from the perf thread 2026-12-17): 256 chunks of a city of shells with
 * doorways, built five times over; prints the time per first build and per rebuild, and the node count.
 *   java NavBuildBench
 */
public class NavBuildBench {
    public static void main(String[] a) {
        VoxelTerrain t = new VoxelTerrain(0, 40, 0, 256, 160, 256);
        t.fill(0, 40, 0, 255, 62, 255, true);
        java.util.Random r = new java.util.Random(7);
        for (int b = 0; b < 120; b++) {
            int x = r.nextInt(240), z = r.nextInt(240), w = 6 + r.nextInt(10), d = 6 + r.nextInt(10), fl = 1 + r.nextInt(6);
            for (int f = 0; f < fl; f++) {
                int y = 63 + f * 4;
                t.fill(x, y, z, x + w, y, z + d, true);
                t.fill(x, y + 1, z, x + w, y + 3, z, true);
                t.fill(x, y + 1, z + d, x + w, y + 3, z + d, true);
                t.fill(x, y + 1, z, x, y + 3, z + d, true);
                t.fill(x + w, y + 1, z, x + w, y + 3, z + d, true);
                t.fill(x + 2, y + 1, z, x + 3, y + 2, z, false);
            }
        }
        for (int rep = 0; rep < 5; rep++) {
            NavWorld n = new NavWorld(t);
            long t0 = System.nanoTime();
            for (int cx = 0; cx < 16; cx++) for (int cz = 0; cz < 16; cz++) n.build(cx, cz);
            long t1 = System.nanoTime();
            for (int cx = 0; cx < 16; cx++) for (int cz = 0; cz < 16; cz++) n.build(cx, cz);
            long t2 = System.nanoTime();
            System.out.printf("first builds %.3f ms/chunk, rebuilds %.3f ms/chunk, nodes %d%n", (t1 - t0) / 1e6 / 256, (t2 - t1) / 1e6 / 256, n.nodeCount());
        }
    }
}
