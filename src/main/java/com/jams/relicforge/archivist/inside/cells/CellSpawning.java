package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ring one's spawners putting out cells (blight/archivist-inside-design.md I4A, I6A, I9A). A spawner wakes when someone
 * inside is within {@link InsideRules#WAKE} of it (by the ring, round the seam) and keeps up to
 * {@link InsideRules#spawnerCap} blighted cells about it (more with more people inside), or
 * {@link InsideRules#GOLD_CAP} gold ones once it's cleansed (its blighted cells turn gold then too), one every
 * {@link InsideRules#SPAWN_EVERY} ticks, the mix from {@link CellMix}. Cells go when nobody is within
 * {@link #DESPAWN}. Also ticks the Swarmers' nets and keeps the count of cells drinking at each well.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CellSpawning {
    private CellSpawning() {}

    /** How far from everyone inside a cell is taken away. */
    public static final double DESPAWN = 128;
    /** The most cells that drink from one well at once. */
    public static final int DRINKERS = 3;

    /** When each spawner (by feature id) may put out its next cell, in server ticks. */
    private static final Map<Integer, Integer> NEXT = new HashMap<>();
    /** Cells that drank at each well (by feature id) this second. */
    private static final Map<Integer, Integer> DRINKING = new HashMap<>();

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CellNets.tick();
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        DRINKING.clear();
        ServerLevel level = Inside.level(server);
        if (level == null) return;
        tick(server, level);
    }

    /** A cell at a well may drink this second while fewer than {@link #DRINKERS} others have. */
    static boolean mayDrink(Feature well) {
        int n = DRINKING.merge(well.id(), 1, Integer::sum);
        return n <= DRINKERS;
    }

    private static void tick(MinecraftServer server, ServerLevel level) {
        // its guardian fell a short while ago: the cells hold back (G7A)
        if (com.jams.relicforge.archivist.inside.Guardians.calm(server, 1)) return;
        List<ServerPlayer> inside = Inside.players(server);
        RingProgress g = Inside.progress(server);
        int spawners = RingPlan.DISTRICTS * RingPlan.SPAWNER_COUNT;
        // what's about each spawner, by kind, and which districts have a blighted Mender
        int[][] have = new int[spawners][CellMix.Kind.values().length];
        boolean[] mender = new boolean[RingPlan.DISTRICTS];
        List<Cell> cells = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Cell c && c.isAlive()) cells.add(c);
        for (Cell c : cells) {
            if (inside.isEmpty() || Inside.near(level, c.getX(), c.getZ(), DESPAWN).isEmpty()) {
                c.discard();
                continue;
            }
            Feature f = c.spawner() < 0 ? null : RingPlan.byId(c.spawner());
            if (f == null || f.kind() != Kind.SPAWNER) continue;
            boolean clean = g.spawnerClean(f.district(), f.index());
            if (clean && !c.gold()) {
                c.setGold(true);
                InsideCues.cellGild(level, c);
            }
            have[slot(f)][c.kind().ordinal()]++;
            if (!c.gold() && c.kind() == CellMix.Kind.MENDER && c.district() >= 0 && c.district() < RingPlan.DISTRICTS) mender[c.district()] = true;
        }
        if (inside.isEmpty()) return;
        int cap = InsideRules.spawnerCap(inside.size()), now = server.getTickCount();
        for (Feature f : RingPlan.features(Kind.SPAWNER)) {
            ServerPlayer near = nearest(f, inside);
            if (near == null) continue;
            boolean clean = g.spawnerClean(f.district(), f.index());
            int[] h = have[slot(f)];
            int total = 0;
            for (int k : h) total += k;
            if (total >= (clean ? InsideRules.GOLD_CAP : cap)) continue;
            Integer next = NEXT.get(f.id());
            if (next != null && now < next && next - now <= InsideRules.SPAWN_EVERY) continue;
            NEXT.put(f.id(), now + InsideRules.SPAWN_EVERY);
            RandomSource r = level.random;
            CellMix.Kind kind = CellMix.next(h, mender[f.district()], clean, r.nextDouble(), r.nextDouble());
            Cell c = spawn(level, f, kind, clean, near.getX());
            if (c != null && kind == CellMix.Kind.MENDER && !clean) mender[f.district()] = true;
        }
    }

    private static int slot(Feature spawner) {
        return spawner.district() * RingPlan.SPAWNER_COUNT + spawner.index();
    }

    /** The nearest player inside within {@link InsideRules#WAKE} of the spawner, by the ring. */
    @Nullable
    private static ServerPlayer nearest(Feature f, List<ServerPlayer> inside) {
        ServerPlayer best = null;
        double bestD = InsideRules.WAKE;
        for (ServerPlayer p : inside) {
            double x = Inside.nearestCopy(f.r() + 0.5, p.getX());
            double d = Math.hypot(x - p.getX(), f.z() + 0.5 - p.getZ());
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Puts out one cell of {@code kind} beside spawner {@code f}, at its copy nearest {@code nearX}, on the floor. */
    @Nullable
    public static Cell spawn(ServerLevel level, Feature f, CellMix.Kind kind, boolean gold, double nearX) {
        Cell c = CellContent.type(kind).create(level);
        if (c == null) return null;
        RandomSource r = level.random;
        double sx = Inside.nearestCopy(f.r() + 0.5, nearX), sz = f.z() + 0.5;
        BlockPos at = null;
        for (int tries = 0; tries < 8 && at == null; tries++) {
            double a = r.nextDouble() * Math.PI * 2, rr = RingPlan.SPAWNER_R + 2 + r.nextDouble() * 3 + c.getBbWidth() * 0.5;
            double x = sx + Math.cos(a) * rr, z = Math.max(-RingPlan.HALF + 3, Math.min(RingPlan.HALF - 3, sz + Math.sin(a) * rr));
            at = floor(level, x, z, c);
        }
        if (at == null) {
            c.discard();
            return null;
        }
        boolean flies = kind == CellMix.Kind.MARKER || kind == CellMix.Kind.MENDER;
        double y = at.getY() + (flies ? 1.5 : 0);
        c.moveTo(at.getX() + 0.5, y, at.getZ() + 0.5, r.nextFloat() * 360f, 0);
        c.setGold(gold);
        c.tag(f.district(), f.id());
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        InsideCues.cellSpawn(level, c, gold ? InsideCues.GOLD : InsideCues.BLIGHT);
        level.playSound(null, at, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.HOSTILE, 1.2f, kind == CellMix.Kind.ENGULFER ? 0.4f : 1.0f);
        return c;
    }

    /**
     * A burst cyst lets a blighted cell of {@code kind} out on the floor near (x, z) (ring one's flesh, G3A): it has no
     * spawner to keep it, and goes when nobody is near. Null if there's no room.
     */
    @Nullable
    public static Cell fromCyst(ServerLevel level, double x, double z, double spread, CellMix.Kind kind, int district) {
        Cell c = CellContent.type(kind).create(level);
        if (c == null) return null;
        RandomSource r = level.random;
        BlockPos at = null;
        for (int tries = 0; tries < 8 && at == null; tries++) {
            double a = r.nextDouble() * Math.PI * 2, rr = spread + 0.5 + r.nextDouble() * 2;
            at = floor(level, x + Math.cos(a) * rr, Math.max(-RingPlan.HALF + 3, Math.min(RingPlan.HALF - 3, z + Math.sin(a) * rr)), c);
        }
        if (at == null) {
            c.discard();
            return null;
        }
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360f, 0);
        c.tag(district, -1);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        InsideCues.cellSpawn(level, c, InsideCues.BLIGHT);
        return c;
    }

    /** How many cyst-born cells (no spawner) are within {@code range} of (x, z). */
    public static int cystBorn(ServerLevel level, double x, double z, double range) {
        int n = 0;
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Cell c && c.isAlive() && c.spawner() < 0 && Math.hypot(c.getX() - x, c.getZ() - z) <= range) n++;
        }
        return n;
    }

    /** Somewhere on the floor at (x, z) with room for {@code c}; null if there's none or it isn't loaded. */
    @Nullable
    private static BlockPos floor(ServerLevel level, double x, double z, Cell c) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.isLoaded(new BlockPos(bx, RingPlan.FLOOR, bz))) return null;
        int room = (int) Math.ceil(c.getBbHeight());
        for (int y = RingPlan.FLOOR + 1; y <= RingPlan.FLOOR + 6; y++) {
            p.set(bx, y, bz);
            if (!level.getBlockState(p.below()).isSolid()) continue;
            boolean clear = true;
            for (int k = 0; k < room && clear; k++) clear = level.getBlockState(p.above(k)).isAir();
            if (!clear) continue;
            BlockPos at = p.immutable();
            c.moveTo(bx + 0.5, y, bz + 0.5);
            if (level.noCollision(c)) return at;
        }
        return null;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        NEXT.clear();
        DRINKING.clear();
        CellNets.clear();
    }
}
