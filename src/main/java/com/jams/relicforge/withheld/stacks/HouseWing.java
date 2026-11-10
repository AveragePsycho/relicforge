package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A wing in the Stacks built the usual way (Vault dungeons step 6): its palette for drawn rooms, the puzzle rooms (by
 * file name) whose ways on its shutter bars until their puzzle is done, and its Vault's own guardian, woken in the
 * arena instead of the Vault (everything it keeps about where its room was moved along with it).
 */
public class HouseWing implements Stacks.Wing {
    private final Supplier<WingBuilder.Palette> palette;
    private final Set<String> shut;
    private final Supplier<? extends Block> shutter;

    /** {@code palette} is asked for only once blocks are registered (wings register at start-up). */
    public HouseWing(Supplier<WingBuilder.Palette> palette, Set<String> shut, Supplier<? extends Block> shutter) {
        this.palette = palette;
        this.shut = shut;
        this.shutter = shutter;
    }

    @Override
    public WingBuilder.Palette palette() {
        return palette.get();
    }

    @Override
    public void dress(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, BlockPos origin, int growth) {
        String id = room.room().id();
        String name = id.substring(id.lastIndexOf('/') + 1);
        if (shut.contains(name)) bar(level, plan, room, origin, shutter.get().defaultBlockState());
        dressed(level, plan, room, name, origin, growth);
    }

    @Override
    public BlockState shutter() {
        return shutter.get().defaultBlockState();
    }

    /** A wing's own touches to a room once it's built (its puzzle's start); by default none. */
    protected void dressed(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, String name, BlockPos origin, int growth) {}

    /** Drops {@code with} across every way on out of {@code room}. */
    public static void bar(ServerLevel level, DungeonPlan plan, DungeonPlan.Placed room, BlockPos origin, BlockState with) {
        for (int socket : plan.onward(room.index())) {
            int[] c = room.cell(socket);
            var s = room.room().sockets().get(socket);
            for (BlockPos p : WingBuilder.opening(origin.offset(c[0], c[1], c[2]), room.facing(socket), s.width(), s.height()))
                level.setBlock(p, with, Block.UPDATE_ALL);
        }
    }

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos at, Suite s) {
        Vaults.Builder b = Vaults.builder(s);
        Entity g = b == null ? null : b.guardian(level, at, s);
        if (g == null) return null;
        moveTo(g, at);
        return g;
    }

    /**
     * Moves a guardian its Vault set down by its own door to stand at {@code at}, and everything it keeps about its room
     * (positions near where it stood) the same way, so its moves play out round the arena.
     */
    public static void moveTo(Entity g, BlockPos at) {
        BlockPos was = g.blockPosition();
        int dx = at.getX() - was.getX(), dy = at.getY() - was.getY(), dz = at.getZ() - was.getZ();
        g.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        CompoundTag data = g.getPersistentData();
        for (String k : java.util.List.copyOf(data.getAllKeys())) {
            if (data.getTagType(k) != Tag.TAG_LONG) continue;
            BlockPos p = BlockPos.of(data.getLong(k));
            if (p.distManhattan(at) <= 96) data.putLong(k, p.offset(dx, dy, dz).asLong());
        }
        if (g instanceof Mob m && m.hasRestriction()) m.restrictTo(m.getRestrictCenter().offset(dx, dy, dz), (int) m.getRestrictRadius());
    }
}
