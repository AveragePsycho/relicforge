package com.jams.relicforge.workshop;

import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.block.forge.CastingTableBlockEntity;
import com.jams.relicforge.block.forge.KilnPartBlock;
import com.jams.relicforge.core.workshop.PourRun;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * rf770 (liquids step 2, L10 B): the kiln's drains and faucets, and where the metal runs from them ({@link PourRun}). A
 * Kiln Drain counts when it touches the kiln's hollow; a Faucet counts when it hangs on such a drain's face, pointing away.
 */
public final class Drains {
    private Drains() {}

    /** The faucets on the kiln at {@code hearth}'s drains. */
    public static List<BlockPos> faucets(Level level, BlockPos hearth) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos drain : drains(level, hearth)) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos f = drain.relative(d);
                BlockState s = level.getBlockState(f);
                if (s.is(ModBlocks.FAUCET.get()) && s.getValue(HorizontalDirectionalBlock.FACING) == d) out.add(f.immutable());
            }
        }
        return out;
    }

    /** The drains in the wall of the kiln at {@code hearth}. */
    public static List<BlockPos> drains(Level level, BlockPos hearth) {
        return inWall(level, hearth, ModBlocks.KILN_DRAIN.get());
    }

    /** rf771: the Kiln Tanks in its wall. */
    public static List<BlockPos> tanks(Level level, BlockPos hearth) {
        return inWall(level, hearth, ModBlocks.KILN_TANK.get());
    }

    /** The blocks of {@code block} touching the hollow of the kiln at {@code hearth}, in a fixed order. */
    public static List<BlockPos> inWall(Level level, BlockPos hearth, net.minecraft.world.level.block.Block block) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos c : Stations.hollow(level, hearth)) {
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (level.getBlockState(n).is(block)) out.add(n.immutable());
            }
        }
        List<BlockPos> list = new ArrayList<>(out);
        list.sort((a, b) -> Long.compare(a.asLong(), b.asLong()));
        return list;
    }

    /** The Casting Forge whose kiln wall {@code drain} (a drain or a tank) stands in, nearest first; null if none. */
    @Nullable
    public static BlockPos hearthOf(Level level, BlockPos drain) {
        int r = Workshop.RADIUS;
        List<BlockPos> hearths = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(drain.offset(-r, -r, -r), drain.offset(r, r, r))) {
            if (level.getBlockState(p).getBlock() instanceof RelicForgeBlock) hearths.add(p.immutable());
        }
        hearths.sort((a, b) -> Double.compare(a.distSqr(drain), b.distSqr(drain)));
        net.minecraft.world.level.block.Block part = level.getBlockState(drain).getBlock();
        for (BlockPos h : hearths) if (inWall(level, h, part).contains(drain)) return h;
        return null;
    }

    /** Where the kiln at {@code hearth} pours: the tables its faucets feed and the cells the metal runs through. */
    public static PourRun.Result run(Level level, BlockPos hearth) {
        List<PourRun.P> faucets = new ArrayList<>();
        for (BlockPos f : faucets(level, hearth)) faucets.add(p(f));
        return PourRun.from(faucets, p -> cell(level, new BlockPos(p.x(), p.y(), p.z())));
    }

    /** Where one faucet's metal runs. */
    public static PourRun.Result runFrom(Level level, BlockPos faucet) {
        return PourRun.from(List.of(p(faucet)), p -> cell(level, new BlockPos(p.x(), p.y(), p.z())));
    }

    /** The kiln that pours into {@code table}, nearest first; null if none does. */
    @Nullable
    public static BlockPos feeding(Level level, BlockPos table) {
        int r = Workshop.RADIUS * 2;
        List<BlockPos> hearths = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(table.offset(-r, -r, -r), table.offset(r, r, r))) {
            if (level.getBlockState(p).getBlock() instanceof RelicForgeBlock) hearths.add(p.immutable());
        }
        hearths.sort((a, b) -> Double.compare(a.distSqr(table), b.distSqr(table)));
        PourRun.P t = p(table);
        for (BlockPos h : hearths) if (run(level, h).tables().contains(t)) return h;
        return null;
    }

    public static List<BlockPos> positions(List<PourRun.P> ps) {
        List<BlockPos> out = new ArrayList<>(ps.size());
        for (PourRun.P p : ps) out.add(new BlockPos(p.x(), p.y(), p.z()));
        return out;
    }

    static PourRun.P p(BlockPos b) {
        return new PourRun.P(b.getX(), b.getY(), b.getZ());
    }

    private static PourRun.Cell cell(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.is(ModBlocks.POUR_CHANNEL.get())) return PourRun.Cell.CHANNEL;
        if (s.getBlock() instanceof KilnPartBlock k) {
            return switch (k.role()) {
                case FAUCET -> PourRun.Cell.FAUCET;
                case SPOUT -> PourRun.Cell.SPOUT;
                case BASIN -> PourRun.Cell.TABLE; // rf772: a Casting Basin is fed as a table is
                default -> PourRun.Cell.OTHER;
            };
        }
        return level.getBlockEntity(pos) instanceof CastingTableBlockEntity ? PourRun.Cell.TABLE : PourRun.Cell.OTHER;
    }
}
