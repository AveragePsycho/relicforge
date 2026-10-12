package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blocks a power put into the world for a while ({@code set_block}, rf204), per dimension: what is there
 * now, what was there before, and when it goes back. A lent block is never a way to get blocks: broken,
 * blown up or knocked loose it drops nothing and what was there before comes straight back, and pistons
 * won't move it. When its time is up it cracks, crumbles and gives the spot back, unless something else
 * has been put there since. Saved with each dimension, so a restart never strands one.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LentBlocks extends SavedData {
    private static final String NAME = "relicforge_lent";
    private static final int CHECK_EVERY = 5;

    /** {@code quiet}: no cracks and no crumble (a Department Head's room, rf279: lights put out, walls slid up). */
    private record Entry(BlockState was, BlockState lent, long due, boolean quiet) {}

    private final Map<Long, Entry> entries = new HashMap<>();

    public static LentBlocks get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LentBlocks::load, LentBlocks::new, NAME);
    }

    public boolean lent(BlockPos pos) {
        return entries.containsKey(pos.asLong());
    }

    /**
     * Puts {@code state} at {@code pos} until {@code due}. A spot already lent keeps what was there first,
     * so overlapping powers still give back the real ground.
     */
    public void lend(ServerLevel level, BlockPos pos, BlockState state, long due) {
        lend(level, pos, state, due, false);
    }

    /** As {@link #lend}, but it neither cracks while lent nor crumbles going back: the room just changes. */
    public void lendQuietly(ServerLevel level, BlockPos pos, BlockState state, long due) {
        lend(level, pos, state, due, true);
    }

    private void lend(ServerLevel level, BlockPos pos, BlockState state, long due, boolean quiet) {
        Entry old = entries.get(pos.asLong());
        BlockState was = old != null ? old.was : level.getBlockState(pos);
        entries.put(pos.asLong(), new Entry(was, state, due, quiet));
        level.setBlock(pos, state, Block.UPDATE_ALL);
        int left = (int) Math.min(Integer.MAX_VALUE, due - level.getGameTime());
        if (!quiet) TerrainSpikes.crack(level, pos, state, left);
        setDirty();
    }

    /**
     * Gives a spot back early, quietly, if it still holds just what was lent there (rf282: a Department Head's room put
     * back when it dies); whether it did. A spot something else has taken since is only forgotten.
     */
    public boolean giveBackNow(ServerLevel level, BlockPos pos) {
        Entry e = entries.get(pos.asLong());
        if (e == null || !level.isLoaded(pos)) return false;
        if (asLent(level.getBlockState(pos), e.lent)) {
            giveBack(level, pos, e, false);
            return true;
        }
        entries.remove(pos.asLong());
        setDirty();
        return false;
    }

    /**
     * Whether {@code now} is still what a quiet lend put there: exactly it, or (rf285) a Mall fitting turned another way
     * (a mannequin turns by itself; lent ones are told not to, but one that did must still go back, never stay).
     */
    private static boolean asLent(BlockState now, BlockState lent) {
        if (now == lent) return true;
        var facing = com.jams.relicforge.backrooms.BackroomsFurnitureBlock.FACING;
        return lent.getBlock() instanceof com.jams.relicforge.backrooms.MallFixtureBlock && now.is(lent.getBlock())
                && now.hasProperty(facing) && lent.hasProperty(facing) && now.setValue(facing, lent.getValue(facing)) == lent;
    }

    /** Gives a lent spot back now (with its crumble), whatever stands there. */
    private void giveBack(ServerLevel level, BlockPos pos, Entry e, boolean crumble) {
        entries.remove(pos.asLong());
        setDirty();
        level.destroyBlockProgress(TerrainSpikes.breakerId(pos), pos, -1);
        // A conjured block crumbles by itself as it goes (RelicSpikeBlock.onRemove).
        if (crumble && !e.quiet && !(e.lent.getBlock() instanceof com.jams.relicforge.block.RelicSpikeBlock)) Visuals.crumble(level, pos, e.lent);
        level.setBlock(pos, e.was, Block.UPDATE_ALL);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % CHECK_EVERY != 0) return;
        LentBlocks data = get(level);
        if (data.entries.isEmpty()) return;
        List<Long> due = new ArrayList<>();
        for (Map.Entry<Long, Entry> e : data.entries.entrySet()) if (e.getValue().due <= now) due.add(e.getKey());
        for (long p : due) {
            BlockPos pos = BlockPos.of(p);
            if (!level.isLoaded(pos)) continue; // it goes back when its chunk is next loaded
            Entry e = data.entries.get(p);
            // The same block, even if it has since changed shape (a pane joining its neighbours, snow on grass).
            // A quiet lend (a Department Head's room) must be exactly as lent: the room may have been redrawn round it.
            BlockState now0 = level.getBlockState(pos);
            if (e.quiet ? asLent(now0, e.lent) : now0.is(e.lent.getBlock())) data.giveBack(level, pos, e, true);
            else {
                data.entries.remove(p); // something else is there now: the lent block is already gone
                data.setDirty();
            }
        }
    }

    /** Broken by anyone: no drops, and the spot is given back. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LentBlocks data = get(level);
        Entry e = data.entries.get(event.getPos().asLong());
        if (e == null) return;
        event.setCanceled(true);
        data.giveBack(level, event.getPos(), e, true);
    }

    /** Blown up: taken out of the blast and given back, so nothing drops. */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LentBlocks data = get(level);
        if (data.entries.isEmpty()) return;
        event.getAffectedBlocks().removeIf(pos -> {
            Entry e = data.entries.get(pos.asLong());
            if (e == null) return false;
            data.giveBack(level, pos, e, true);
            return true;
        });
    }

    /** Pistons won't move a lent block (moved, it would never go back). */
    @SubscribeEvent
    public static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LentBlocks data = get(level);
        if (data.entries.isEmpty()) return;
        PistonStructureResolver r = event.getStructureHelper();
        if (r == null || !r.resolve()) return;
        for (BlockPos p : r.getToPush()) if (data.lent(p)) event.setCanceled(true);
        for (BlockPos p : r.getToDestroy()) if (data.lent(p)) event.setCanceled(true);
    }

    /**
     * A lent block knocked loose another way (a torch losing its wall, water washing it out) would pop
     * as an item: the item never arrives, and the spot is given back.
     */
    @SubscribeEvent
    public static void onItem(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()) return;
        LentBlocks data = get(level);
        if (data.entries.isEmpty()) return;
        BlockPos pos = item.blockPosition();
        Entry e = data.entries.get(pos.asLong());
        if (e == null || level.getBlockState(pos).is(e.lent.getBlock())) return;
        if (!item.getItem().is(e.lent.getBlock().asItem())) return;
        event.setCanceled(true);
        data.giveBack(level, pos, e, false);
    }

    // --- saving ----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (Map.Entry<Long, Entry> e : entries.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putLong("Pos", e.getKey());
            t.put("Was", NbtUtils.writeBlockState(e.getValue().was));
            t.put("Lent", NbtUtils.writeBlockState(e.getValue().lent));
            t.putLong("Due", e.getValue().due);
            if (e.getValue().quiet) t.putBoolean("Quiet", true);
            list.add(t);
        }
        tag.put("Lent", list);
        return tag;
    }

    public static LentBlocks load(CompoundTag tag) {
        LentBlocks d = new LentBlocks();
        ListTag list = tag.getList("Lent", Tag.TAG_COMPOUND);
        var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            d.entries.put(t.getLong("Pos"), new Entry(NbtUtils.readBlockState(blocks, t.getCompound("Was")),
                    NbtUtils.readBlockState(blocks, t.getCompound("Lent")), t.getLong("Due"), t.getBoolean("Quiet")));
        }
        return d;
    }
}
