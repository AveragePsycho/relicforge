package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.UndoingCalamity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Undoing (rf127, core.rank.UndoingCalamity). The world only remembers while it might be asked to: around any player
 * whose core holds an Undoing relic, a recorder keeps the last {@link UndoingCalamity#MAX_SECONDS} seconds of block
 * changes (broken, placed, blown up) and every creature's place and health. Unleashed, it plays that back
 * backwards over {@code wind} ticks within the radius: blocks come back (or vanish) newest first and creatures walk
 * backwards along their own paths, then their health is put back as it was. The dead stay dead; block entities and
 * ores aren't restored (no free loot), and every block goes through the caster's right to change it. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Undoing {
    private Undoing() {}

    /** Ticks between snapshots of where creatures are; how far round a watcher the recorder looks. */
    static final int SNAP_EVERY = 4;
    static final double WATCH = 48;
    static final int KEEP = UndoingCalamity.MAX_SECONDS * 20 + 40;

    record Change(BlockPos pos, BlockState before, BlockState after, long tick) {}

    record Snap(long tick, Vec3 pos, float yRot, float health) {}

    static final class Log {
        final Deque<Change> blocks = new ArrayDeque<>();
        final Map<UUID, Deque<Snap>> creatures = new HashMap<>();
        final List<Vec3> watchers = new ArrayList<>();
    }

    private static final Map<ResourceKey<Level>, Log> LOGS = new HashMap<>();
    private static boolean rewinding;

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        Log log = LOGS.get(p.level().dimension());
        ServerLevel level = ctx.level();
        Vec3 centre = p.position();
        double radius = c.num("radius", 24);
        int wind = Math.max(10, c.integer("wind", 40));
        long now = level.getGameTime();
        long back = Math.min(UndoingCalamity.MAX_SECONDS, c.integer("seconds", 8)) * 20L;
        long from = now - back;
        List<Change> changes = new ArrayList<>();
        Map<UUID, List<Snap>> paths = new HashMap<>();
        if (log != null) {
            for (Change ch : log.blocks) {
                if (ch.tick() >= from && Vec3.atCenterOf(ch.pos()).distanceToSqr(centre) <= radius * radius) changes.add(ch);
            }
            changes.sort((a, b) -> Long.compare(b.tick(), a.tick())); // newest first
            for (Map.Entry<UUID, Deque<Snap>> e : log.creatures.entrySet()) {
                List<Snap> path = new ArrayList<>();
                for (Snap s : e.getValue()) if (s.tick() >= from - SNAP_EVERY) path.add(s);
                if (!path.isEmpty()) paths.put(e.getKey(), path);
            }
        }
        Visuals.send(level, VfxPacket.Kind.UNDOING, ctx.genome(), centre, Vec3.ZERO, (float) radius, wind);
        RelicSounds.play(level, centre.x, centre.y, centre.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 2.0f, 0.5f);
        RelicSounds.play(level, centre.x, centre.y, centre.z, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.5f, 2.0f);
        for (int k = 1; k <= wind; k++) {
            final int step = k;
            final long until = now - Math.round(back * (step / (double) wind));
            RelicScheduler.later(step, () -> playBack(ctx, p, level, centre, radius, changes, paths, until, step == wind, from));
        }
        RelicScheduler.later(wind + 1, () -> CalamityService.ended(p, ctx.genome()));
        return true;
    };

    /** One step of the rewind: undoes every change made after {@code until}, and puts creatures where they were then. */
    private static void playBack(CastContext ctx, ServerPlayer caster, ServerLevel level, Vec3 centre, double radius, List<Change> changes,
                                 Map<UUID, List<Snap>> paths, long until, boolean last, long from) {
        rewinding = true;
        try {
            int shown = 0;
            for (Iterator<Change> it = changes.iterator(); it.hasNext(); ) {
                Change ch = it.next();
                if (ch.tick() < until) break;
                it.remove();
                if (!restorable(level, caster, ch)) continue;
                level.setBlock(ch.pos(), ch.before(), 3);
                if (shown++ < 4) {
                    Visuals.send(level, VfxPacket.Kind.UNDOING, ctx.genome(), Vec3.atCenterOf(ch.pos()), Vec3.ZERO, 0,
                            -1 - Block.getId(ch.before().isAir() ? ch.after() : ch.before()));
                }
            }
        } finally {
            rewinding = false;
        }
        AABB box = new AABB(centre, centre).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (e.position().distanceToSqr(centre) > radius * radius) continue;
            if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
            // Another player is pulled back (and their health set) only where the caster may fight them.
            if (e instanceof Player pl && pl != caster && !com.jams.relicforge.support.Allies.pvp(caster, pl)) continue;
            List<Snap> path = paths.get(e.getUUID());
            if (path == null) continue;
            Snap at = path.get(0);
            for (Snap s : path) if (s.tick() <= until) at = s; // the last place it was at or before then
            e.teleportTo(at.pos().x, at.pos().y, at.pos().z);
            e.setYRot(at.yRot());
            e.setDeltaMovement(Vec3.ZERO);
            e.fallDistance = 0;
            e.hurtMarked = true;
            if (last) {
                Snap first = path.get(0);
                for (Snap s : path) if (s.tick() <= from) first = s;
                e.setHealth(Math.min(e.getMaxHealth(), Math.max(1, first.health())));
                e.clearFire();
            }
        }
    }

    private static boolean restorable(ServerLevel level, ServerPlayer caster, Change ch) {
        if (!level.isLoaded(ch.pos()) || !level.mayInteract(caster, ch.pos()) || !caster.mayBuild()) return false;
        if (ch.before().hasBlockEntity() || ch.before().is(Tags.Blocks.ORES)) return false;
        // Only if it is still what the change left (nothing changed it again since).
        return level.getBlockState(ch.pos()).getBlock() == ch.after().getBlock();
    }

    // --- the recorder ------------------------------------------------------------------------------

    private static boolean watched(Level level, BlockPos pos) {
        Log log = LOGS.get(level.dimension());
        if (log == null || log.watchers.isEmpty()) return false;
        Vec3 c = Vec3.atCenterOf(pos);
        for (Vec3 w : log.watchers) if (w.distanceToSqr(c) <= WATCH * WATCH) return true;
        return false;
    }

    private static void record(Level level, BlockPos pos, BlockState before, BlockState after) {
        if (rewinding || level.isClientSide() || !watched(level, pos)) return;
        LOGS.get(level.dimension()).blocks.addLast(new Change(pos.immutable(), before, after, level.getGameTime()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof Level level)) return;
        record(level, event.getPos(), event.getState(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof Level level)) return;
        record(level, event.getPos(), event.getBlockSnapshot().getReplacedBlock(), event.getPlacedBlock());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExplode(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (level.isClientSide()) return;
        for (BlockPos pos : event.getAffectedBlocks()) {
            BlockState s = level.getBlockState(pos);
            if (!s.isAir()) record(level, pos, s, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long tick = server.getTickCount();
        if (tick % 20 == 0) findWatchers(server);
        if (tick % SNAP_EVERY != 0 || LOGS.isEmpty()) return;
        for (ServerLevel level : server.getAllLevels()) {
            Log log = LOGS.get(level.dimension());
            if (log == null) continue;
            long now = level.getGameTime();
            while (!log.blocks.isEmpty() && now - log.blocks.peekFirst().tick() > KEEP) log.blocks.pollFirst();
            if (log.watchers.isEmpty()) {
                if (log.blocks.isEmpty()) log.creatures.clear();
                continue;
            }
            java.util.Set<UUID> seen = new java.util.HashSet<>();
            for (Vec3 w : log.watchers) {
                for (Entity e : level.getEntities((Entity) null, new AABB(w, w).inflate(WATCH), en -> en instanceof LivingEntity)) {
                    if (!seen.add(e.getUUID())) continue;
                    LivingEntity le = (LivingEntity) e;
                    Deque<Snap> path = log.creatures.computeIfAbsent(e.getUUID(), k -> new ArrayDeque<>());
                    path.addLast(new Snap(now, e.position(), e.getYRot(), le.getHealth()));
                    while (!path.isEmpty() && now - path.peekFirst().tick() > KEEP) path.pollFirst();
                }
            }
            log.creatures.entrySet().removeIf(en -> en.getValue().isEmpty() || now - en.getValue().peekLast().tick() > KEEP);
        }
    }

    /** Every second: who carries an Undoing relic, so the recorder knows where to listen. */
    private static void findWatchers(net.minecraft.server.MinecraftServer server) {
        for (Log log : LOGS.values()) log.watchers.clear();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean holds = SpatialCore.get(p).map(core -> {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g != null && g.rank().hasCalamity() && UndoingCalamity.ID.equals(g.rank().calamity().kind())) return true;
                }
                return false;
            }).orElse(false);
            if (holds) LOGS.computeIfAbsent(p.level().dimension(), k -> new Log()).watchers.add(p.position());
        }
        LOGS.entrySet().removeIf(e -> e.getValue().watchers.isEmpty() && e.getValue().blocks.isEmpty() && e.getValue().creatures.isEmpty());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LOGS.clear();
    }
}
