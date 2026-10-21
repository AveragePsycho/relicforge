package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.kinesis.KinesisRules;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blocks a kinesis mass borrowed out of the world (rf99, {@link KinesisRules}), per dimension: where each
 * was, what it was, and when it goes back. While its mass is held a block's return keeps being put off;
 * once the mass is spent (or lost: a crash, a logout) it comes due and the block knits back into its
 * place, but only into air or loose liquid, so it never overwrites anything built there since. Saved
 * with each dimension, so nothing borrowed is ever lost to a restart.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BorrowedBlocks extends SavedData {
    private static final String NAME = "relicforge_borrowed";
    private static final int CHECK_EVERY = 5;

    private record Entry(BlockState state, long due) {}

    private final Map<Long, Entry> entries = new HashMap<>();

    public static BorrowedBlocks get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(BorrowedBlocks::load, BorrowedBlocks::new, NAME);
    }

    public boolean borrowed(BlockPos pos) {
        return entries.containsKey(pos.asLong());
    }

    /** Takes the block at {@code pos} out of the world, to come back at {@code due}. */
    public void borrow(ServerLevel level, BlockPos pos, BlockState state, long due) {
        entries.put(pos.asLong(), new Entry(state, due));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        setDirty();
    }

    /** Puts off (or brings forward) the return of the blocks at {@code positions}. */
    public void due(Collection<Long> positions, long due) {
        for (long p : positions) {
            Entry e = entries.get(p);
            if (e != null && e.due != due) entries.put(p, new Entry(e.state, due));
        }
        setDirty();
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % CHECK_EVERY != 0) return;
        BorrowedBlocks data = get(level);
        if (data.entries.isEmpty()) return;
        List<Long> back = new ArrayList<>();
        // A snapshot: putting a block back updates its neighbours, and a power woken by that could borrow again.
        for (Map.Entry<Long, Entry> e : List.copyOf(data.entries.entrySet())) {
            if (e.getValue().due > now) continue;
            BlockPos pos = BlockPos.of(e.getKey());
            if (!level.isLoaded(pos)) continue; // it goes back when its chunk is next loaded
            back.add(e.getKey());
            BlockState here = level.getBlockState(pos);
            boolean free = here.isAir() || (here.getFluidState().isEmpty() ? here.canBeReplaced() : !here.getFluidState().isSource()
                    || here.getFluidState().getType().isSame(e.getValue().state.getFluidState().getType()));
            if (!free) continue; // something was built there since: the borrowed block is gone
            level.setBlock(pos, e.getValue().state, Block.UPDATE_ALL);
            Visuals.kinesisReturn(level, pos, e.getValue().state);
        }
        for (long p : back) data.entries.remove(p);
        if (!back.isEmpty()) data.setDirty();
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<Long, Entry> e : entries.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putLong("Pos", e.getKey());
            t.put("State", NbtUtils.writeBlockState(e.getValue().state));
            t.putLong("Due", e.getValue().due);
            list.add(t);
        }
        tag.put("Borrowed", list);
        return tag;
    }

    public static BorrowedBlocks load(CompoundTag tag) {
        BorrowedBlocks d = new BorrowedBlocks();
        ListTag list = tag.getList("Borrowed", Tag.TAG_COMPOUND);
        var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            // Held blocks were only ever put off by HOLD_GRACE, so whatever was mid-hold comes back soon after loading.
            d.entries.put(t.getLong("Pos"), new Entry(NbtUtils.readBlockState(blocks, t.getCompound("State")), t.getLong("Due")));
        }
        return d;
    }
}
