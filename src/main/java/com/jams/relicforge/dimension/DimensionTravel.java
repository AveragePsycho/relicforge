package com.jams.relicforge.dimension;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Portal-less travel into and out of the mod's own dimensions, shared by every feature that has one.
 *
 * <ul>
 *   <li>{@link #send} moves a player straight to a spot in another dimension. Leaving an ordinary
 *       dimension saves where they were (a <i>return point</i>, in the player's persisted data, so it
 *       outlives death and logging out); hopping between our own dimensions keeps the first one.</li>
 *   <li>{@link #returnHome} takes them back to it, or to their respawn point if it's gone.</li>
 *   <li>Each of our dimensions registers a {@link Keeper} that says, when a player logs in there or
 *       falls out of the bottom, where they should be put (or null: home with them).</li>
 * </ul>
 * Mounts don't come along (the rider is set down first); leashed mobs stay behind.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DimensionTravel {
    private DimensionTravel() {}

    /** Under {@link Player#PERSISTED_NBT_TAG}, which Forge copies across respawns. */
    private static final String RETURN = "RelicforgeReturn";

    /** What one of our dimensions does with a player who logs in there, or falls out of it. */
    @FunctionalInterface
    public interface Keeper {
        /** Where they should stand (feet), or null to send them home. */
        @Nullable
        Vec3 rescue(ServerPlayer player);
    }

    private static final Map<ResourceKey<Level>, Keeper> KEEPERS = new LinkedHashMap<>();

    /** Marks a dimension as ours: travel out of it keeps the saved return point. */
    public static void register(ResourceKey<Level> dimension, Keeper keeper) {
        KEEPERS.put(dimension, keeper);
    }

    public static boolean ours(ResourceKey<Level> dimension) {
        return KEEPERS.containsKey(dimension);
    }

    /**
     * Sends a player to {@code pos} (their feet) in {@code dimension}, facing {@code yaw}.
     *
     * @return false if that dimension isn't loaded (a datapack removed it)
     */
    public static boolean send(ServerPlayer player, ResourceKey<Level> dimension, Vec3 pos, float yaw) {
        ServerLevel to = player.server.getLevel(dimension);
        if (to == null) return false;
        if (!ours(player.level().dimension())) saveReturn(player);
        player.stopRiding();
        player.fallDistance = 0;
        player.teleportTo(to, pos.x, pos.y, pos.z, yaw, player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    /** Trips waiting in {@link #soon}, one per player, run at the end of the server tick. */
    private static final Map<java.util.UUID, Soon> SOON = new LinkedHashMap<>();

    private static final Map<java.util.UUID, Integer> LAST_SOON = new java.util.HashMap<>();

    private record Soon(ServerPlayer player, Runnable go, String from) {}

    /**
     * Runs {@code go} (a trip) at the end of this server tick, once the move being handled is done, at most one waiting
     * per player. A trip started from {@code Block#entityInside} runs in the middle of the server handling the player's
     * move packet; vanilla then finds them "moved wrongly" and puts them back where the packet started, in the level
     * they've just arrived in: a crouch on a Spire's seal used to drop players into the void a couple hundred thousand
     * blocks out, at the pocket's coordinates in the overworld. rf602: queued here and run from our own tick, not the
     * server's task queue, and a trip that throws or finds its player gone says so in the log.
     */
    public static void soon(ServerPlayer player, Runnable go) {
        soon(player, go, "a trip");
    }

    /** As above, {@code from} naming it in the log (a Spire's seal, a Breach Gate). */
    public static void soon(ServerPlayer player, Runnable go, String from) {
        int now = player.server.getTickCount();
        synchronized (SOON) {
            // a crouch held on a seal asks every move: once a second is plenty (and keeps the log quiet)
            Integer last = LAST_SOON.get(player.getUUID());
            if (last != null && now - last >= 0 && now - last < 20) return;
            LAST_SOON.put(player.getUUID(), now);
            SOON.putIfAbsent(player.getUUID(), new Soon(player, go, from));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        java.util.List<Soon> due;
        synchronized (SOON) {
            if (SOON.isEmpty()) return;
            due = java.util.List.copyOf(SOON.values());
            SOON.clear();
        }
        for (Soon s : due) {
            ServerPlayer p = s.player();
            if (p.hasDisconnected() || !p.isAlive() || p.server.getPlayerList().getPlayer(p.getUUID()) != p) {
                RelicForge.LOGGER.warn("[Relicforge] {} for {} dropped: the player left, died or respawned first", s.from(), p.getGameProfile().getName());
                continue;
            }
            try {
                s.go().run();
            } catch (RuntimeException e) {
                RelicForge.LOGGER.error("[Relicforge] {} for {} failed", s.from(), p.getGameProfile().getName(), e);
            }
        }
    }

    /** Takes a player back where they came from (their respawn point if that's gone) and forgets it. */
    public static void returnHome(ServerPlayer player) {
        Optional<Point> back = returnPoint(player);
        clearReturn(player);
        ServerLevel level = back.map(p -> player.server.getLevel(p.dimension())).orElse(null);
        if (level != null) {
            Point p = back.get();
            player.stopRiding();
            player.fallDistance = 0;
            player.teleportTo(level, p.pos().x, p.pos().y, p.pos().z, p.yaw(), player.getXRot());
        } else {
            toRespawn(player);
        }
        arrived(player);
    }

    /** Coming back out is heard where they land (and by anyone near), so the trip home isn't silent. */
    private static void arrived(ServerPlayer player) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.TRAVEL_HOME.get(),
                SoundSource.PLAYERS, 0.9f, 1.0f);
    }

    /** Where a player went in from, if they're out in one of our dimensions. */
    public static Optional<Point> returnPoint(Player player) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.contains(RETURN)) return Optional.empty();
        CompoundTag t = persisted.getCompound(RETURN);
        ResourceLocation dim = ResourceLocation.tryParse(t.getString("Dim"));
        if (dim == null) return Optional.empty();
        return Optional.of(new Point(ResourceKey.create(Registries.DIMENSION, dim),
                new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")), t.getFloat("Yaw")));
    }

    /** Overwrites the return point (a feature that knows better, such as a fold's threshold). */
    public static void setReturn(Player player, ResourceKey<Level> dimension, Vec3 pos, float yaw) {
        CompoundTag t = new CompoundTag();
        t.putString("Dim", dimension.location().toString());
        t.putDouble("X", pos.x);
        t.putDouble("Y", pos.y);
        t.putDouble("Z", pos.z);
        t.putFloat("Yaw", yaw);
        persisted(player).put(RETURN, t);
    }

    public record Point(ResourceKey<Level> dimension, Vec3 pos, float yaw) {}

    private static void saveReturn(ServerPlayer player) {
        setReturn(player, player.level().dimension(), player.position(), player.getYRot());
    }

    /** Forgets the return point (a feature that sent them somewhere only for a moment). */
    public static void clearReturn(Player player) {
        persisted(player).remove(RETURN);
    }

    private static CompoundTag persisted(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static void toRespawn(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel level = server.getLevel(player.getRespawnDimension());
        BlockPos pos = player.getRespawnPosition();
        if (level == null || pos == null || ours(level.dimension())) {
            level = server.overworld();
            pos = level.getSharedSpawnPos();
        }
        player.stopRiding();
        player.fallDistance = 0;
        player.teleportTo(level, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, player.getYRot(), player.getXRot());
    }

    /** Puts a player where the dimension's keeper says, or home. */
    private static void keep(ServerPlayer player) {
        Keeper keeper = KEEPERS.get(player.level().dimension());
        if (keeper == null) return;
        Vec3 at = keeper.rescue(player);
        if (at == null) {
            returnHome(player);
            return;
        }
        player.fallDistance = 0;
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
    }

    // --- events -----------------------------------------------------------------------------------

    /** Logging in inside one of ours: the keeper decides (its pocket may be gone since). */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && ours(player.level().dimension())) keep(player);
    }

    /** Respawned out in the world (they died inside, or went home): the old return point is spent. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ours(player.level().dimension())) clearReturn(player);
    }

    /** Nobody falls out of one of ours: below the floor of the world, the keeper catches them. */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.tickCount % 10 != 0) return;
        if (!ours(player.level().dimension())) return;
        if (player.getY() < player.level().getMinBuildHeight() - 4) keep(player);
    }
}
