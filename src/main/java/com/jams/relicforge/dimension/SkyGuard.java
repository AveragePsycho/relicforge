package com.jams.relicforge.dimension;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.motion.SkyGuardRules;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * The sky guard (rf551), after players on a live server were flung ~50 million blocks up during a Convergence. Every
 * tick, on the server: a position or speed that isn't a number is put right, speed is held to
 * {@link SkyGuardRules#MAX_SPEED} a tick on each axis, and anyone outside creative or spectator who ends up more than
 * {@link SkyGuardRules#CEILING} blocks over the build limit is set back down where they last stood on the ground. A
 * big rise in one tick, and every put-back, goes to the log with what was on the player, so the next one names its
 * cause. The client holds its own speed the same way ({@code client.ClientSkyGuard}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SkyGuard {
    private SkyGuard() {}

    private record Safe(ResourceKey<Level> dim, Vec3 at) {}

    /** Where each player last stood on the ground, inside the world's height. Not saved. */
    private static final Map<UUID, Safe> SAFE = new HashMap<>();
    /** Each player's height last tick, for the rise check. */
    private static final Map<UUID, Double> LAST_Y = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        ServerLevel level = p.serverLevel();
        UUID id = p.getUUID();
        Vec3 pos = p.position(), v = p.getDeltaMovement();
        boolean broken = !SkyGuardRules.finite(pos.x, pos.y, pos.z);
        if (SkyGuardRules.tooFast(v.x, v.y, v.z)) {
            if (!SkyGuardRules.finite(v.x, v.y, v.z)) broken = true;
            p.setDeltaMovement(SkyGuardRules.clamp(v.x), SkyGuardRules.clamp(v.y), SkyGuardRules.clamp(v.z));
            p.hurtMarked = true;
        }
        boolean free = p.isCreative() || p.isSpectator();
        Double lastY = LAST_Y.put(id, pos.y);
        if (!broken && !free && lastY != null && pos.y - lastY > SkyGuardRules.RISE_WORTH_LOGGING) {
            RelicForge.LOGGER.warn("[Relicforge] sky guard: {} rose {} blocks in one tick (y {} -> {}); {}", p.getGameProfile().getName(),
                    Math.round(pos.y - lastY), Math.round(lastY), Math.round(pos.y), describe(p, v));
        }
        if (broken || (!free && SkyGuardRules.tooHigh(pos.y, level.getMaxBuildHeight()))) {
            putBack(p, level, pos, v, broken);
            return;
        }
        if (p.onGround() && !p.isPassenger() && SkyGuardRules.safeHeight(pos.y, level.getMinBuildHeight(), level.getMaxBuildHeight())) {
            SAFE.put(id, new Safe(level.dimension(), pos));
        }
    }

    /** Back down where they last stood on the ground here, or on the ground under them (the world's spawn if lost). */
    private static void putBack(ServerPlayer p, ServerLevel level, Vec3 pos, Vec3 v, boolean broken) {
        Safe safe = SAFE.get(p.getUUID());
        Vec3 at;
        if (safe != null && safe.dim().equals(level.dimension())) {
            at = safe.at();
        } else {
            boolean known = Double.isFinite(pos.x) && Double.isFinite(pos.z) && Math.abs(pos.x) < 3e7 && Math.abs(pos.z) < 3e7;
            BlockPos spawn = level.getSharedSpawnPos();
            int x = known ? BlockPos.containing(pos.x, 0, pos.z).getX() : spawn.getX(), z = known ? BlockPos.containing(pos.x, 0, pos.z).getZ() : spawn.getZ();
            level.getChunk(x >> 4, z >> 4); // loaded, so its ground is known
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y <= level.getMinBuildHeight()) y = Math.max(level.getSeaLevel(), spawn.getY());
            at = new Vec3(x + 0.5, y, z + 0.5);
        }
        RelicForge.LOGGER.warn("[Relicforge] sky guard: put {} back at {} from {} ({}); {}", p.getGameProfile().getName(), fmt(at), fmt(pos),
                broken ? "position or speed not a number" : "far above the world", describe(p, v));
        p.stopRiding();
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        p.resetFallDistance();
        p.teleportTo(level, at.x, at.y, at.z, p.getYRot(), Float.isFinite(p.getXRot()) ? p.getXRot() : 0);
        LAST_Y.put(p.getUUID(), at.y);
    }

    /** What was on them: speed, gravity, effects, mount. */
    private static String describe(ServerPlayer p, Vec3 v) {
        StringJoiner effects = new StringJoiner(", ");
        for (MobEffectInstance e : p.getActiveEffects()) effects.add(e.getDescriptionId() + " " + e.getAmplifier());
        AttributeInstance gravity = p.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        return "dim " + p.level().dimension().location() + ", speed " + fmt(v) + ", gravity " + (gravity == null ? "?" : gravity.getValue())
                + ", effects [" + effects + "], vehicle " + (p.getVehicle() == null ? "none" : p.getVehicle().getType().toShortString());
    }

    private static String fmt(Vec3 v) {
        return String.format(java.util.Locale.ROOT, "(%.1f, %.1f, %.1f)", v.x, v.y, v.z);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SAFE.remove(event.getEntity().getUUID());
        LAST_Y.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        LAST_Y.remove(event.getEntity().getUUID());
    }
}
