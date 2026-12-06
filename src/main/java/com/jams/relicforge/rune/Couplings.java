package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.coupling.CouplingBlock;
import com.jams.relicforge.block.coupling.CouplingBlockEntity;
import com.jams.relicforge.core.rune.works.Works;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Couplings (Create integration, Jams 2026-12-06, design doc C10 A): where a Create funnel, pipe or pump is set against
 * a Runeworks Intake or Outflow on frame stone, the stone is swapped by itself for a {@link CouplingBlock} that holds
 * it, so the Create part has something to reach. The port then works through the Coupling's buffer as if it were the
 * container in front. When the Create part or the carving goes, the face uncouples; with no face left the stone comes
 * back. Players never place or hold one.
 */
public final class Couplings {
    private Couplings() {}

    /** What a port couples to: Create's funnels, pipes, pumps and valves (empty without Create). */
    public static final TagKey<Block> COUPLES_TO = TagKey.create(Registries.BLOCK, RelicForge.id("couples_to"));

    /** Each cycle: couples every Intake and Outflow that has a Create part in front of it. */
    static void tend(ServerLevel level, List<WorksRuntime.Node> intakes, List<WorksRuntime.Node> outflows) {
        for (WorksRuntime.Node n : intakes) couple(level, n.pos, n.dir, true);
        for (WorksRuntime.Node n : outflows) couple(level, n.pos, n.dir, false);
    }

    private static void couple(ServerLevel level, BlockPos pos, Direction dir, boolean intake) {
        BlockPos front = pos.relative(dir);
        if (!level.isLoaded(front) || !level.getBlockState(front).is(COUPLES_TO)) return;
        BlockState here = level.getBlockState(pos);
        if (here.getBlock() instanceof CouplingBlock) {
            if (level.getBlockEntity(pos) instanceof CouplingBlockEntity c) c.couple(dir, intake);
            return;
        }
        // Only plain frame stone: a port carved on a chest, tank or station already has what Create needs.
        if (here.hasBlockEntity() || WorksTerrain.tierOf(here) < 0) return;
        // Set without a break or place event, so the carvings on this block stay where they are.
        level.setBlock(pos, ModBlocks.COUPLING.get().defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof CouplingBlockEntity c) c.setup(here, dir, intake);
        else level.setBlock(pos, here, Block.UPDATE_ALL);
    }

    /** Now and then from the Coupling itself: uncouples faces that lost their port or their Create part. */
    public static void check(ServerLevel level, BlockPos pos, CouplingBlockEntity c) {
        InscriptionData data = InscriptionData.get(level);
        for (Direction d : List.copyOf(c.faces().keySet())) {
            CouplingBlockEntity.Face f = c.face(d);
            BlockPos front = pos.relative(d);
            if (f == null || !level.isLoaded(front)) continue;
            Inscription ins = data.get(pos, d);
            Works.Role want = f.intake ? Works.Role.INTAKE : Works.Role.OUTFLOW;
            if (ins == null || ins.worksRole() != want || !level.getBlockState(front).is(COUPLES_TO)) c.uncouple(d);
        }
        if (c.faces().isEmpty()) level.setBlock(pos, c.held(), Block.UPDATE_ALL);
    }
}
