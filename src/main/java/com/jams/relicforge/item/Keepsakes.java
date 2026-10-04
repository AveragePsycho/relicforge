package com.jams.relicforge.item;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.drop.GroundRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Relics, artifacts and the hot workpiece are too hard-won to lose to the ground. Loose in the
 * world (dropped on death, thrown, spilled from a broken forge, left by a slain bearer) a
 * keepsake never despawns, and fire, lava, cactus, explosions and lightning can't destroy it.
 * One that falls into the void is caught and put back where it last lay (see {@link GroundRules}).
 * Shards are sturdy too, but despawn as usual so mob farms don't pile them up.
 *
 * <p>Both lists are item tags, so packs can add to them: {@code #relicforge:keepsakes} and
 * {@code #relicforge:sturdy}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Keepsakes {
    private Keepsakes() {}

    public static final TagKey<Item> KEEPSAKES = ItemTags.create(RelicForge.id("keepsakes"));
    public static final TagKey<Item> STURDY = ItemTags.create(RelicForge.id("sturdy"));

    private static final String KEY = RelicForge.MODID + ":ground";

    /**
     * Protected item entities on the server (all levels tick on the server thread), checked each
     * tick for the void. Removed or unloaded ones drop out; a reloaded one joins again.
     */
    private static final Set<ItemEntity> WATCHED = Collections.newSetFromMap(new WeakHashMap<>());

    public static boolean keepsake(ItemStack stack) {
        return !stack.isEmpty() && stack.is(KEEPSAKES);
    }

    public static boolean sturdy(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(KEEPSAKES) || stack.is(STURDY));
    }

    /** Every item entity entering a server level (spawned, or loaded with its chunk) is checked here. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ItemEntity item)) return;
        ItemStack stack = item.getItem();
        if (!sturdy(stack)) return;
        item.setInvulnerable(true); // fire, lava, cactus, explosions, lightning; not /kill or the void
        if (keepsake(stack)) item.setUnlimitedLifetime();
        // Dropped by a player dying in the void: vanilla would delete it on its first tick.
        if (GroundRules.fellOut(item.getY(), level.getMinBuildHeight())) rescue(level, item);
        WATCHED.add(item);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || WATCHED.isEmpty()) return;
        List<ItemEntity> fell = null;
        var it = WATCHED.iterator();
        while (it.hasNext()) {
            ItemEntity item = it.next();
            if (item.isRemoved()) {
                it.remove();
                continue;
            }
            if (item.level() != level) continue;
            if (GroundRules.fellOut(item.getY(), level.getMinBuildHeight())) {
                if (fell == null) fell = new ArrayList<>();
                fell.add(item);
            } else if (GroundRules.safeSpot(item.onGround(), item.isInLava(), item.getY(), level.getMinBuildHeight())) {
                remember(item);
            }
        }
        if (fell != null) for (ItemEntity item : fell) rescue(level, item);
    }

    /** Notes where the item lies (only when that changes) and that it stayed put there. */
    private static void remember(ItemEntity item) {
        CompoundTag tag = item.getPersistentData().getCompound(KEY);
        long here = item.blockPosition().asLong();
        if (tag.contains("Safe") && tag.getLong("Safe") == here && tag.getInt("Returns") == 0) return;
        tag.putLong("Safe", here);
        tag.putInt("Returns", 0);
        item.getPersistentData().put(KEY, tag);
    }

    /** Puts a falling keepsake back on solid ground, with a shimmer so whoever's near sees where it went. */
    private static void rescue(ServerLevel level, ItemEntity item) {
        CompoundTag tag = item.getPersistentData().getCompound(KEY);
        int returns = tag.getInt("Returns");
        BlockPos to = switch (GroundRules.rescueTo(tag.contains("Safe"), returns)) {
            case LAST_SAFE -> {
                tag.putInt("Returns", returns + 1);
                yield BlockPos.of(tag.getLong("Safe"));
            }
            case SPAWN -> {
                tag.remove("Safe");
                tag.putInt("Returns", 0);
                yield spawn(level);
            }
        };
        item.getPersistentData().put(KEY, tag);
        level.getChunkAt(to); // load it, so the item is saved with that chunk
        item.setDeltaMovement(Vec3.ZERO);
        item.fallDistance = 0;
        item.teleportTo(to.getX() + 0.5, to.getY() + 0.1, to.getZ() + 0.5);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.getX() + 0.5, to.getY() + 0.5, to.getZ() + 0.5, 20, 0.2, 0.3, 0.2, 0.02);
        level.playSound(null, to, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.NEUTRAL, 0.6f, 1.4f);
    }

    /** The level's spawn, on top of the ground there (the End's is its obsidian platform). */
    private static BlockPos spawn(ServerLevel level) {
        if (level.dimension() == Level.END) return ServerLevel.END_SPAWN_POINT.above();
        BlockPos s = level.getSharedSpawnPos();
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, s);
        return top.getY() > level.getMinBuildHeight() ? top : new BlockPos(s.getX(), Math.max(s.getY(), level.getMinBuildHeight() + 1), s.getZ());
    }
}
