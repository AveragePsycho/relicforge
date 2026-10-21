package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each Backrooms floor's Lost Property is (rf281; Jams, 91A). Now and then, somewhere out of sight of a player, a
 * container appears against a wall, never within {@link #SPACING} blocks of another on its floor. Once emptied it stays
 * empty; when its region shuffles away it goes with it, and this forgets it, so a new one can turn up elsewhere.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LostProperty extends SavedData {
    static final String NAME = "relicforge_lost_property";
    /** How often each player's surroundings may get one. */
    static final int EVERY = 600;
    /** The chance they do, each time. */
    static final double CHANCE = 0.04; // rf473: was 0.08 (the Backrooms paid too well)
    /** No two containers on a floor nearer than this. */
    static final int SPACING = 128;

    private final List<BlockPos> placed = new ArrayList<>();

    static LostProperty get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LostProperty::load, LostProperty::new, NAME);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        if (level.getGameTime() % EVERY != 0 || level.players().isEmpty()) return;
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        FloorStock.Floor floor = def == null ? null : FloorStock.of(def.id());
        if (floor == null) return;
        LostProperty d = get(level);
        d.forgetGone(level);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || level.getRandom().nextDouble() >= CHANCE) continue;
            BlockPos at = d.spot(level, player);
            if (at == null) continue;
            level.setBlock(at, place(level, at, floor), net.minecraft.world.level.block.Block.UPDATE_ALL);
            d.placed.add(at.immutable());
            d.setDirty();
        }
    }

    /** Containers whose block is gone (shuffled away, or never placed) drop off the list; unloaded ones stay. */
    void forgetGone(ServerLevel level) {
        if (placed.removeIf(p -> level.isLoaded(p) && !level.getBlockState(p).is(ModBlocks.LOST_PROPERTY.get()))) setDirty();
    }

    /** A free spot against a wall, 20 to 40 blocks from the player and out of their sight, far from any other; or null. */
    BlockPos spot(ServerLevel level, ServerPlayer player) {
        var random = level.getRandom();
        for (int attempt = 0; attempt < 10; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, dist = 20 + random.nextDouble() * 20;
            int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, player.getBlockY(), z))) continue;
            BlockPos pos = BackroomsShifts.feet(level, x, player.getBlockY(), z);
            if (pos == null || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) continue;
            if (wall(level, pos) == null || near(pos)) continue;
            Vec3 c = Vec3.atCenterOf(pos);
            if (level.clip(new ClipContext(player.getEyePosition(), c, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)).getType()
                    == HitResult.Type.MISS) continue;
            return pos;
        }
        return null;
    }

    boolean near(BlockPos pos) {
        for (BlockPos p : placed) if (p.distSqr(pos) < (double) SPACING * SPACING) return true;
        return false;
    }

    /** The way out from the wall {@code pos} stands against, or null if it's in the open. */
    static Direction wall(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos w = pos.relative(d);
            if (level.getBlockState(w).isFaceSturdy(level, w, d.getOpposite()) && level.getBlockState(pos.relative(d.getOpposite())).isAir()) {
                return d.getOpposite();
            }
        }
        return null;
    }

    static BlockState place(ServerLevel level, BlockPos pos, FloorStock.Floor floor) {
        Direction out = wall(level, pos);
        return ModBlocks.LOST_PROPERTY.get().of(floor, out == null ? Direction.NORTH : out);
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] at = new long[placed.size()];
        for (int i = 0; i < at.length; i++) at[i] = placed.get(i).asLong();
        tag.put("Placed", new LongArrayTag(at));
        return tag;
    }

    static LostProperty load(CompoundTag tag) {
        LostProperty d = new LostProperty();
        if (tag.contains("Placed", Tag.TAG_LONG_ARRAY)) for (long l : tag.getLongArray("Placed")) d.placed.add(BlockPos.of(l));
        return d;
    }
}
