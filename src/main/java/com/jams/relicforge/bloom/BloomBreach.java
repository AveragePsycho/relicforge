package com.jams.relicforge.bloom;

import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.horde.WallBreaker;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * A hunting Bloomed goes through windows (Jams 2026-12-16): in a Bloom city its paths may run through weak blocks (the
 * horde's list: glass, wooden doors, fences, leaves, wool, boards), it bashes the next one on its path open, and a prey
 * it sees through glass close by gets a lunge that bursts through. Never in settled or protected chunks, never outside
 * a city, and a few breaks a chunk a second at most however many come.
 *
 * <p>Cheap by design: nothing runs without a target; the path rule is one block lookup per path block already being
 * read; the bash looks at two path nodes every 4 ticks; the lunge check is two short block walks every 4 ticks.
 */
public final class BloomBreach {
    private BloomBreach() {}

    /** Path cost of going through a weak block (a step on open ground is 1): a short way round is still taken. */
    public static final float PATH_COST = 8f;
    /** How often it thinks about bashing or lunging, in ticks. */
    static final int EVERY = 4;
    /** Breaks per chunk per second, across every Bloomed there. */
    static final int CHUNK_CAP = 4;
    /** Lunge through glass: range, cooldown, weak blocks it may burst through at most. */
    static final double LUNGE_MIN = 2.0, LUNGE_MAX = 7.0;
    static final int LUNGE_COOL = 100, LUNGE_MAX_BLOCKS = 6;

    /** Per body: lunge cooldown. */
    public static final class State {
        int lungeCool;
    }

    /** Per level: the strain on blocks being bashed, and breaks this second per chunk. */
    private static final class Yard {
        final WallBreaker breaker = new WallBreaker();
        long last = Long.MIN_VALUE, second = -1;
        final Map<Long, Integer> breaks = new HashMap<>();

        void catchUp(long now) {
            if (last == Long.MIN_VALUE) last = now;
            for (int i = 0, n = (int) Math.min(now - last, 200); i < n; i++) breaker.tick();
            last = now;
            long s = now / 20;
            if (s != second) { second = s; breaks.clear(); }
        }
    }

    private static final Map<ResourceKey<Level>, Yard> YARDS = new HashMap<>();

    private static Yard yard(ServerLevel level) {
        Yard y = YARDS.computeIfAbsent(level.dimension(), k -> new Yard());
        y.catchUp(level.getGameTime());
        return y;
    }

    // ---------------------------------------------------------------------------------------------- path rule

    /** The level whose weak blocks this mob's next path may run through, or null for none (SqueezeNavigation). */
    @Nullable
    public static ServerLevel paths(Mob mob) {
        if (!(mob instanceof BloomedFacsimile) || mob.getTarget() == null || !(mob.level() instanceof ServerLevel sl)) return null;
        return city(sl, mob.blockPosition()) ? sl : null;
    }

    /** A Bloom city (or the horde test yard, which stands in for one). */
    static boolean city(ServerLevel level, BlockPos pos) {
        return CityBiomes.city(level, pos) || HordeService.inYard(level, pos);
    }

    /** Whether a Bloomed may break this block here: weak, in a city chunk that isn't settled. */
    public static boolean breakable(ServerLevel level, BlockState s, BlockPos pos) {
        return !s.isAir() && HordeService.Instance.weak(s) && !PlacedBlocks.get(level).settled(pos);
    }

    /** How much bashing a block takes (one bash of a Turned body is 2, Rooted 3, Fruiting 4). */
    static float toughness(BlockState s) {
        if (s.is(ModBlocks.BARRICADE_BOARDS.get())) return 36;
        if (s.getSoundType() == SoundType.GLASS) return 4;
        if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.WOOL)) return 6;
        return 12; // wooden doors, trapdoors, fences, gates
    }

    // ---------------------------------------------------------------------------------------------- each tick

    public static void tick(BloomedFacsimile b, State st) {
        if (st.lungeCool > 0) st.lungeCool--;
        if ((b.tickCount + b.getId()) % EVERY != 0) return;
        LivingEntity t = b.getTarget();
        if (t == null || !t.isAlive() || !(b.level() instanceof ServerLevel level)) return;
        if (b.goreDown() || b.moves().busy() || b.isPassenger()) return;
        if (!city(level, b.blockPosition())) return;
        if (st.lungeCool <= 0 && lunge(level, b, t, st)) return;
        BlockPos pos = nextWeak(level, b);
        if (pos != null) bash(level, b, pos);
    }

    /** The weak block in its way: on the next nodes of its path, or right in front of it when it's walked into one. */
    @Nullable
    private static BlockPos nextWeak(ServerLevel level, BloomedFacsimile b) {
        Path p = b.getNavigation().getPath();
        if (p != null && !p.isDone()) {
            for (int i = p.getNextNodeIndex(), end = Math.min(p.getNodeCount(), i + 2); i < end; i++) {
                Node n = p.getNode(i);
                if (b.distanceToSqr(n.x + 0.5, b.getY(), n.z + 0.5) > 2.6 * 2.6) break;
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos at = new BlockPos(n.x, n.y + dy, n.z);
                    if (breakable(level, level.getBlockState(at), at)) return at;
                }
            }
        }
        if (b.horizontalCollision) {
            Vec3 f = Vec3.directionFromRotation(0, b.getYRot());
            BlockPos ahead = BlockPos.containing(b.getX() + f.x * (b.getBbWidth() / 2 + 0.4), b.getY() + 0.2, b.getZ() + f.z * (b.getBbWidth() / 2 + 0.4));
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos at = ahead.above(dy);
                if (breakable(level, level.getBlockState(at), at)) return at;
            }
        }
        return null;
    }

    private static int blows(BloomedFacsimile b) {
        BloomKind k = b.kind();
        return 1 + Mth.clamp(k.stage(), 1, 3); // Turned 2, Rooted 3, Fruiting 4
    }

    private static void bash(ServerLevel level, BloomedFacsimile b, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        b.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        b.swing(InteractionHand.MAIN_HAND);
        Yard y = yard(level);
        int blow = blows(b);
        float tough = toughness(s);
        SoundType sound = s.getSoundType();
        level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, 0.9f, 0.6f + level.random.nextFloat() * 0.2f);
        if (!y.breaker.push(pos.getX(), pos.getY(), pos.getZ(), blow * blow, tough)) {
            // The block cracks as it gives (the vanilla crack overlay, one per bashing body).
            float share = y.breaker.strain(pos.getX(), pos.getY(), pos.getZ()) / tough;
            level.destroyBlockProgress(b.getId(), pos, Mth.clamp((int) (share * 10), 0, 9));
            return;
        }
        level.destroyBlockProgress(b.getId(), pos, -1);
        breakOne(level, b, pos, y, CHUNK_CAP);
    }

    private static long chunkOf(BlockPos p) {
        return net.minecraft.world.level.ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4);
    }

    /** Breaks one block if the chunk's cap and the protection rules allow it. */
    private static boolean breakOne(ServerLevel level, Mob b, BlockPos pos, Yard y, int cap) {
        long chunk = chunkOf(pos);
        int done = y.breaks.getOrDefault(chunk, 0);
        if (done >= cap) return false;
        BlockState s = level.getBlockState(pos);
        if (!breakable(level, s, pos) || !Casters.mayEdit(level, null, pos, null)) return false;
        y.breaks.put(chunk, done + 1);
        boolean glass = s.getSoundType() == SoundType.GLASS;
        level.destroyBlock(pos, false, b);
        // H5-style: breaking glass carries; a splintered door less so.
        HordeService.noise(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, glass ? 24 : 16, glass ? 0.5f : 0.35f, true);
        return true;
    }

    // ---------------------------------------------------------------------------------------------- the lunge

    /** Prey seen through glass close by: it bursts through at them. True if it went. */
    private static boolean lunge(ServerLevel level, BloomedFacsimile b, LivingEntity t, State st) {
        if (!b.onGround()) return false;
        double d = b.distanceTo(t);
        if (d < LUNGE_MIN || d > LUNGE_MAX || Math.abs(t.getY() - b.getY()) > 1.5) return false;
        Set<BlockPos> in = new LinkedHashSet<>();
        if (!walk(level, b.getEyePosition(), t.getEyePosition(), in)) return false;
        if (!walk(level, b.position().add(0, 0.6, 0), t.position().add(0, 0.6, 0), in)) return false;
        if (in.isEmpty() || in.size() > LUNGE_MAX_BLOCKS) return false;
        Yard y = yard(level);
        // The lunge may go two past the chunk's cap: one burst through one window.
        Map<Long, Integer> need = new HashMap<>();
        for (BlockPos p : in) need.merge(chunkOf(p), 1, Integer::sum);
        for (Map.Entry<Long, Integer> e : need.entrySet())
            if (y.breaks.getOrDefault(e.getKey(), 0) + e.getValue() > CHUNK_CAP + 2) return false;
        for (BlockPos p : in) breakOne(level, b, p, y, CHUNK_CAP + 2);
        Vec3 to = t.position().subtract(b.position());
        Vec3 flat = new Vec3(to.x, 0, to.z).normalize();
        float yaw = (float) (Mth.atan2(flat.z, flat.x) * Mth.RAD_TO_DEG) - 90f;
        b.setYRot(yaw);
        b.yBodyRot = yaw;
        b.yHeadRot = yaw;
        b.setDeltaMovement(flat.scale(0.85).add(0, 0.32, 0));
        b.hurtMarked = true;
        b.swing(InteractionHand.MAIN_HAND);
        com.jams.relicforge.bloom.dress.BloomVoices.say(b, "attack");
        st.lungeCool = LUNGE_COOL;
        return true;
    }

    /**
     * Walks the blocks on a line; collects the solid ones. False when one isn't breakable, one is beyond the first 4
     * blocks of the way (it bursts through a window, not into the house next door), or nothing was in the way.
     */
    private static boolean walk(ServerLevel level, Vec3 from, Vec3 to, Set<BlockPos> into) {
        Vec3 step = to.subtract(from);
        double len = step.length();
        if (len < 1e-3) return false;
        int n = (int) Math.ceil(len / 0.3);
        BlockPos last = null;
        boolean any = false;
        for (int i = 1; i < n; i++) {
            Vec3 at = from.add(step.scale(i / (double) n));
            BlockPos p = BlockPos.containing(at);
            if (p.equals(last)) continue;
            last = p;
            BlockState s = level.getBlockState(p);
            if (s.getCollisionShape(level, p).isEmpty()) continue;
            if (!breakable(level, s, p) || i * len / n > 4.0) return false;
            into.add(p.immutable());
            any = true;
        }
        return any || !into.isEmpty();
    }
}
