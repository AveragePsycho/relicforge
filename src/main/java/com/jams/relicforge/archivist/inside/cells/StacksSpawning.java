package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.inside.InsideState;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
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
 * Ring two's copying desks putting out cells (blight/archivist-inside-design.md R3A), as {@link CellSpawning} does
 * ring one's spawners. A desk wakes when someone on ring two is within {@link InsideRules#WAKE} of it (by ring two, round
 * its seam) and keeps up to {@link InsideRules#spawnerCap} cells about it, one every {@link InsideRules#SPAWN_EVERY}
 * ticks, the mix from {@link CellMix#nextStacks}: mostly Echoes, a Censor at most, some Lancers and Swarmers. They come
 * out on the desk's own level. A cleansed desk puts out nothing more: its Echoes and Censor crumble, and its Lancers and
 * Swarmers turn gold. Its cells are tagged with the desk ({@link Cell#desk}), never as a ring one spawner; ring one's
 * spawning still takes them away when nobody's near.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StacksSpawning {
    private StacksSpawning() {}

    /** When each desk (by feature id) may put out its next cell, in server ticks. */
    private static final Map<Integer, Integer> NEXT = new HashMap<>();

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        // half a second off ring one's spawning, so the two don't land on the same tick
        if (server.getTickCount() % 20 != 10) return;
        ServerLevel level = Inside.level(server);
        if (level == null) return;
        tick(server, level);
    }

    /** Ring two's desk with feature id {@code id}; null if none. */
    @Nullable
    public static Feature desk(int id) {
        for (Feature f : StacksPlan.features()) if (f.kind() == Kind.SPAWNER && f.id() == id) return f;
        return null;
    }

    private static void tick(MinecraftServer server, ServerLevel level) {
        // its guardian fell a short while ago: the cells hold back (G7A)
        if (com.jams.relicforge.archivist.inside.Guardians.calm(server, 2)) return;
        List<ServerPlayer> two = Inside.onRing(server, 2);
        RingProgress g = InsideState.of(server).stacks();
        Map<Integer, int[]> have = new HashMap<>();
        List<Cell> cells = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Cell c && c.isAlive() && c.desk() >= 0) cells.add(c);
        for (Cell c : cells) {
            Feature f = desk(c.desk());
            if (f == null) continue;
            if (g.spawnerClean(f.district(), f.index())) {
                cleansed(level, c);
                continue;
            }
            have.computeIfAbsent(f.id(), k -> new int[CellMix.Kind.values().length])[c.kind().ordinal()]++;
        }
        if (two.isEmpty()) return;
        int cap = InsideRules.spawnerCap(two.size()), now = server.getTickCount();
        for (Feature f : StacksPlan.features()) {
            if (f.kind() != Kind.SPAWNER || g.spawnerClean(f.district(), f.index())) continue;
            ServerPlayer near = nearest(f, two);
            if (near == null) continue;
            int[] h = have.computeIfAbsent(f.id(), k -> new int[CellMix.Kind.values().length]);
            int total = 0;
            for (int k : h) total += k;
            if (total >= cap) continue;
            Integer next = NEXT.get(f.id());
            if (next != null && now < next && next - now <= InsideRules.SPAWN_EVERY) continue;
            NEXT.put(f.id(), now + InsideRules.SPAWN_EVERY);
            RandomSource r = level.random;
            CellMix.Kind kind = CellMix.nextStacks(h, r.nextDouble(), r.nextDouble());
            Cell c = spawn(level, f, kind, near.getX());
            if (c instanceof Echo e) e.copyOf(two.get(r.nextInt(two.size())));
        }
    }

    /** Its desk cleansed: an Echo or Censor crumbles (there's no gold copy of you); a Lancer or Swarmer turns gold. */
    private static void cleansed(ServerLevel level, Cell c) {
        if (c instanceof Echo || c instanceof Censor) {
            InsideCues.cellCrumble(level, c, false);
            level.playSound(null, c.blockPosition(), ArchivistSounds.TOME, SoundSource.HOSTILE, 1.2f, 0.6f);
            c.discard();
        } else if (!c.gold()) {
            c.setGold(true);
            InsideCues.cellGild(level, c);
        }
    }

    /** The copy of ring two's x {@code r} nearest world x {@code x}. */
    static double nearestCopy(double r, double x) {
        return r + Math.round((x - r) / Bands.TWO_LEN) * (double) Bands.TWO_LEN;
    }

    /** The nearest player on ring two within {@link InsideRules#WAKE} of the desk, by the ring, and on about its level. */
    @Nullable
    private static ServerPlayer nearest(Feature f, List<ServerPlayer> two) {
        ServerPlayer best = null;
        double bestD = InsideRules.WAKE;
        double y = StacksPlan.standY(f);
        for (ServerPlayer p : two) {
            double x = nearestCopy(f.r() + 0.5, p.getX());
            double d = Math.hypot(x - p.getX(), Bands.TWO_Z + f.z() + 0.5 - p.getZ()) + Math.abs(p.getY() - y);
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Puts out one cell of {@code kind} beside desk {@code f}, at its copy nearest {@code nearX}, on its level. */
    @Nullable
    public static Cell spawn(ServerLevel level, Feature f, CellMix.Kind kind, double nearX) {
        Cell c = CellContent.type(kind).create(level);
        if (c == null) return null;
        RandomSource r = level.random;
        int stand = StacksPlan.standY(f);
        double sx = nearestCopy(f.r() + 0.5, nearX), sz = Bands.TWO_Z + f.z() + 0.5;
        boolean hangs = kind == CellMix.Kind.CENSOR;
        BlockPos at = null;
        for (int tries = 0; tries < 10 && at == null; tries++) {
            double a = r.nextDouble() * Math.PI * 2, rr = StacksPlan.DESK_R + 2 + r.nextDouble() * 3 + c.getBbWidth() * 0.5;
            double x = sx + Math.cos(a) * rr;
            double z = Math.max(Bands.TWO_Z - Bands.TWO_HALF + 3, Math.min(Bands.TWO_Z + Bands.TWO_HALF - 3, sz + Math.sin(a) * rr));
            at = hangs ? air(level, x, stand + 3, z, c) : floor(level, x, stand, z, c);
        }
        if (at == null) {
            c.discard();
            return null;
        }
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360f, 0);
        c.tagDesk(f.district(), f.id());
        if (c instanceof Censor censor) censor.post(new Vec3(sx, stand + 3, sz));
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        InsideCues.cellSpawn(level, c, InsideCues.BLIGHT);
        level.playSound(null, at, ArchivistSounds.PAGES, SoundSource.HOSTILE, 1.4f, hangs ? 0.5f : 0.8f);
        return c;
    }

    /**
     * A Censor woken by noise in one of district d's reading rooms (G3A), hanging at about (x, y, z). It's tagged to the
     * district's first uncleansed desk, so it crumbles when that desk is cleansed; a district with every desk cleansed
     * stays quiet (null).
     */
    @Nullable
    public static Cell wakeCensor(ServerLevel level, int d, double x, double y, double z) {
        RingProgress g = InsideState.of(level.getServer()).stacks();
        Feature desk = null;
        for (int i = 0; i < g.SPAWNERS && desk == null; i++) if (!g.spawnerClean(d, i)) desk = StacksPlan.feature(Kind.SPAWNER, d, i);
        if (desk == null) return null;
        Cell c = CellContent.type(CellMix.Kind.CENSOR).create(level);
        if (c == null) return null;
        BlockPos at = null;
        for (int dy = 0; dy <= 3 && at == null; dy++) at = air(level, x, (int) Math.floor(y) - dy, z, c);
        if (at == null) {
            c.discard();
            return null;
        }
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
        c.tagDesk(d, desk.id());
        if (c instanceof Censor censor) censor.post(new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5));
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.MOB_SUMMONED, null, null);
        if (!level.addFreshEntity(c)) return null;
        InsideCues.cellSpawn(level, c, InsideCues.BLIGHT);
        return c;
    }

    /** Somewhere on the floor of the desk's level at (x, z), from {@code stand} up a little, with room for {@code c}. */
    @Nullable
    private static BlockPos floor(ServerLevel level, double x, int stand, double z, Cell c) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.isLoaded(new BlockPos(bx, stand, bz))) return null;
        int room = (int) Math.ceil(c.getBbHeight());
        for (int y = stand; y <= stand + 4; y++) {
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

    /** Open air at (x, y, z) with room for {@code c} (it hangs, so nothing need be under it). */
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
