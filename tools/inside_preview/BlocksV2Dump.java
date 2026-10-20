import com.jams.relicforge.core.archivist.inside.*;
import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;

import java.io.FileWriter;
import java.io.PrintWriter;

/**
 * The blocks the game puts in a box of the inside, as blockstates (block id and properties) and their light, for
 * tools/inside_preview/blocks_v2_ingame.py to draw with the real assets. {@link #look} mirrors
 * InsideChunkGenerator.state (which needs the game's registries), through the same {@link Looks}.
 *
 *   java BlocksV2Dump held|won x0 x1 z0 z1 y0 y1 out.txt      the plan's blocks in [x0, x1) x [z0, z1) x [y0, y1)
 *   java BlocksV2Dump fallen x0 x1 z0 z1 y0 y1 out.txt        held, with every falling stack down
 *   java BlocksV2Dump burst x0 x1 z0 z1 y0 y1 out.txt         held, with every cyst burst
 *   java BlocksV2Dump features out.txt                         every feature: ring kind district index x z (level)
 */
public class BlocksV2Dump {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("features")) {
            try (PrintWriter w = new PrintWriter(new FileWriter(a[1]))) {
                for (RingPlan.Feature f : RingPlan.features()) w.println("1 " + f.kind() + " " + f.district() + " " + f.index() + " " + f.r() + " " + f.z() + " 0");
                for (RingPlan.Feature f : StacksPlan.features()) w.println("2 " + f.kind() + " " + f.district() + " " + f.index() + " " + f.r() + " " + (Bands.TWO_Z + f.z()) + " " + StacksPlan.level(f));
                for (RingPlan.Feature f : ScriptoriumPlan.features()) w.println("3 " + f.kind() + " " + f.district() + " " + f.index() + " " + f.r() + " " + (Bands.THREE_Z + f.z()) + " 0");
                // ring two's ways up: "2 STAIRS|LADDER district floorA x z floorB" (x, z the cell's middle)
                for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                    for (var k : StacksPlan.parts(d).links) {
                        w.println("2 " + k.way() + " " + d + " " + k.floorA() + " " + (StacksPlan.start(d) + k.la()) + " " + (Bands.TWO_Z + k.za()) + " " + k.floorB());
                    }
                }
            }
            return;
        }
        boolean won = a[0].equals("won");
        int x0 = Integer.parseInt(a[1]), x1 = Integer.parseInt(a[2]), z0 = Integer.parseInt(a[3]), z1 = Integer.parseInt(a[4]);
        int y0 = Integer.parseInt(a[5]), y1 = Integer.parseInt(a[6]);
        StacksPlan.View two = won ? new StacksPlan.View() {
            public boolean clean(int d) { return true; }
            public int battery(int d, int i) { return 3; }
            public boolean deskClean(int d, int i) { return true; }
            public boolean indexLit(int d) { return true; }
        } : a[0].equals("fallen") ? new StacksPlan.View() {
            public boolean fallen(int d, int g) { return true; }
        } : StacksPlan.FRESH;
        ScriptoriumPlan.View three = won ? new ScriptoriumPlan.View() {
            public boolean clean(int d) { return true; }
            public int inkwell(int d, int i) { return 3; }
            public boolean rackClean(int d, int i) { return true; }
            public boolean sealed(int d) { return true; }
        } : ScriptoriumPlan.FRESH;
        InsidePlan.View v = won ? new InsidePlan.View() {
            public boolean clean(int d) { return true; }
            public boolean doorOpen(int d) { return false; }
            public int battery(int d, int i) { return 3; }
            public boolean spawnerClean(int d, int i) { return true; }
            public boolean eyeOpen(int d) { return false; }
            public int well(int d, int i) { return 2; }
            public boolean padLit(int d) { return true; }
            public StacksPlan.View stacks() { return two; }
            public ScriptoriumPlan.View three() { return three; }
        } : a[0].equals("fallen") ? new InsidePlan.View() {
            final InsidePlan.View o = InsidePlan.FRESH;
            public boolean clean(int d) { return o.clean(d); }
            public boolean doorOpen(int d) { return o.doorOpen(d); }
            public int battery(int d, int i) { return o.battery(d, i); }
            public boolean spawnerClean(int d, int i) { return o.spawnerClean(d, i); }
            public boolean eyeOpen(int d) { return o.eyeOpen(d); }
            public int well(int d, int i) { return o.well(d, i); }
            public boolean padLit(int d) { return o.padLit(d); }
            public StacksPlan.View stacks() { return two; }
        } : a[0].equals("burst") ? new InsidePlan.View() {
            final InsidePlan.View o = InsidePlan.FRESH;
            public boolean clean(int d) { return o.clean(d); }
            public boolean doorOpen(int d) { return o.doorOpen(d); }
            public int battery(int d, int i) { return o.battery(d, i); }
            public boolean spawnerClean(int d, int i) { return o.spawnerClean(d, i); }
            public boolean eyeOpen(int d) { return o.eyeOpen(d); }
            public int well(int d, int i) { return o.well(d, i); }
            public boolean padLit(int d) { return o.padLit(d); }
            public boolean cystBurst(int d, int i) { return true; }
        } : InsidePlan.FRESH;
        try (PrintWriter w = new PrintWriter(new FileWriter(a[7]))) {
            InsidePlan.fill(x0, z0, x1 - x0, z1 - z0, y0, y1, v, (x, y, z, f, t) -> {
                String s = look(f, t, x, y, z);
                if (s != null) w.println(x + " " + y + " " + z + " " + s);
            });
        }
    }

    /** A falling stack's board or books: "loose=..,facing=.." as InsideChunkGenerator.loose sets them. */
    static String loose(int tag, boolean shelf) {
        boolean turned = Looks.loose(tag) || Looks.torn(tag, shelf) != 0;
        return "facing=" + (turned ? DIRS[Looks.looseFacing(tag)] : "north") + ",loose=" + b(Looks.loose(tag)) + ",torn=" + Looks.torn(tag, shelf);
    }

    static String b(boolean v) {
        return v ? "true" : "false";
    }

    static final String[] DIRS = {"north", "east", "south", "west"};
    /** A floor vein tube's side as InsideBlocks.VeinSide names it. */
    static final String[] LINK = {"none", "side", "up", "down"};

    /** "block props light" for a fill, as InsideChunkGenerator.state has it; null for air. */
    static String look(Fill f, int tag, int x, int y, int z) {
        int ring = Looks.ring(z);
        boolean clean = (tag & 1) == 1;
        return switch (f) {
            case TISSUE -> tag == Looks.TISSUE_SCAR ? "archivist_crust stage=2 0" : "archivist_tissue variant=" + Math.min(2, Math.max(0, tag)) + " 0";
            case TISSUE_DEEP -> "archivist_tissue_deep - 0";
            case CRUST -> tag == 1 ? "archivist_crust_edge stage=0 3" : "archivist_crust stage=0 3";
            case VEIN -> (tag & Looks.VEIN_BAND) != 0
                    ? "archivist_vein cleansed=" + b(clean) + ",clamp=" + b(Looks.bandClamp(tag, x, z)) + ",north=" + b((tag & Looks.VEIN_N) != 0) + ",east=" + b((tag & Looks.VEIN_E) != 0)
                    + ",south=" + b((tag & Looks.VEIN_S) != 0) + ",west=" + b((tag & Looks.VEIN_W) != 0) + " " + (clean ? 5 : 4)
                    : "archivist_vein_tube stage=" + Looks.stage(clean) + ",north=" + LINK[Looks.veinLink(tag, 0)] + ",east=" + LINK[Looks.veinLink(tag, 1)]
                    + ",south=" + LINK[Looks.veinLink(tag, 2)] + ",west=" + LINK[Looks.veinLink(tag, 3)] + " " + (clean ? 5 : 4);
            case VEIN_WALL -> "archivist_vein_wall stage=" + Looks.stage(clean) + ",north=" + b((tag & Looks.VEIN_N) != 0) + ",east=" + b((tag & Looks.VEIN_E) != 0)
                    + ",south=" + b((tag & Looks.VEIN_S) != 0) + ",west=" + b((tag & Looks.VEIN_W) != 0) + " " + (clean ? 5 : 4);
            case PLATE -> "archivist_plate panel=" + Looks.panel(tag, x, y, z) + " 0";
            case PLATE_RIB -> "archivist_plate_rib facing=" + DIRS[Looks.ribFacing(tag)] + ",part=" + Looks.ribPart(tag) + " 0";
            case PLATE_DARK -> "archivist_plate_cap - 0";
            case LAMP -> "archivist_lamp - 15";
            case BARRIER, HOLLOW -> null;
            case DOOR_LID -> tag == 2 ? "archivist_iris_seam axis=x,cleansed=false 9" : "archivist_iris_blade blade=" + (tag == 1 ? 1 : 0) + " 0";
            case DOOR_RIM -> "archivist_iris_rim open=" + b(tag == 1) + " " + (tag == 1 ? 13 : 7);
            case SOCKET_RIM -> "archivist_socket_rim - 0";
            case SOCKET_SEAM -> "archivist_iris_seam axis=y,cleansed=false 9";
            case SOCKET_LID -> "archivist_socket_lid - 0";
            case LENS -> "archivist_lens - 0";
            case LENS_RIM -> "archivist_lens_rim - 12";
            case PUPIL -> "archivist_eye_pupil - 0";
            case IRIS -> "archivist_eye_iris glint=" + b(tag == 1) + " " + (tag == 1 ? 10 : 2);
            case BATTERY_SHELL -> "archivist_battery_shell charge=" + Looks.charge(tag) + ",ring=" + ring + ",tip=" + b((tag & Looks.TIP) != 0) + " " + new int[] {0, 3, 7, 13}[Looks.charge(tag)];
            case BATTERY_CORE -> "archivist_battery_core charge=" + Looks.charge(tag) + " " + new int[] {0, 6, 11, 15}[Looks.charge(tag)];
            case MARROW -> "archivist_marrow cleansed=" + b(tag == 1) + ",ring=" + ring + " 6";
            case MARROW_CORE -> "archivist_marrow_core cleansed=" + b(tag == 1) + ",ring=" + ring + " 13";
            case WELL_RIM -> "archivist_well_rim - 0";
            case WELL_BED -> "archivist_well_bed - 0";
            case FONT -> "font_light - 10";
            case PAD -> "archivist_pad - 0";
            case PAD_RING -> "archivist_pad_ring lit=" + b(tag == 1) + " " + (tag == 1 ? 12 : 0);
            case PAD_CORE -> "archivist_pad_core lit=" + b(tag == 1) + " " + (tag == 1 ? 15 : 0);
            case RIFT_LIP -> "archivist_rift_lip cleansed=false,seam=" + b(tag == 1) + " " + (tag == 1 ? 9 : 0);
            case BRIDGE -> "archivist_light_bridge rail=" + b(tag == 1) + " 13";
            case VELLUM -> "archivist_vellum page=" + b(ring == 3) + " 0";
            case INK -> "archivist_ink look=" + Looks.ink(ring, y) + " 0";
            case SHELF -> "archivist_shelf " + loose(tag, true) + " 0";
            case BOOKS -> "archivist_books variant=" + Math.floorMod(tag, 4) + "," + loose(tag, false) + " 0";
            case SPECIMEN -> "archivist_specimen variant=" + Math.floorMod(tag, 4) + " 3";
            case RAIL -> "archivist_rail cleansed=" + b(tag == 1) + " " + (tag == 1 ? 4 : 0);
            case INDEX -> "archivist_index lit=" + b(clean) + ",part=" + ((tag & Looks.LECTERN_HEAD) != 0 ? 2 : (tag & Looks.LECTERN_BASE) != 0 ? 1 : 0) + " " + (clean ? 10 : 0);
            case DESK -> "archivist_desk - 0";
            case CHAIN -> "archivist_page_chain - 0";
            case QUILL -> tag == 1 ? "archivist_nib - 6" : "archivist_quill axis=" + (tag == 2 ? "x" : tag == 3 ? "z" : "y") + " 0";
            case WAX -> (clean ? "archivist_wax_lit" : "archivist_wax") + " piece=" + Looks.sealPiece(tag) + " " + (clean ? 11 : 0);
            case INK_FLOOD -> "archivist_ink_flood - 0";
            case FOLD_STAIR -> "archivist_leaf_ramp facing=" + (tag == 1 ? "west" : "east") + " 0";
            case STAIR -> "archivist_spiral_step facing=" + DIRS[Math.floorMod(tag, 4)] + " 0";
            case LADDER -> "archivist_rolling_ladder facing=" + DIRS[Math.floorMod(tag, 4)] + " 0";
            case CYST -> "archivist_cyst blister=" + Looks.cystBlister(tag) + ",open=" + b(Looks.cystBurst(tag)) + " " + (Looks.cystBurst(tag) ? 0 : 5);
            case CANAL -> "archivist_canal back=" + b(tag == 1) + " 8";
        };
    }
}
