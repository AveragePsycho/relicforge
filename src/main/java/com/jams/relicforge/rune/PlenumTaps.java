package com.jams.relicforge.rune;

import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.plenum.Pressure;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Ley;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.plenum.MainsData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The Plenum Tap (Nether expansion step 1; design 3.2): a ring of frame round a hatch on a Main's roof, drawing Mana off
 * the Main's pressure, which every Tap on that Main shares (plenum.MainsData). A Tap's flow follows the pressure, so one
 * Tap keeps a Main high and several split about the same between them. Also the Nether's other two Mana rules: conduits
 * carry Mana eight times as far there (the Mana road), and a Ley Wellspring near a Main is on a line, twice as strong.
 * Nether/End step 8 (design 4b.3): a Nether Star framed on its hatch is the core of a full-size Tap, drawing
 * {@link #STAR_DRAW} times as much.
 */
final class PlenumTaps {
    private PlenumTaps() {}

    /** In the Nether a conduit network counts this many faces as one, for what it loses. */
    static final int ROAD = 8;
    /** How near a Main a Wellspring's shaft counts as on a line. */
    static final int WELL_REACH = 20;
    /** A Tap cored with a Nether Star draws this many times as much. */
    static final double STAR_DRAW = 2;

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        Cell hatch = Shapes.tapHatch(m.shape);
        if (hatch == null) return;
        BlockPos at = WorksTerrain.pos(hatch);
        Mains.Edge edge = c.level.dimension() == Level.NETHER && ServerConfig.plenumMains()
                ? Mains.edgeAt(c.level.getSeed(), at.getX(), at.getY(), at.getZ()) : null;
        if (edge == null) {
            m.status = "works.relicforge.status.tap_no_main";
            return;
        }
        MainsData data = MainsData.of(c.level);
        long seed = c.level.getSeed();
        double before = n.ins.charge, room = WorksRuntime.cap(n.ins) - before;
        double flow = Pressure.tapFlow(data.pressure(seed, edge.id(), c.now)) * (cored(c.level, at) ? STAR_DRAW : 1);
        double want = Math.min(room, flow * WorksRules.CYCLE_TICKS / 20.0);
        double got = data.draw(seed, edge.id(), c.now, want);
        if (got > 0) {
            n.ins.charge = before + got;
            WorksRuntime.syncCharge(c, n, before);
            firstDraw(c.level, at);
        }
        m.status = got > 0.01 ? "works.relicforge.status.tap_drawing"
                : room <= 0.01 ? "works.relicforge.status.tap_full" : "works.relicforge.status.tap_slack";
    }

    /** Whether a Nether Star is framed on its hatch (on top, or on any face of it). */
    static boolean cored(net.minecraft.server.level.ServerLevel level, BlockPos hatch) {
        for (net.minecraft.world.entity.decoration.ItemFrame f : level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class,
                new net.minecraft.world.phys.AABB(hatch).inflate(1))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(hatch) && f.getItem().is(net.minecraft.world.item.Items.NETHER_STAR)) return true;
        }
        return false;
    }

    /** How near a drawing Tap someone counts as drawing on the Main, for the mid-game spine's PLENUM step. */
    static final int DRAWS_NEAR = 32;

    /** A Tap draws: whoever is by it (and hasn't yet) has drawn on a Main (spine step PLENUM; step 3). */
    private static void firstDraw(ServerLevel level, BlockPos at) {
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.blockPosition().closerThan(at, DRAWS_NEAR)) com.jams.relicforge.interstice.NetherEndDeeds.award(p, "plenum/tap");
            if (p.isSpectator() || !p.blockPosition().closerThan(at, DRAWS_NEAR)
                    || com.jams.relicforge.blight.spine.Spine.has(p, com.jams.relicforge.core.blight.spine.Step.PLENUM)) continue;
            com.jams.relicforge.blight.spine.Spine.reach(com.jams.relicforge.blight.spine.Spine.present(p, p.position()),
                    com.jams.relicforge.core.blight.spine.Step.PLENUM);
        }
    }

    /** The faces a network of {@code size} counts as, for its losses: fewer on the Mana road. */
    static int conduits(ServerLevel level, int size) {
        return level.dimension() == Level.NETHER && ServerConfig.plenumMains() ? (size + ROAD - 1) / ROAD : size;
    }

    /** A Wellspring's ley in the Nether: near a Main it's on a line, twice as strong as the ley there. */
    static Ley.Spot nether(ServerLevel level, double x, double z, Ley.Spot ley) {
        if (level.dimension() != Level.NETHER || !ServerConfig.plenumMains()) return ley;
        if (Mains.nearestRoof(level.getSeed(), (int) Math.floor(x), (int) Math.floor(z), WELL_REACH) == null) return ley;
        return new Ley.Spot(0, ley.family(), ley.strength() * 2, ley.convergence(), ley.dirX(), ley.dirZ());
    }
}
