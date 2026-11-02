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

    static final int CALM = 0x5EC8FF, ALARM = 0xFF4A3A, ACTIVE = 0xFFD27A, PLATE = 0xFFB040;

    /**
     * Jams 2026-11-02 ("Working House arrays"): which carvings are charged and run. Plates, circuits and rings
     * everywhere; the watching bands and lintels only round the Security hall (elsewhere they're cut and lit but asleep,
     * or the whole floor would be one long alarm).
     */
    static boolean working(ResearchPlan.Carving c) {
        return switch (c.role()) {
            case PLATE, CIRCUIT, RING -> true;
            case BAND, LINTEL -> nearHall(c.x(), c.y(), c.z());
        };
    }

    private static boolean nearHall(int x, int y, int z) {
        int[] h = ResearchPlan.PLAN.hall;
        return x >= h[0] - 2 && x <= h[3] + 2 && z >= h[2] - 2 && z <= h[5] + 2 && y <= h[4] + 1;
    }

    /** Cells whose valve is being turned: how far round their ring is lit (0-1). Not saved: a restart lets go. */
    private static final Map<Integer, Float> TURNING = new HashMap<>();
    private static Map<Long, ResearchPlan.Carving> byFace;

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
        for (ResearchPlan.Carving c : ResearchPlan.PLAN.carvings) {
            BlockPos p = ResearchFloor.ORIGIN.offset(c.x(), c.y(), c.z());
            Direction face = Direction.from3DDataValue(c.face());
            if (!level.isLoaded(p) || data.get(p, face) != null) continue;
            TrapPlanner.Carving cut = HouseArrays.plan(c.role(), book, Seeds.combine(Seeds.ofString("relicforge:house"), p.asLong() * 8 + c.face()));
            if (cut == null) continue;
            Inscription ins = new Inscription(Inscription.HOUSE, cut.awl());
            ins.strokes.addAll(cut.strokes());
            ins.charge = working(c) ? full(cut) : 0;
            ins.changed();
            data.put(p, face, ins);
            InscriptionService.sync(level, p, face);
        }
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
            case RING -> {
                Containment d = Containment.of(level.getServer());
                if (c.cell() >= 0 && d.out == c.cell() && d.broken) yield new int[] {CALM, 0};
                Float lit = TURNING.get(c.cell());
                yield new int[] {lit != null && ringIndex(c) < lit * ringSize(c) ? ACTIVE : CALM, lit == null ? 100 : Math.round(100 * (1 - lit))};
            }
            default -> new int[] {alarm || ResearchPlan.PLAN.at(c.x(), c.y(), c.z()) == ResearchPlan.Kind.RUNE_RED ? ALARM : CALM, 100};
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
        resync(level, c -> c.role() != HouseArrays.Role.RING && c.role() != HouseArrays.Role.PLATE);
    }

    /** A cell's valve is being turned this far round (0 to let go), or the cell broke or was mended: its ring shows it. */
    static void ring(ServerLevel level, int cell, float lit) {
        if (lit <= 0) TURNING.remove(cell);
        else TURNING.put(cell, lit);
        resync(level, c -> c.role() == HouseArrays.Role.RING && c.cell() == cell);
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
