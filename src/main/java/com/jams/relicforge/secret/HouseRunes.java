package com.jams.relicforge.secret;

import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rune.TrapPlanner;
import com.jams.relicforge.core.secret.HouseArrays;
import com.jams.relicforge.core.secret.ResearchPlan;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.rune.Inscription;
import com.jams.relicforge.rune.InscriptionData;
import com.jams.relicforge.rune.InscriptionService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Research Floor's runes as real awl carvings (Jams 2026-11-02: "hooked into the existing rune awling & writ
 * system, not just unique blocks"). Every rune the plan calls for ({@link ResearchPlan#carvings}) is cut into its block
 * by the House ({@link Inscription#HOUSE}) with the same planner as the world's wild traps, so the ordinary inscription
 * renderer draws its grooves and an awl reads it. Nobody but a creative player can cut or scrape them: the floor
 * refuses breaking, and carving asks the same question.
 * <p>They show the building's mood in their grooves ({@link #look}, used by InscriptionService for House faces):
 * calm blue; red while security is roused (the Security hall's own floor always); a cell's ring filling gold rune by
 * rune as its valve is turned, empty once the cell is broken; a hidden plate amber.
 */
public final class HouseRunes {
    private HouseRunes() {}

    static final int CALM = 0x5EC8FF, ALARM = 0xFF4A3A, ACTIVE = 0xFFD27A, PLATE = 0xFFB040, MAINS = 0x5FB4FF, HOT = 0xFF7A2A;

    /**
     * Jams 2026-11-02 ("Working House arrays"): which carvings are charged and run. Plates, circuits and rings
     * everywhere; the watching bands and lintels only round the Security hall (elsewhere they're cut and lit but asleep,
     * or the whole floor would be one long alarm).
     */
    static boolean working(ResearchPlan.Carving c) {
        return switch (c.role()) {
            case PLATE, CIRCUIT, RING -> true;
            case BAND, LINTEL -> nearHall(c.x(), c.y(), c.z());
            // (the mains' conduits carry the floor's Mana, FloorMains; they hold none themselves)
            case CONDUIT, KILN -> false;
        };
    }

    private static boolean nearHall(int x, int y, int z) {
        int[] h = ResearchPlan.PLAN.hall;
        return x >= h[0] - 2 && x <= h[3] + 2 && z >= h[2] - 2 && z <= h[5] + 2 && y <= h[4] + 1;
    }

    /** Cells whose valve is being turned: how far round their ring is lit (0-1). Not saved: a restart lets go. */
    private static final Map<Integer, Float> TURNING = new HashMap<>();
    private static Map<Long, ResearchPlan.Carving> byFace;

    /** The plan changed (a new layout): look its carvings up afresh. */
    static void forget() {
        byFace = null;
        TURNING.clear();
        FloorMains.forget();
    }

    private static long key(int x, int y, int z, int face) {
        return BlockPos.asLong(x, y, z) * 8 + face;
    }

    private static ResearchPlan.Carving at(BlockPos world, Direction face) {
        if (byFace == null) {
            Map<Long, ResearchPlan.Carving> m = new HashMap<>();
            for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings) m.put(key(c.x(), c.y(), c.z(), c.face()), c);
            byFace = m;
        }
        BlockPos o = ResearchFloor.ORIGIN;
        return byFace.get(key(world.getX() - o.getX(), world.getY() - o.getY(), world.getZ() - o.getZ(), face.get3DDataValue()));
    }

    /**
     * Cuts every carving the plan calls for that isn't there ({@code fresh}: after clearing whatever the House carved
     * here before, for a new plan).
     */
    static void carve(ServerLevel level, boolean fresh) {
        InscriptionData data = InscriptionData.get(level);
        if (fresh) for (InscriptionData.Face f : data.owned(Inscription.HOUSE)) {
            data.remove(f.pos(), f.face());
            InscriptionService.sync(level, f.pos(), f.face());
        }
        var book = RelicContent.runes();
        // Every conduit on the mains is the same groove, as a player's run is (cut once, carried on).
        TrapPlanner.Carving conduit = HouseArrays.plan(HouseArrays.Role.CONDUIT, book, Seeds.ofString("relicforge:house_mains"));
        for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings) {
            BlockPos p = ResearchFloor.ORIGIN.offset(c.x(), c.y(), c.z());
            Direction face = Direction.from3DDataValue(c.face());
            if (!level.isLoaded(p) || data.get(p, face) != null) continue;
            TrapPlanner.Carving cut = c.role() == HouseArrays.Role.CONDUIT ? conduit
                    : HouseArrays.plan(c.role(), book, Seeds.combine(Seeds.ofString("relicforge:house"), p.asLong() * 8 + c.face()));
            if (cut == null) continue;
            Inscription ins = new Inscription(Inscription.HOUSE, cut.awl());
            ins.strokes.addAll(cut.strokes());
            ins.charge = working(c) ? full(cut) : 0;
            ins.changed();
            data.put(p, face, ins);
            InscriptionService.sync(level, p, face);
        }
        for (ResearchPlan.CellWrit cw : ResearchPlan.PLAN.cellWrits) {
            BlockPos p = writAnchor(cw);
            if (!level.isLoaded(p) || data.get(p, Direction.UP) != null) continue;
            Inscription ins = new Inscription(Inscription.HOUSE, HouseArrays.plan(HouseArrays.Role.CIRCUIT, book, cw.cell()).awl());
            ins.writ = cellWrit(cw, p);
            ins.changed();
            data.put(p, Direction.UP, ins);
            InscriptionService.sync(level, p, Direction.UP);
        }
        // "A working lab" step 3: each production line's machine writ, along its catwalk.
        for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits) {
            BlockPos p = ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0());
            if (!level.isLoaded(p) || data.get(p, Direction.UP) != null) continue;
            int n = mw.works() >= 0 ? 11 + mw.works() : mw.line();   // (step 4's room machines after the lines)
            Inscription ins = new Inscription(Inscription.HOUSE, HouseArrays.plan(HouseArrays.Role.CIRCUIT, book, n).awl());
            ins.writ = writ(mw.x0(), mw.z0(), mw.x1(), mw.z1(), n * 3, HouseArrays.machine(mw.kind()), p);
            ins.changed();
            data.put(p, Direction.UP, ins);
            InscriptionService.sync(level, p, Direction.UP);
        }
    }

    /** A line's machine writ was lit or went dark (it started or stopped): clients redraw it. */
    static void machine(ServerLevel level, int line) {
        for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits) {
            if (mw.works() >= 0 || mw.line() != line) continue;
            BlockPos p = ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0());
            if (level.isLoaded(p)) InscriptionService.sync(level, p, Direction.UP);
        }
    }

    /** "A working lab" step 5: the anchor of the House writ (a machine's or a cell's) whose floor {@code pos} is in, or null. */
    @javax.annotation.Nullable
    public static BlockPos writAnchor(ServerLevel level, BlockPos pos) {
        if (!ResearchFloor.is(level)) return null;
        BlockPos l = pos.subtract(ResearchFloor.ORIGIN);
        if (l.getY() != ResearchPlan.FLOOR) return null;
        for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits)
            if (l.getX() >= mw.x0() && l.getX() <= mw.x1() && l.getZ() >= mw.z0() && l.getZ() <= mw.z1())
                return ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0());
        for (ResearchPlan.CellWrit cw : ResearchPlan.PLAN.cellWrits)
            if (l.getX() >= cw.x0() && l.getX() <= cw.x1() && l.getZ() >= cw.z0() && l.getZ() <= cw.z1()) return writAnchor(cw);
        return null;
    }

    static final String LEAF_SHIFT = "RelicforgeHouseLeafShift";

    /**
     * Step 5: {@code p} took a rubbing of the House writ at {@code anchor}. A writ cut in a grand work's glyphs (the lens
     * array's, a cell's ward) is written whole, lost words and all: once a shift, they come away with one of them on a Leaf.
     */
    public static void rubbed(net.minecraft.server.level.ServerPlayer p, BlockPos anchor) {
        ServerLevel level = p.serverLevel();
        com.jams.relicforge.core.rune.works.ModuleKind kind = null;
        for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits)
            if (ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0()).equals(anchor)) kind = HouseArrays.machine(mw.kind());
        for (ResearchPlan.CellWrit cw : ResearchPlan.PLAN.cellWrits)
            if (writAnchor(cw).equals(anchor)) kind = com.jams.relicforge.core.rune.works.ModuleKind.WARD;
        if (kind == null || !kind.grand()) return;
        int shift = Security.of(level).epoch + 1;
        if (p.getPersistentData().getInt(LEAF_SHIFT) == shift) return;
        var lost = com.jams.relicforge.core.rune.works.GrandWrits.lost(kind, level.getServer().overworld().getSeed(), RelicContent.writs());
        if (lost.isEmpty()) return;
        var l = lost.get(level.random.nextInt(lost.size()));
        p.getPersistentData().putInt(LEAF_SHIFT, shift);
        net.minecraft.world.item.ItemStack leaf = com.jams.relicforge.rune.WritLeaves.blank();
        var t = leaf.getOrCreateTag();
        t.putString("Kind", kind.id);
        t.putInt("Writ", l.writ());
        t.putInt("Chamber", l.chamber());
        t.putString("Word", l.word());
        if (!p.getInventory().add(leaf)) p.drop(leaf, false);
        level.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
    }

    /** Step 4: room machine {@code works}'s writ was lit or went dark. */
    static void works(ServerLevel level, int works) {
        for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits) {
            if (mw.works() != works) continue;
            BlockPos p = ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0());
            if (level.isLoaded(p)) InscriptionService.sync(level, p, Direction.UP);
        }
    }

    private static BlockPos writAnchor(ResearchPlan.CellWrit cw) {
        return ResearchFloor.ORIGIN.offset(cw.x0(), ResearchPlan.FLOOR, cw.z0());
    }

    /** A cell's writ: a glyph in every cell of the floor before it, its words turned on by the cell (so no two read alike). */
    static com.jams.relicforge.rune.Writ cellWrit(ResearchPlan.CellWrit cw, BlockPos anchor) {
        return writ(cw.x0(), cw.z0(), cw.x1(), cw.z1(), cw.cell() * 5, com.jams.relicforge.core.rune.works.ModuleKind.WARD, anchor);
    }

    /**
     * A House writ over the floor x0..x1, z0..z1 (plan coordinates) from {@code anchor}: a glyph in every lattice cell
     * of it, the House's words read in order from {@code start}, cut as the glyphs a {@code kind} module reads.
     */
    static com.jams.relicforge.rune.Writ writ(int x0, int z0, int x1, int z1, int start, com.jams.relicforge.core.rune.works.ModuleKind kind, BlockPos anchor) {
        var book = RelicContent.writs();
        var runes = RelicContent.runes();
        List<com.jams.relicforge.core.rune.works.WritStencil.Entry> words = new ArrayList<>();
        for (String w : HouseArrays.CELL_WORDS) {
            var e = com.jams.relicforge.core.rune.works.WritStencil.palette(List.of(w), kind,
                    com.jams.relicforge.core.rune.works.Glyph.GRAND, book, runes);
            if (!e.isEmpty()) words.add(e.get(0));
        }
        com.jams.relicforge.rune.Writ w = com.jams.relicforge.rune.Writ.lang(anchor, Direction.UP);
        if (words.isEmpty()) return w;
        BlockPos o = ResearchFloor.ORIGIN;
        java.util.TreeMap<Long, net.minecraft.core.BlockPos> spots = new java.util.TreeMap<>();
        List<long[]> cells = new ArrayList<>();
        for (int a = -16; a <= 16; a++) for (int b = -16; b <= 16; b++) {
            BlockPos at = w.pos(new com.jams.relicforge.core.rune.works.WritLattice.Spot(a, b));
            int x = at.getX() - o.getX(), z = at.getZ() - o.getZ();
            if (at.getY() != anchor.getY() || x < x0 || x > x1 || z < z0 || z > z1) continue;
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) cells.add(new long[] {2L * b + j, 2L * a + i});
        }
        // Reading order: row by row, along each row.
        cells.sort((x, y) -> x[0] != y[0] ? Long.compare(x[0], y[0]) : Long.compare(x[1], y[1]));
        int n = start;
        for (long[] c : cells) {
            w.cells.put(com.jams.relicforge.core.rune.works.WritGrid.key((int) c[1], (int) c[0]), words.get(n++ % words.size()).stroke());
        }
        return w;
    }

    /**
     * A cell writ as clients draw it (WritService.encodedLang's form): every glyph lit while the cell holds, the last
     * ones guttering as its valve turns (the turned share of the writ, from the end back), all dark once it's broken.
     */
    public static String encodedWrit(ServerLevel level, Inscription ins) {
        com.jams.relicforge.rune.Writ w = ins.writ;
        if (w == null || !w.lang || w.empty()) return "";
        ResearchPlan.CellWrit cw = null;
        for (ResearchPlan.CellWrit c : ResearchPlan.PLAN.cellWrits) if (writAnchor(c).equals(w.anchor)) cw = c;
        boolean broken = false;
        float lit = 0;
        com.jams.relicforge.core.rune.works.ModuleKind kind = com.jams.relicforge.core.rune.works.ModuleKind.WARD;
        if (cw == null && ResearchFloor.is(level)) for (ResearchPlan.MachineWrit mw : ResearchPlan.PLAN.machineWrits) {
            if (!ResearchFloor.ORIGIN.offset(mw.x0(), ResearchPlan.FLOOR, mw.z0()).equals(w.anchor)) continue;
            kind = HouseArrays.machine(mw.kind());
            broken = mw.works() >= 0 ? !FloorWorks.running(level, mw.works())
                    : !ProductionLines.running(level, mw.line());   // (a machine's writ goes dark while it stands)
        }
        if (cw != null && ResearchFloor.is(level)) {
            Containment d = Containment.of(level.getServer());
            broken = d.out == cw.cell() && d.broken;
            Float t = TURNING.get(cw.cell());
            lit = t == null ? 0 : t;
        }
        var book = RelicContent.writs();
        var runes = RelicContent.runes();
        int size = w.cells.size(), guttering = Math.round(lit * size), i = 0;
        List<String> out = new ArrayList<>();
        for (var e : w.cells.entrySet()) {
            long k = e.getKey();
            var g = book.glyph(e.getValue(), kind, runes);
            int mark = broken || g == null ? com.jams.relicforge.core.rune.works.Writs.DARK
                    : i >= size - guttering ? com.jams.relicforge.core.rune.works.Writs.GUTTER : com.jams.relicforge.core.rune.works.Writs.LIT;
            out.add(com.jams.relicforge.core.rune.works.WritScene.encode(com.jams.relicforge.core.rune.works.WritGrid.col(k),
                    com.jams.relicforge.core.rune.works.WritGrid.row(k), mark,
                    com.jams.relicforge.core.rune.works.WritPage.look(g, com.jams.relicforge.core.rune.works.Glyph.GRAND), e.getValue()));
            i++;
        }
        return "L#" + w.anchor.asLong() + "#" + w.side.get3DDataValue() + "#" + CALM + "#" + String.join("|", out) + "##";
    }

    /** What the House keeps a working carving charged to: a good many firings. */
    private static double full(TrapPlanner.Carving cut) {
        return com.jams.relicforge.core.rune.SlatePanel.MAX_CHARGE[cut.awl().rank()];
    }

    private static double full(Inscription ins) {
        return com.jams.relicforge.core.rune.SlatePanel.MAX_CHARGE[ins.awl.rank()];
    }

    /**
     * The House tends its arrays: working ones topped back up, a ring held at what its valve has left it (a turned
     * valve drains the ward; a broken cell's ring is spent).
     */
    static void upkeep(ServerLevel level) {
        InscriptionData data = InscriptionData.get(level);
        Containment d = Containment.of(level.getServer());
        for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings) {
            if (!working(c)) continue;
            BlockPos p = ResearchFloor.ORIGIN.offset(c.x(), c.y(), c.z());
            if (!level.isLoaded(p)) continue;
            Direction face = Direction.from3DDataValue(c.face());
            Inscription ins = data.get(p, face);
            if (ins == null || !ins.house()) continue;
            double want = full(ins);
            if (c.role() == HouseArrays.Role.RING) {
                Float lit = TURNING.get(c.cell());
                if (c.cell() >= 0 && d.out == c.cell() && d.broken) want = 0;
                else if (lit != null) want *= 1 - lit;
            }
            if (Math.abs(ins.charge - want) < 1e-6 || (c.role() != HouseArrays.Role.RING && ins.charge >= want)) continue;
            ins.charge = want;
            data.changed(ins);
            InscriptionService.sync(level, p, face);
        }
    }

    /**
     * A House array fired: a plate stepped on anywhere, or a watching band or lintel round the Security hall that saw
     * someone, rouses security on the one nearest it.
     */
    public static void fired(ServerLevel level, BlockPos pos, Direction face, List<net.minecraft.world.entity.LivingEntity> seen) {
        if (!ResearchFloor.is(level)) return;
        ResearchPlan.Carving c = at(pos, face);
        if (c == null || c.role() == HouseArrays.Role.CIRCUIT || c.role() == HouseArrays.Role.RING) return;
        net.minecraft.world.entity.player.Player culprit = null;
        double best = Double.MAX_VALUE;
        for (var e : seen) if (e instanceof net.minecraft.world.entity.player.Player pl && pl.distanceToSqr(pos.getCenter()) < best) {
            best = pl.distanceToSqr(pos.getCenter());
            culprit = pl;
        }
        if (culprit == null) culprit = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, false);
        if (culprit != null) Security.rouse(level, pos, culprit);
    }

    /** A House face's groove colour and fill (0-100), as the building's mood has it. */
    public static int[] look(ServerLevel level, BlockPos pos, Direction face) {
        ResearchPlan.Carving c = ResearchFloor.is(level) ? at(pos, face) : null;
        if (c == null) return new int[] {CALM, 100};
        boolean alarm = Security.of(level).lit;
        return switch (c.role()) {
            case PLATE -> new int[] {PLATE, 100};
            // The mains (FloorMains): Mana blue while their run carries any, dark grooves when it doesn't.
            case CONDUIT -> FloorMains.lit(c.cell()) ? new int[] {MAINS, 100} : new int[] {MAINS, 0};
            // A boiler's Kiln keystone (step 2): Mana blue while it burns, fire orange running hot, dark cold or cracked.
            case KILN -> switch (FloorMains.boilerLook(c.cell())) {
                case 1 -> new int[] {MAINS, 100};
                case 2 -> new int[] {HOT, 100};
                default -> new int[] {MAINS, 0};
            };
            case RING -> {
                Containment d = Containment.of(level.getServer());
                if (c.cell() >= 0 && d.out == c.cell() && d.broken) yield new int[] {CALM, 0};
                Float lit = TURNING.get(c.cell());
                yield new int[] {lit != null && ringIndex(c) < lit * ringSize(c) ? ACTIVE : CALM, lit == null ? 100 : Math.round(100 * (1 - lit))};
            }
            // The building's shift (step 4): every lamp but the rings burns amber while the wings are moving.
            default -> ResearchFloor.refiling(level) ? new int[] {ACTIVE, 100} : new int[] {alarm || ResearchPlan.PLAN.at(c.x(), c.y(), c.z()) == ResearchPlan.Kind.RUNE_RED ? ALARM : CALM, 100};
        };
    }

    /** The order a ring lights in as its valve turns: along the top from one end, then down both sides together. */
    private static int ringIndex(ResearchPlan.Carving c) {
        ResearchPlan.Cell cell = ResearchPlan.PLAN.cells.get(c.cell());
        if (c.y() == cell.top() + 1) return c.z() - (cell.z0() - 1);
        return (cell.z1() - cell.z0() + 3) + (cell.top() - c.y()) * 2;
    }

    private static int ringSize(ResearchPlan.Carving c) {
        ResearchPlan.Cell cell = ResearchPlan.PLAN.cells.get(c.cell());
        return (cell.z1() - cell.z0() + 3) + (cell.top() - ResearchPlan.FLOOR) * 2;
    }

    /** Security roused or calm again: every circuit and band shows it. */
    static void alarm(ServerLevel level) {
        resync(level, c -> c.role() != HouseArrays.Role.RING && c.role() != HouseArrays.Role.PLATE && c.role() != HouseArrays.Role.CONDUIT);
    }

    /** Boiler {@code b} lit, went hot, cracked or went cold: its keystone shows it. */
    static void boiler(ServerLevel level, int b) {
        resync(level, c -> c.role() == HouseArrays.Role.KILN && c.cell() == b);
    }

    /** A run of the mains (a branch 0-7, or the trunk) came on or went dark: its conduits show it. */
    static void mains(ServerLevel level, int segment) {
        resync(level, c -> c.role() == HouseArrays.Role.CONDUIT && c.cell() == segment);
    }

    /** A cell's valve is being turned this far round (0 to let go), or the cell broke or was mended: its ring shows it. */
    static void ring(ServerLevel level, int cell, float lit) {
        if (lit <= 0) TURNING.remove(cell);
        else TURNING.put(cell, lit);
        resync(level, c -> c.role() == HouseArrays.Role.RING && c.cell() == cell);
        for (ResearchPlan.CellWrit cw : ResearchPlan.PLAN.cellWrits) {
            BlockPos p = writAnchor(cw);
            if (cw.cell() == cell && level.isLoaded(p)) InscriptionService.sync(level, p, Direction.UP);
        }
        upkeep(level);
    }

    private static void resync(ServerLevel level, java.util.function.Predicate<ResearchPlan.Carving> which) {
        List<ResearchPlan.Carving> list = new ArrayList<>();
        for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings) if (which.test(c)) list.add(c);
        for (ResearchPlan.Carving c : list) {
            BlockPos p = ResearchFloor.ORIGIN.offset(c.x(), c.y(), c.z());
            if (level.isLoaded(p)) InscriptionService.sync(level, p, Direction.from3DDataValue(c.face()));
        }
    }
}
