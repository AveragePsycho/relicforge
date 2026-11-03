package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Arrivals;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
 * Dying in the Backrooms doesn't send you home (Jams 2026-11-03): you come round on the same level, somewhere between
 * {@link #MIN} and {@link #MAX} blocks from where you fell, so your body (the Corpse mod keeps it there) can be walked
 * back to. Never on top of it, never further than {@link #LIMIT}. Silent: the usual arrival darkness is the only tell.
 * The way out still leads to the respawn point the death would have used (DimensionTravel saves it on the way back in).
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

    /** Where each player fell in the Backrooms: the level and the spot. */
    private record Fell(BackroomsLevels.Def level, BlockPos at) {}

    private static final Map<UUID, Fell> FELL = new HashMap<>();
    /** Respawned, waiting for the end of the tick to be carried back down. */
    private static final Map<UUID, Fell> BACK = new HashMap<>();

    /** Whether {@code p} just died in the Backrooms and is being carried back to their level (the Lost Path steps aside). */
    public static boolean returning(ServerPlayer p) {
        return FELL.containsKey(p.getUUID()) || BACK.containsKey(p.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        BackroomsLevels.Def d = BackroomsLevels.of(p.level());
        if (d == null) return;
        FELL.put(p.getUUID(), new Fell(d, p.blockPosition()));
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Fell f = FELL.remove(p.getUUID());
        if (f != null && !event.isEndConquered()) BACK.put(p.getUUID(), f);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FELL.remove(event.getEntity().getUUID());
        BACK.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BACK.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Fell> e : new ArrayList<>(BACK.entrySet())) {
            BACK.remove(e.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive() || p.isSpectator() || p.hasDisconnected()) continue;
            Fell f = e.getValue();
            ServerLevel level = server.getLevel(f.level().key());
            LevelPlan plan = BackroomsLevels.plan(f.level().id());
            if (level == null || plan == null) continue;
            Vec3 at = spot(level, plan, f, Seeds.combine(p.getUUID().getMostSignificantBits(), level.getGameTime()));
            if (at == null) continue; // nowhere to stand down there: the respawn point stands
            level.getChunk((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4);
            com.jams.relicforge.pvp.PvpZones.byAccident(p, true);
            boolean sent = DimensionTravel.send(p, f.level().key(), at, p.getRandom().nextFloat() * 360f);
            com.jams.relicforge.pvp.PvpZones.byAccident(p, false);
            if (!sent) continue;
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, false, false));
        }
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
