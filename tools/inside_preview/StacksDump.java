package com.jams.relicforge.core.archivist.inside;

import java.io.FileWriter;
import java.io.PrintWriter;

/**
 * Ring two's blocks for tools/inside_preview/blocks_preview.py: StacksPlan's fills in a box, one per line, held by the
 * Blight (fresh) or won back (every district cleansed, its index lit, its desks cleansed, its batteries charged). In the
 * plan's package to reach {@code StacksPlan.column} with a won view. Args: x0 x1 z0 z1 y0 y1 fresh|won out.
 */
public class StacksDump {
    public static void main(String[] a) throws Exception {
        int x0 = Integer.parseInt(a[0]), x1 = Integer.parseInt(a[1]), z0 = Integer.parseInt(a[2]), z1 = Integer.parseInt(a[3]);
        int y0 = Integer.parseInt(a[4]), y1 = Integer.parseInt(a[5]);
        StacksPlan.View v = a[6].equals("won") ? new StacksPlan.View() {
            public boolean clean(int d) { return true; }
            public boolean doorOpen(int d) { return true; }
            public int battery(int d, int i) { return 3; }
            public boolean deskClean(int d, int i) { return true; }
            public boolean eyeOpen(int d) { return true; }
            public boolean indexLit(int d) { return true; }
        } : StacksPlan.FRESH;
        try (PrintWriter w = new PrintWriter(new FileWriter(a[7]))) {
            for (int x = x0; x < x1; x++) for (int z = z0; z < z1; z++) {
                StacksPlan.column(x, z, y0, y1, v, (bx, by, bz, f, t) -> {
                    if (f != InsidePlan.Fill.HOLLOW && f != InsidePlan.Fill.BARRIER) w.println(bx + " " + by + " " + bz + " " + f + " " + t);
                });
            }
        }
    }
}
