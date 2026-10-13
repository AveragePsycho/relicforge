package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * The banish primitive (rf58): what it hits is folded out of the world into a cell of limbo in the
 * pocket dimension, and comes back where it was when its time is up. Bosses refuse. Limbo cells sit
 * off the realm grid (negative x), one per banished creature, each a small membrane cage.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Banishment {
    private Banishment() {}

    private static final int LIMBO_X = -4096, LIMBO_Y = 128, LIMBO_Z = 0, LIMBO_SPACING = 16, LIMBO_SLOTS = 64;

    private record Exile(UUID id, int slot, ResourceKey<Level> home, Vec3 pos, float yaw, long until, boolean player, boolean hadReturn) {}

    private static final List<Exile> EXILES = new ArrayList<>();

    public static boolean banish(LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel from) || !target.isAlive() || EffectPrimitives.boss(target)) return false; // rf290: the mod's bosses too
        if (target.isPassenger() || target.isVehicle() || from.dimension().equals(ModDimensions.POCKET)) return false;
        if (EXILES.stream().anyMatch(e -> e.id().equals(target.getUUID()))) return false;
        ServerLevel limbo = from.getServer().getLevel(ModDimensions.POCKET);
        int slot = freeSlot();
        if (limbo == null || slot < 0) return false;
        BlockPos cell = cell(slot);
        cage(limbo, cell);
        limbo.setChunkForced(cell.getX() >> 4, cell.getZ() >> 4, true);
        Vec3 at = Vec3.atBottomCenterOf(cell);
        long until = from.getServer().overworld().getGameTime() + Math.max(10, ticks);
        puff(from, target.position(), target.getBbHeight());
        boolean player = target instanceof ServerPlayer;
        boolean hadReturn = player && DimensionTravel.returnPoint((ServerPlayer) target).isPresent();
        Exile exile = new Exile(target.getUUID(), slot, from.dimension(), target.position(), target.getYRot(), until, player, hadReturn);
        if (target instanceof ServerPlayer p) {
            if (!DimensionTravel.send(p, ModDimensions.POCKET, at, p.getYRot())) return false;
        } else if (move(target, limbo, at) == null) {
            return false;
        }
        EXILES.add(exile);
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || EXILES.isEmpty()) return;
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) bringBack(server, false);
    }

    private static void bringBack(MinecraftServer server, boolean all) {
        long now = server.overworld().getGameTime();
        ServerLevel limbo = server.getLevel(ModDimensions.POCKET);
        for (Iterator<Exile> it = EXILES.iterator(); it.hasNext(); ) {
            Exile e = it.next();
            if (!all && now < e.until()) continue;
            it.remove();
            ServerLevel home = server.getLevel(e.home());
            Entity there = limbo == null ? null : limbo.getEntity(e.id());
            if (e.player()) {
                ServerPlayer p = server.getPlayerList().getPlayer(e.id());
                if (p != null && home != null && p.level().dimension().equals(ModDimensions.POCKET)) {
                    p.teleportTo(home, e.pos().x, e.pos().y, e.pos().z, e.yaw(), p.getXRot());
                    if (!e.hadReturn()) DimensionTravel.clearReturn(p);
                    puff(home, e.pos(), p.getBbHeight());
                }
            } else if (there != null && home != null) {
                Entity back = move(there, home, e.pos());
                if (back != null) puff(home, e.pos(), back.getBbHeight());
            }
            if (limbo != null) {
                BlockPos cell = cell(e.slot());
                limbo.setChunkForced(cell.getX() >> 4, cell.getZ() >> 4, false);
            }
        }
    }

    /** Anything still in limbo when the server stops comes home first. */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        if (!EXILES.isEmpty()) bringBack(event.getServer(), true);
        EXILES.clear();
    }

    /**
     * rf295: a crash skips {@link #onServerStopping}, and limbo's forced chunks were saved with the world, so they stayed
     * loaded forever. No exile survives a restart, so on start every forced chunk along limbo's row of cells is let go.
     */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        ServerLevel limbo = event.getServer().getLevel(ModDimensions.POCKET);
        if (limbo == null) return;
        int minX = cell(LIMBO_SLOTS - 1).getX() >> 4, maxX = cell(0).getX() >> 4, cz = LIMBO_Z >> 4;
        for (long packed : limbo.getForcedChunks().toLongArray()) {
            int cx = net.minecraft.world.level.ChunkPos.getX(packed);
            if (cx >= minX && cx <= maxX && net.minecraft.world.level.ChunkPos.getZ(packed) == cz) limbo.setChunkForced(cx, cz, false);
        }
    }

    private static Entity move(Entity entity, ServerLevel to, Vec3 at) {
        return entity.changeDimension(to, new ITeleporter() {
            @Override
            public Entity placeEntity(Entity e, ServerLevel current, ServerLevel dest, float yaw, Function<Boolean, Entity> reposition) {
                return reposition.apply(false);
            }

            @Override
            public PortalInfo getPortalInfo(Entity e, ServerLevel dest, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(at, Vec3.ZERO, e.getYRot(), e.getXRot());
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel source, ServerLevel dest) {
                return false;
            }
        });
    }

    private static int freeSlot() {
        for (int s = 0; s < LIMBO_SLOTS; s++) {
            final int slot = s;
            if (EXILES.stream().noneMatch(e -> e.slot() == slot)) return s;
        }
        return -1;
    }

    private static BlockPos cell(int slot) {
        return new BlockPos(LIMBO_X - slot * LIMBO_SPACING, LIMBO_Y, LIMBO_Z);
    }

    /** A hollow membrane box around the cell: 5 wide, 6 tall, room for most things. */
    private static void cage(ServerLevel limbo, BlockPos at) {
        BlockState m = ModBlocks.FOLD_MEMBRANE.get().defaultBlockState();
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 4; y++) {
                for (int z = -2; z <= 2; z++) {
                    boolean shell = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 4;
                    BlockPos p = at.offset(x, y, z);
                    if (shell && limbo.getBlockState(p).isAir()) limbo.setBlock(p, m, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static void puff(ServerLevel level, Vec3 at, float height) {
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + height * 0.5, at.z, 30, 0.3, height * 0.4, 0.3, 0.06);
        com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 0.8f, 1.4f);
    }
}
