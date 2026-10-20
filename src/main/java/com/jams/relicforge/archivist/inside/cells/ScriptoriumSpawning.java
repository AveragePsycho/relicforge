package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.inside.InsideState;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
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
 * Ring three's quill racks putting out cells (blight/archivist-inside-design.md T3A), as {@link StacksSpawning} does
 * ring two's desks. A rack wakes when someone on ring three is within {@link InsideRules#WAKE} of it (by ring three,
 * round its seam) and keeps up to {@link InsideRules#spawnerCap} cells about it, one every
 * {@link InsideRules#SPAWN_EVERY} ticks, the mix from {@link CellMix#nextScriptorium}: mostly Quills and Redactors, a
 * Lancer, the odd Swarmer. They come out beside the rack's copy nearest whoever woke it, on footing (the pages have gaps
 * between them); Quills in the air over it. A cleansed rack puts out nothing more: its Redactors and Quills crumble, and
 * its Lancers and Swarmers turn gold. Its cells are tagged with the rack ({@link Cell#rack}); ring one's spawning still
 * takes them away when nobody's near.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ScriptoriumSpawning {
    private ScriptoriumSpawning() {}

    /** How high over the page Quills come out. */
    static final int QUILL_UP = 6;

    /** When each rack (by feature id) may put out its next cell, in server ticks. */
    private static final Map<Integer, Integer> NEXT = new HashMap<>();

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        // a quarter second off ring one's spawning and ring two's, so none land on the same tick
        if (server.getTickCount() % 20 != 5) return;
        ServerLevel level = Inside.level(server);
        if (level == null) return;
        tick(server, level);
    }

    /** Ring three's quill rack with feature id {@code id}; null if none. */
    @Nullable
    public static Feature rack(int id) {
        if (id < 0) return null;
        for (Feature f : ScriptoriumPlan.features()) if (f.kind() == Kind.SPAWNER && f.id() == id) return f;
        return null;
    }

    /** Where rack {@code id} stands, at its copy nearest world x {@code x}, on the page; null if there's no such rack. */
    @Nullable
    public static Vec3 rackNear(int id, double x) {
        Feature f = rack(id);
        return f == null ? null : new Vec3(copyNear(f.r(), x), ScriptoriumPlan.STAND, Bands.THREE_Z + f.z() + 0.5);
    }

    /** The middle of ring three's column {@code r} at its copy nearest world x {@code x} (the ring repeats every THREE_LEN). */
    public static double copyNear(int r, double x) {
        int bx = (int) Math.floor(x);
        return bx + ScriptoriumPlan.toward(bx, r) + 0.5;
    }

    /** Whether world (x, z) is in one of ring three's districts whose seal is poured (its cells are weakened there). */
    public static boolean sealedAt(MinecraftServer server, double x, double z) {
        if (Bands.ring(z) != 3) return false;
        int d = ScriptoriumPlan.district(ScriptoriumPlan.wrap((int) Math.floor(x)));
        return InsideState.of(server).three().indexLit[d];
    }

    private static void tick(MinecraftServer server, ServerLevel level) {
        List<ServerPlayer> three = Inside.onRing(server, 3);
        RingProgress g = InsideState.of(server).three();
        Map<Integer, int[]> have = new HashMap<>();
        List<Cell> cells = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Cell c && c.isAlive() && c.rack() >= 0) cells.add(c);
        for (Cell c : cells) {
            Feature f = rack(c.rack());
            if (f == null) continue;
            if (g.spawnerClean(f.district(), f.index())) {
                cleansed(level, c);
                continue;
            }
            have.computeIfAbsent(f.id(), k -> new int[CellMix.Kind.values().length])[c.kind().ordinal()]++;
        }
        if (three.isEmpty()) return;
        int cap = InsideRules.spawnerCap(three.size()), now = server.getTickCount();
        for (Feature f : ScriptoriumPlan.features()) {
            if (f.kind() != Kind.SPAWNER || g.spawnerClean(f.district(), f.index())) continue;
            ServerPlayer near = nearest(f, three);
            if (near == null) continue;
            int[] h = have.computeIfAbsent(f.id(), k -> new int[CellMix.Kind.values().length]);
            int total = 0;
            for (int k : h) total += k;
            if (total >= cap) continue;
            Integer next = NEXT.get(f.id());
            if (next != null && now < next && next - now <= InsideRules.SPAWN_EVERY) continue;
            NEXT.put(f.id(), now + InsideRules.SPAWN_EVERY);
            RandomSource r = level.random;
            CellMix.Kind kind = CellMix.nextScriptorium(h, r.nextDouble(), r.nextDouble());
            Cell c = spawn(level, f, kind, near.getX());
            if (c instanceof Redactor red) red.heading(near.getX() >= c.getX() ? 1 : -1);
        }
    }

    /** Its rack cleansed: a Redactor or Quill crumbles (the rack's own ink); a Lancer or Swarmer turns gold. */
    private static void cleansed(ServerLevel level, Cell c) {
        if (c instanceof Redactor || c instanceof Quill) {
            level.sendParticles(ParticleTypes.SQUID_INK, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(), 24, 0.5, 0.6, 0.5, 0.05);
            level.sendParticles(ParticleTypes.ASH, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(), 30, 0.5, 0.6, 0.5, 0.02);
            level.playSound(null, c.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 1.2f, 0.6f);
            c.discard();
        } else if (!c.gold()) {
            c.setGold(true);
            level.sendParticles(ParticleTypes.WAX_ON, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(), 12, 0.5, 0.5, 0.5, 0.1);
        }
    }

    /** The nearest player on ring three within {@link InsideRules#WAKE} of the rack, by the ring. */
    @Nullable
    private static ServerPlayer nearest(Feature f, List<ServerPlayer> three) {
        ServerPlayer best = null;
        double bestD = InsideRules.WAKE;
        for (ServerPlayer p : three) {
            double x = copyNear(f.r(), p.getX());
            double d = Math.hypot(x - p.getX(), Bands.THREE_Z + f.z() + 0.5 - p.getZ()) + Math.abs(p.getY() - ScriptoriumPlan.STAND);
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Whether world column (x, z) of ring three has footing: the landing, a page, or a quill shaft over a gap. */
    static boolean footing(int x, int z) {
        int r = ScriptoriumPlan.wrap(x);
        return ScriptoriumPlan.footing(ScriptoriumPlan.district(r), ScriptoriumPlan.local(r), z - Bands.THREE_Z);
    }

    /** Puts out one cell of {@code kind} beside rack {@code f}, at its copy nearest {@code nearX}, on footing. */
    @Nullable
    public static Cell spawn(ServerLevel level, Feature f, CellMix.Kind kind, double nearX) {
        Cell c = CellContent.type(kind).create(level);
        if (c == null) return null;
        RandomSource r = level.random;
        int stand = ScriptoriumPlan.STAND;
        double sx = copyNear(f.r(), nearX), sz = Bands.THREE_Z + f.z() + 0.5;
        boolean flies = kind == CellMix.Kind.QUILL, slides = kind == CellMix.Kind.REDACTOR;
        double edge = ScriptoriumPlan.PAGE_HALF - 3 - (slides ? Redactor.HALF : 0);
        BlockPos at = null;
        for (int tries = 0; tries < 12 && at == null; tries++) {
            double a = r.nextDouble() * Math.PI * 2, rr = ScriptoriumPlan.RACK_R + 2 + r.nextDouble() * 3 + c.getBbWidth() * 0.5;
            double x = sx + Math.cos(a) * rr;
            double z = Math.max(Bands.THREE_Z - edge, Math.min(Bands.THREE_Z + edge, sz + Math.sin(a) * rr));
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            if (!footing(bx, bz)) continue;
            // a Redactor slides through anything: it needs only footing; a Quill only air
            if (slides) at = level.isLoaded(new BlockPos(bx, stand, bz)) ? new BlockPos(bx, stand, bz) : null;
            else if (flies) at = air(level, x, stand + QUILL_UP, z, c);
            else at = floor(level, x, stand, z, c);
        }
        if (at == null) {
            c.discard();
            return null;
        }
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360f, 0);
        c.tagRack(f.district(), f.id());
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        level.sendParticles(ParticleTypes.SQUID_INK, c.getX(), c.getY() + c.getBbHeight() * 0.5, c.getZ(),
                14, c.getBbWidth() * 0.4, c.getBbHeight() * 0.4, c.getBbWidth() * 0.4, 0.03);
        level.playSound(null, at, SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.4f, slides ? 0.5f : 1.1f);
        return c;
    }

    /** Somewhere on the page at (x, z), from {@code stand} up a little, with room for {@code c}. */
    @Nullable
    private static BlockPos floor(ServerLevel level, double x, int stand, double z, Cell c) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.isLoaded(new BlockPos(bx, stand, bz))) return null;
        int room = (int) Math.ceil(c.getBbHeight());
        for (int y = stand; y <= stand + 3; y++) {
            p.set(bx, y, bz);
            if (!level.getBlockState(p.below()).isSolid()) continue;
            boolean clear = true;
            for (int k = 0; k < room && clear; k++) clear = level.getBlockState(p.above(k)).isAir();
            if (!clear) continue;
            c.moveTo(bx + 0.5, y, bz + 0.5);
            if (level.noCollision(c)) return p.immutable();
        }
        return null;
    }

    /** Open air at (x, y, z) with room for {@code c} (it flies, so nothing need be under it). */
    @Nullable
    private static BlockPos air(ServerLevel level, double x, int y, double z, Cell c) {
        BlockPos p = BlockPos.containing(x, y, z);
        if (!level.isLoaded(p)) return null;
        c.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        return level.noCollision(c) ? p : null;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        NEXT.clear();
    }
}
