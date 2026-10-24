package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.compose.MendRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.RevivePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Revive in play (rf226, core.compose.MendRules). Where each player fell, and when, is kept until they rise, log
 * out, or {@link MendRules#MAX_WINDOW} passes; souls hang over the spot meanwhile, so the living can find it. A
 * revive near the spot gets them up there (beside the reviver instead, if the spot would only kill them again):
 * the same respawn as the death screen's button, so what they dropped stays where it fell and their relics come
 * back with them as on any respawn. Never in hardcore.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Revival {
    private Revival() {}

    private record Fallen(ResourceKey<Level> dim, Vec3 at, float yRot, long when) {}

    private static final Map<UUID, Fallen> FALLEN = new HashMap<>();

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.server.isHardcore()) return;
        if (DuelService.duelling(p)) return; // rf245: a duel is to the death, as undying knows
        if (com.jams.relicforge.phoenix.PhoenixService.ashen(p)) return; // dying while Ashen is final (cornerstone 36)
        FALLEN.put(p.getUUID(), new Fallen(p.level().dimension(), p.position(), p.getYRot(), now(p.server)));
    }

    public static void revive(CastContext ctx, Vec3 at, double radius, double window, double health) {
        if (!(ctx.caster() instanceof ServerPlayer reviver) || FALLEN.isEmpty()) return;
        MinecraftServer server = reviver.server;
        List<UUID> near = new ArrayList<>();
        for (var en : FALLEN.entrySet()) {
            Fallen f = en.getValue();
            if (f.dim() == ctx.level().dimension() && f.at().distanceToSqr(at) <= radius * radius
                    && MendRules.withinWindow(now(server) - f.when(), window)) near.add(en.getKey());
        }
        for (UUID id : near) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p != reviver && p.isDeadOrDying()) rise(p, FALLEN.remove(id), reviver, health, ctx.genome());
        }
    }

    private static void rise(ServerPlayer fallen, Fallen f, ServerPlayer reviver, double health, com.jams.relicforge.core.relic.RelicGenome genome) {
        MinecraftServer server = reviver.server;
        ServerLevel level = server.getLevel(f.dim());
        if (level == null) return;
        Vec3 spot = safe(level, f.at()) ? f.at() : reviver.position();
        // The respawn spends a charge of their respawn anchor as the death screen's would; they rose here, so
        // it's given back.
        BlockPos home = fallen.getRespawnPosition();
        ServerLevel homeLevel = home == null ? null : server.getLevel(fallen.getRespawnDimension());
        int charge = homeLevel != null && homeLevel.getBlockState(home).is(Blocks.RESPAWN_ANCHOR)
                ? homeLevel.getBlockState(home).getValue(RespawnAnchorBlock.CHARGE) : -1;
        ServerPlayer risen = server.getPlayerList().respawn(fallen, false);
        if (charge > 0) {
            BlockState anchor = homeLevel.getBlockState(home);
            if (anchor.is(Blocks.RESPAWN_ANCHOR) && anchor.getValue(RespawnAnchorBlock.CHARGE) < charge) {
                homeLevel.setBlock(home, anchor.setValue(RespawnAnchorBlock.CHARGE, charge), Block.UPDATE_ALL);
            }
        }
        risen.teleportTo(level, spot.x, spot.y, spot.z, f.yRot(), 0);
        risen.setHealth(MendRules.leftOn(risen.getMaxHealth(), health));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> risen), new RevivePacket());
        com.jams.relicforge.cast.Visuals.cue(level, genome, com.jams.relicforge.core.visual.PowerCue.REVIVE, spot, spot, 0, 0); // rf256
        RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.9f, 0.9f);
        risen.displayClientMessage(Component.translatable("message.relicforge.revived", reviver.getDisplayName()), true);
        reviver.displayClientMessage(Component.translatable("message.relicforge.revived_other", risen.getDisplayName()), true);
    }

    /**
     * Whether someone can get up at {@code at} without falling straight back down: in the world, head out of water,
     * nothing burning where they'd stand or on what they'd stand on, room to stand.
     */
    private static boolean safe(ServerLevel level, Vec3 at) {
        if (at.y < level.getMinBuildHeight() || at.y > level.getMaxBuildHeight()) return false;
        BlockPos feet = BlockPos.containing(at);
        if (!level.getFluidState(feet.above()).isEmpty() || level.getFluidState(feet).is(FluidTags.LAVA)) return false;
        AABB body = net.minecraft.world.entity.EntityType.PLAYER.getDimensions().makeBoundingBox(at);
        if (level.getBlockStates(body.expandTowards(0, -0.5, 0)).anyMatch(Revival::burns)) return false;
        return level.noCollision(body);
    }

    private static boolean burns(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK) || s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT)
                || s.getFluidState().is(FluidTags.LAVA);
    }

    /** Souls over each spot where someone lies waiting, once a second. */
    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FALLEN.isEmpty()) return;
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        long now = now(server);
        FALLEN.entrySet().removeIf(en -> !MendRules.withinWindow(now - en.getValue().when(), MendRules.MAX_WINDOW));
        for (Fallen f : FALLEN.values()) {
            ServerLevel level = server.getLevel(f.dim());
            if (level == null || !level.isLoaded(BlockPos.containing(f.at()))) continue;
            com.jams.relicforge.cast.Visuals.tinted(level, 0x5FE3E8, com.jams.relicforge.core.visual.PowerCue.SOUL_WAIT, f.at(), f.at(), 0, 0);
        }
    }

    @SubscribeEvent
    public static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        FALLEN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        FALLEN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        FALLEN.clear();
    }
}
