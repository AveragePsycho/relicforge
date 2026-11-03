package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Arrivals;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Dying in the Backrooms (Jams 2026-11-03): you respawn as usual, but the next time you come into the Backrooms, by any
 * way in, you land on the level you died on, somewhere {@link #MIN} to {@link #MAX} blocks from where you fell, so your
 * body (the Corpse mod keeps it there) can be walked back to. Never on top of it, never further than {@link #LIMIT}.
 * Kept on the player through deaths and restarts until it's used; a later Backrooms death replaces it. Silent: the
 * usual arrival darkness is the only tell. The way out still leads to where they came in from.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DeathReturn {
    private DeathReturn() {}

    /** How far from the body the walk back starts, at least and at most (blocks, flat). */
    public static final int MIN = 250, MAX = 700;
    /** How far from the body anyone may ever be set down. */
    public static final int LIMIT = 1000;
    /** Arrival spots tried before settling for open floor by the body itself. */
    private static final int TRIES = 8;
    /** The persisted tag (copied through death) holding where the body lies. */
    private static final String BODY = "RelicforgeBackroomsBody";

    /** Where a player fell in the Backrooms: the level and the spot. */
    private record Fell(BackroomsLevels.Def level, BlockPos at) {}

    /** Come into the Backrooms with a body down there, waiting for the end of the tick to be set down near it. */
    private static final Map<UUID, Fell> BACK = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        BackroomsLevels.Def d = BackroomsLevels.of(p.level());
        if (d == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("Level", d.id());
        t.putInt("X", p.getBlockX());
        t.putInt("Y", p.getBlockY());
        t.putInt("Z", p.getBlockZ());
        persisted(p).put(BODY, t);
    }

    /** Coming in from outside the Backrooms (any level of it, any way in): the walk back to the body, once. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        if (BackroomsLevels.of(event.getFrom()) != null || BackroomsLevels.of(event.getTo()) == null) return;
        CompoundTag data = persisted(p);
        if (!data.contains(BODY)) return;
        CompoundTag t = data.getCompound(BODY);
        data.remove(BODY);
        BackroomsLevels.Def d = BackroomsLevels.byId(t.getString("Level"));
        if (d == null || (d == BackroomsLevels.ABYSS && !com.jams.relicforge.config.ServerConfig.abyss())) return;
        BACK.put(p.getUUID(), new Fell(d, new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z"))));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        BACK.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BACK.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Fell> e : new ArrayList<>(BACK.entrySet())) {
            BACK.remove(e.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive() || p.isSpectator() || p.hasDisconnected() || BackroomsLevels.of(p.level()) == null) continue;
            Fell f = e.getValue();
            ServerLevel level = server.getLevel(f.level().key());
            LevelPlan plan = BackroomsLevels.plan(f.level().id());
            if (level == null || plan == null) continue;
            Vec3 at = spot(level, plan, f, Seeds.combine(p.getUUID().getMostSignificantBits(), level.getGameTime()));
            if (at == null) continue; // nowhere to stand down there: where they came in stands
            level.getChunk((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4);
            DimensionTravel.send(p, f.level().key(), at, p.getRandom().nextFloat() * 360f);
        }
    }

    private static CompoundTag persisted(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    /** A spot on the fallen's level a walk from the body; open floor by the body if no arrival lands in reach. */
    @Nullable
    private static Vec3 spot(ServerLevel level, LevelPlan plan, Fell f, long salt) {
        SeededRandom r = new SeededRandom(Seeds.combine(salt, 0x4445415448L)).fork("death_return");
        int reach = Math.max(8, Math.min(plan.span() / 2, 150));
        for (int i = 0; i < TRIES; i++) {
            double angle = r.nextDouble() * Math.PI * 2, dist = r.nextDouble(MIN, MAX);
            int x = f.at().getX() + (int) Math.round(Math.cos(angle) * dist), z = f.at().getZ() + (int) Math.round(Math.sin(angle) * dist);
            int[] a = plan.arrival(Seeds.combine(salt, i), BackroomsLevels.epochs(f.level().id()), new Arrivals.Area(x, z, reach));
            if (within(a, f.at())) return new Vec3(a[0] + 0.5, a[1], a[2] + 0.5);
        }
        BlockPos open = BackroomsShuffle.openNear(level, f.at(), plan.height());
        return open == null ? null : new Vec3(open.getX() + 0.5, open.getY(), open.getZ() + 0.5);
    }

    /** Whether {@code a} lies within {@link #LIMIT} blocks (flat) of {@code body}. */
    static boolean within(int[] a, BlockPos body) {
        long dx = a[0] - body.getX(), dz = a[2] - body.getZ();
        return dx * dx + dz * dz <= (long) LIMIT * LIMIT;
    }

}
