package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.juice.Juice;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One guard for the item frames on every formed grand work (audit 2026-10-25 P2; lifted from the Engine's rf Jams 8A
 * guard): the cores, relics, badges, ingots and lenses a work reads hang in plain frames, so each cycle a formed grand
 * work holds the box round its blocks for its carver. Inside it, only the carver's side ({@link WorksAllies}) may take
 * from, turn or punch a frame, or break the block a frame hangs on; shots and blasts leave the frames be.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksFrames {
    private WorksFrames() {}

    /** How long a hold lasts past its cycle, in ticks: a few cycles, so one missed cycle doesn't drop the guard. */
    private static final long HOLD = 3L * com.jams.relicforge.core.rune.works.WorksRules.CYCLE_TICKS;

    private record Hold(AABB box, UUID owner, long until) {}

    /** Each formed grand work's box, by dimension and keystone. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Hold>> HELD = new HashMap<>();

    /** A formed grand work at {@code key} holds the frames in {@code box} for {@code owner} for a few cycles. */
    static void hold(ServerLevel level, BlockPos key, AABB box, UUID owner, long now) {
        Map<BlockPos, Hold> m = HELD.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        m.put(key.immutable(), new Hold(box, owner, now + HOLD));
        if (now % 600 == 0) m.values().removeIf(h -> h.until < now);
    }

    /** The carver whose work holds {@code at}, or null. */
    @Nullable
    private static UUID holder(Level level, double x, double y, double z) {
        Map<BlockPos, Hold> m = HELD.get(level.dimension());
        if (m == null || m.isEmpty()) return null;
        long now = level.getGameTime();
        for (Hold h : m.values()) if (h.until >= now && h.box.contains(x, y, z)) return h.owner;
        return null;
    }

    /** Whether {@code who} (a player, a shooter, a blast's cause, or nobody) is kept off frame {@code f}. */
    static boolean kept(@Nullable Entity who, ItemFrame f) {
        if (!(f.level() instanceof ServerLevel level)) return false;
        UUID owner = holder(level, f.getX(), f.getY(), f.getZ());
        if (owner == null) return false;
        if (who instanceof Player p && p.isCreative()) return false;
        return !WorksAllies.ally(level.getServer(), owner, who);
    }

    private static void refuse(Entity who) {
        if (who instanceof ServerPlayer sp) Juice.sound(sp, "refuse", 1f, 1f);
    }

    @SubscribeEvent
    public static void touched(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof ItemFrame f && kept(event.getEntity(), f)) {
            event.setCanceled(true);
            refuse(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void touchedAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getTarget() instanceof ItemFrame f && kept(event.getEntity(), f)) {
            event.setCanceled(true);
            refuse(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void struck(AttackEntityEvent event) {
        if (event.getTarget() instanceof ItemFrame f && kept(event.getEntity(), f)) {
            event.setCanceled(true);
            refuse(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void shot(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && hit.getEntity() instanceof ItemFrame f
                && kept(event.getProjectile().getOwner(), f)) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
        }
    }

    @SubscribeEvent
    public static void blast(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide) return;
        Entity cause = event.getExplosion().getIndirectSourceEntity();
        event.getAffectedEntities().removeIf(e -> e instanceof ItemFrame f && kept(cause, f));
        // The blocks frames hang on, so they don't drop off a blasted wall.
        Level level = event.getLevel();
        event.getAffectedBlocks().removeIf(p -> holder(level, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) != null
                && !level.getEntitiesOfClass(ItemFrame.class, new AABB(p).inflate(0.6),
                f -> f.getPos().relative(f.getDirection().getOpposite()).equals(p) && kept(cause, f)).isEmpty());
    }

    @SubscribeEvent
    public static void broken(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos p = event.getPos();
        if (holder(level, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) == null) return;
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(p).inflate(0.6))) {
            if (f.getPos().relative(f.getDirection().getOpposite()).equals(p) && !f.getItem().isEmpty() && kept(event.getPlayer(), f)) {
                event.setCanceled(true);
                refuse(event.getPlayer());
                return;
            }
        }
    }

    /** The server stopped: no holds carry into the next world. */
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        HELD.clear();
    }
}
