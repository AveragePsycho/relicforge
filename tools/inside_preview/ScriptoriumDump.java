package com.jams.relicforge.core.archivist.inside;

import java.io.FileWriter;
import java.io.PrintWriter;

/**
 * Ring three's blocks for tools/inside_preview/blocks_preview.py: ScriptoriumPlan's fills in a box, one per line, held
 * by the Blight (fresh) or won back (every district cleansed and sealed, its racks cleansed, its inkwells charged). In
 * the plan's package to reach {@code ScriptoriumPlan.column}. Args: x0 x1 z0 z1 y0 y1 fresh|won out.
 */
public class ScriptoriumDump {
    public static void main(String[] a) throws Exception {
        int x0 = Integer.parseInt(a[0]), x1 = Integer.parseInt(a[1]), z0 = Integer.parseInt(a[2]), z1 = Integer.parseInt(a[3]);
        int y0 = Integer.parseInt(a[4]), y1 = Integer.parseInt(a[5]);
        ScriptoriumPlan.View v = a[6].equals("won") ? new ScriptoriumPlan.View() {
            public boolean clean(int d) { return true; }
            public int inkwell(int d, int i) { return 3; }
            public boolean rackClean(int d, int i) { return true; }
            public boolean sealed(int d) { return true; }
            public boolean padLit(int d) { return true; }
        } : ScriptoriumPlan.FRESH;
        try (PrintWriter w = new PrintWriter(new FileWriter(a[7]))) {
            for (int x = x0; x < x1; x++) for (int z = z0; z < z1; z++) {
                ScriptoriumPlan.column(x, z, y0, y1, v, (bx, by, bz, f, t) -> {
                    if (f != InsidePlan.Fill.HOLLOW && f != InsidePlan.Fill.BARRIER) w.println(bx + " " + by + " " + bz + " " + f + " " + t);
                });
            }
        }
    }
}
