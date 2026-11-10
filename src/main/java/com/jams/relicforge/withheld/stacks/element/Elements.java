package com.jams.relicforge.withheld.stacks.element;

import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.withheld.stacks.HouseWing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The rooms every wing's kit has (rf797), set going once they're built: the lamp room ({@code puzzle_lamps*}: its ring
 * dealt a fresh start, its ways on barred) and the watch room ({@code puzzle_watch*}: barred till the watch is down).
 * The false-tile crossing and the dart gallery need nothing: they're only hard to walk through.
 */
public final class Elements {
    private Elements() {}

    public static void dress(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, BlockPos origin, BlockState shutter) {
        String id = room.room().id();
        String name = id.substring(id.lastIndexOf('/') + 1);
        if (name.startsWith("puzzle_lamps")) {
            HouseWing.bar(level, plan, room, origin, shutter);
            deal(level, room, origin, new Random(plan.seed() * 53 + room.index()));
        } else if (name.startsWith("puzzle_watch")) {
            HouseWing.bar(level, plan, room, origin, shutter);
        } else if (name.startsWith("puzzle_tiles")) {
            lay(level, room, origin, new Random(plan.seed() * 59 + room.index()));
        }
    }

    /**
     * A fresh true path across a tiled floor: every tile of the crossing (true or false, all on one level) made false,
     * then a wandering line of true ones laid from one end of its long side to the other.
     */
    static void lay(ServerLevel level, DungeonPlan.Placed room, BlockPos origin, Random rng) {
        BlockPos c = origin.offset(room.x(), room.y(), room.z());
        java.util.Set<BlockPos> crossing = new java.util.HashSet<>();
        int y = Integer.MIN_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c, c.offset(room.sx() - 1, room.sy() - 1, room.sz() - 1)))
            if (level.getBlockState(p).getBlock() instanceof FalseTileBlock) {
                crossing.add(p.immutable());
                y = p.getY();
            }
        if (crossing.isEmpty()) return;
        // True tiles in among the false ones belong to the crossing too (the last path); the ledges' don't.
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : crossing) {
            x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX()); z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
        }
        BlockState tile = com.jams.relicforge.registry.ModBlocks.HOUSE_TILE.get().defaultBlockState();
        BlockState no = com.jams.relicforge.registry.ModBlocks.FALSE_TILE.get().defaultBlockState();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            BlockPos p = new BlockPos(x, y, z);
            if (level.getBlockState(p).is(tile.getBlock())) level.setBlock(p, no, Block.UPDATE_CLIENTS);
        }
        boolean alongZ = z1 - z0 >= x1 - x0;
        int lo = alongZ ? x0 : z0, hi = alongZ ? x1 : z1, from = alongZ ? z0 : x0, to = alongZ ? z1 : x1;
        int across = (lo + hi) / 2;
        for (int a = from; a <= to; a++) {
            int next = Math.max(lo, Math.min(hi, across + rng.nextInt(3) - 1));
            for (int b : new int[] {across, next}) {
                BlockPos p = alongZ ? new BlockPos(b, y, a) : new BlockPos(a, y, b);
                if (level.getBlockState(p).getBlock() instanceof FalseTileBlock) level.setBlock(p, tile, Block.UPDATE_CLIENTS);
            }
            across = next;
        }
    }

    /** A fresh start for a lamp ring: each lamp lit or not, never all of them. */
    static void deal(ServerLevel level, DungeonPlan.Placed room, BlockPos origin, Random rng) {
        BlockPos c = origin.offset(room.x(), room.y(), room.z());
        List<BlockPos> lamps = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c, c.offset(room.sx() - 1, room.sy() - 1, room.sz() - 1)))
            if (level.getBlockState(p).getBlock() instanceof HouseLampBlock) lamps.add(p.immutable());
        if (lamps.isEmpty()) return;
        int dark = rng.nextInt(lamps.size());
        for (int i = 0; i < lamps.size(); i++)
            level.setBlock(lamps.get(i), level.getBlockState(lamps.get(i)).setValue(HouseLampBlock.LIT, i != dark && rng.nextBoolean()), Block.UPDATE_ALL);
    }
}
