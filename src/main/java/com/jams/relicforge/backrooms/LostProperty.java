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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Where each Backrooms floor's Lost Property is (rf281; Jams, 91A). Now and then, somewhere out of sight of a player, a
 * container appears against a wall, never within {@link #SPACING} blocks of another on its floor. Once emptied it stays
 * empty; when its region shuffles away it goes with it, and this forgets it, so a new one can turn up elsewhere.
 *
 * <p>Polish audit 2026-10-25 P8: someone with things waiting from a death in here ({@link LostBelongings}) gets one of
 * their own on their next trip, only they can open; and a container opened by someone in a Crew owes each Crew-mate on
 * the floor a find of their own for {@link #SHARE_TICKS}, so the fastest of a party doesn't take it for everyone.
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

    /** How often someone with things waiting is looked at for a Lost Property of their own. */
    static final int OWN_EVERY = 100;
    /** How long a container opened in a Crew stays open to the rest of it (30 s). */
    static final int SHARE_TICKS = 600;

    private final List<BlockPos> placed = new ArrayList<>();
    /** Containers put out for one player's own things: whose. */
    private final Map<BlockPos, UUID> own = new HashMap<>();
    /** Containers a Crew opened: who of it may still take a find, and until when (game time). */
    private final Map<BlockPos, Share> shares = new HashMap<>();

    record Share(Set<UUID> owed, long until) {}

    static LostProperty get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LostProperty::load, LostProperty::new, NAME);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !Backrooms.inside(level)) return;
        if (level.players().isEmpty()) return;
        long now = level.getGameTime();
        if (now % 20 == 0) get(level).closeShares(level, now);
        if (now % OWN_EVERY == 0) putOutOwn(level);
        if (now % EVERY != 0) return;
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        FloorStock.Floor floor = def == null ? null : FloorStock.of(def.id());
        if (floor == null) return;
        LostProperty d = get(level);
        d.forgetGone(level);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || level.getRandom().nextDouble() >= CHANCE) continue;
            BlockPos at = d.spot(level, player, false);
            if (at == null) continue;
            level.setBlock(at, place(level, at, floor), net.minecraft.world.level.block.Block.UPDATE_ALL);
            d.placed.add(at.immutable());
            d.setDirty();
        }
    }

    /**
     * Someone on this floor with things waiting from a death in here and none of their own put out on it yet: one, out of
     * sight nearby. The drawer it shuts with is heard by them alone.
     */
    static void putOutOwn(ServerLevel level) {
        BackroomsLevels.Def def = BackroomsLevels.of(level);
        FloorStock.Floor floor = def == null ? null : FloorStock.of(def.id());
        if (floor == null) return;
        LostProperty d = null;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive() || !LostBelongings.waiting(level.getServer(), player.getUUID())) continue;
            if (d == null) {
                d = get(level);
                d.forgetGone(level);
            }
            // One of theirs already out on this floor, and not far behind them: that one. Far behind: a new one here.
            BlockPos mine = null;
            for (Map.Entry<BlockPos, UUID> e : d.own.entrySet()) if (e.getValue().equals(player.getUUID())) mine = e.getKey();
            if (mine != null && mine.distSqr(player.blockPosition()) < 96.0 * 96.0) continue;
            if (mine != null) d.own.remove(mine);
            BlockPos at = d.spot(level, player, true);
            if (at == null) continue;
            level.setBlock(at, place(level, at, floor), net.minecraft.world.level.block.Block.UPDATE_ALL);
            d.placed.add(at.immutable());
            d.own.put(at.immutable(), player.getUUID());
            d.setDirty();
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.BARREL_CLOSE), net.minecraft.sounds.SoundSource.BLOCKS,
                    at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 2.0f, 0.8f, level.getRandom().nextLong()));
        }
    }

    /** Whose own things {@code pos} was put out for, or null (anyone's). */
    UUID owner(BlockPos pos) {
        return own.get(pos);
    }

    void claimed(BlockPos pos) {
        if (own.remove(pos) != null) setDirty();
    }

    /** {@code by} opened {@code pos} first: every Crew-mate of theirs on this floor may take a find from it too, for a while. */
    void share(ServerLevel level, BlockPos pos, ServerPlayer by) {
        Set<UUID> owed = new HashSet<>();
        for (ServerPlayer m : com.jams.relicforge.party.Crews.mates(by)) if (m.level() == level && !m.isSpectator()) owed.add(m.getUUID());
        if (owed.isEmpty()) return;
        shares.put(pos.immutable(), new Share(owed, level.getGameTime() + SHARE_TICKS));
    }

    /** Whether {@code p} may still take a find from {@code pos} (their Crew opened it), noting that they have. */
    boolean takeShare(BlockPos pos, ServerPlayer p) {
        Share s = shares.get(pos);
        if (s == null || !s.owed().remove(p.getUUID())) return false;
        if (s.owed().isEmpty()) shares.remove(pos);
        return true;
    }

    /** Whether a Crew's share of {@code pos} is still running (the container shows full until it closes). */
    boolean sharing(BlockPos pos) {
        return shares.containsKey(pos);
    }

    /** Crew shares run out: their containers show empty. */
    void closeShares(ServerLevel level, long now) {
        if (shares.isEmpty()) return;
        for (var it = shares.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (now < e.getValue().until()) continue;
            it.remove();
            BlockPos p = e.getKey();
            if (!level.isLoaded(p)) continue;
            BlockState st = level.getBlockState(p);
            if (st.is(ModBlocks.LOST_PROPERTY.get())) level.setBlock(p, st.setValue(LostPropertyBlock.EMPTY, true), net.minecraft.world.level.block.Block.UPDATE_ALL);
        }
    }

    /** Containers whose block is gone (shuffled away, or never placed) drop off the list; unloaded ones stay. */
    void forgetGone(ServerLevel level) {
        if (placed.removeIf(p -> level.isLoaded(p) && !level.getBlockState(p).is(ModBlocks.LOST_PROPERTY.get()))) setDirty();
        // A container of someone's own whose owner has nothing waiting any more (it all came back from another) is anyone's.
        if (own.entrySet().removeIf(e -> !placed.contains(e.getKey()) || !LostBelongings.waiting(level.getServer(), e.getValue()))) setDirty();
    }

    /**
     * A free spot against a wall, 20 to 40 blocks from the player (12 to 24 for their {@code own}) and out of their sight,
     * far from any other (an own one may stand nearer); or null.
     */
    BlockPos spot(ServerLevel level, ServerPlayer player, boolean own) {
        var random = level.getRandom();
        for (int attempt = 0; attempt < 10; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, dist = own ? 12 + random.nextDouble() * 12 : 20 + random.nextDouble() * 20;
            int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(new BlockPos(x, player.getBlockY(), z))) continue;
            BlockPos pos = BackroomsShifts.feet(level, x, player.getBlockY(), z);
            if (pos == null || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) continue;
            if (wall(level, pos) == null || !own && near(pos)) continue;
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
        CompoundTag owners = new CompoundTag();
        for (Map.Entry<BlockPos, UUID> e : own.entrySet()) owners.putUUID(Long.toString(e.getKey().asLong()), e.getValue());
        tag.put("Own", owners);
        return tag;
    }

    static LostProperty load(CompoundTag tag) {
        LostProperty d = new LostProperty();
        if (tag.contains("Placed", Tag.TAG_LONG_ARRAY)) for (long l : tag.getLongArray("Placed")) d.placed.add(BlockPos.of(l));
        CompoundTag owners = tag.getCompound("Own");
        for (String k : owners.getAllKeys()) {
            try {
                d.own.put(BlockPos.of(Long.parseLong(k)), owners.getUUID(k));
            } catch (RuntimeException bad) {
                // a hand-edited or broken entry: that container is anyone's
            }
        }
        return d;
    }
}
