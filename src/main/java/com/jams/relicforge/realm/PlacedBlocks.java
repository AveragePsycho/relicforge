package com.jams.relicforge.realm;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.realm.PlacedIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The blocks players placed, per dimension (rf67, {@link PlacedIndex}): a placement by a player marks
 * the spot, and breaking it (or an explosion taking it) clears the mark. A fold's regrowth skips
 * marked spots, so the world grows back what nature put there and never a copy of someone's build.
 * Saved with each dimension.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class PlacedBlocks extends SavedData {
    private static final String NAME = "relicforge_placed";

    private final PlacedIndex index = new PlacedIndex();

    public static PlacedBlocks get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(PlacedBlocks::load, PlacedBlocks::new, NAME);
    }

    public boolean placed(BlockPos pos) {
        return index.contains(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether players built anything in the columns x0..x1, z0..z1 (inclusive). */
    public boolean anyIn(int x0, int z0, int x1, int z1) {
        return index.anyIn(x0, z0, x1, z1);
    }

    public void mark(BlockPos pos) {
        if (index.add(pos.getX(), pos.getY(), pos.getZ())) setDirty();
    }

    public void unmark(BlockPos pos) {
        if (index.remove(pos.getX(), pos.getY(), pos.getZ())) setDirty();
    }

    // --- events ----------------------------------------------------------------------------------

    /** Covers multi-block placements too (beds, doors): their event is a subclass and lists every part. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Player) || !(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = get(level);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot s : multi.getReplacedBlockSnapshots()) data.mark(s.getPos());
        } else {
            data.mark(event.getPos());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) get(level).unmark(event.getPos());
    }

    @SubscribeEvent
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PlacedBlocks data = get(level);
        for (BlockPos p : event.getAffectedBlocks()) data.unmark(p);
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag chunks = new ListTag();
        for (long[] packed : index.export().values()) chunks.add(new LongArrayTag(packed));
        tag.put("Chunks", chunks);
        return tag;
    }

    public static PlacedBlocks load(CompoundTag tag) {
        PlacedBlocks d = new PlacedBlocks();
        ListTag chunks = tag.getList("Chunks", Tag.TAG_LONG_ARRAY);
        for (int i = 0; i < chunks.size(); i++) {
            if (chunks.get(i) instanceof LongArrayTag arr) d.index.load(arr.getAsLongArray());
        }
        return d;
    }
}
