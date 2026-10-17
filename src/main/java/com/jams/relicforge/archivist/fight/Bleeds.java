package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BackroomsPalette;
import com.jams.relicforge.core.archivist.fight.Bleed;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.core.archivist.fight.Slab;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.dome.Dome;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bleeds (Act 1): Backrooms levels spilling out into the dish, a storey of a level laid across whatever is in the way.
 * Tongues run in from the cracks in the wall (Hotel corridors across plains, the Pool Rooms flooding a valley, Parkade
 * ramps rising out of a forest); pools open in the floors of craters. They grow a little at a time, every block into
 * the journal. Their rims are broken off short, walls standing a block or two, as if the level had spilled.
 *
 * <p>The storey is the level's own plan ({@link LevelPlan}), drawn at the same x and z as in its dimension, so a
 * bleed is a real piece of that level; its floor follows the ground in steps, never more than two blocks a step.
 */
final class Bleeds {
    private Bleeds() {}

    /** A step along a tongue, for its floor's height. */
    static final int STEP = 4;
    /** How far below a bleed's floor it fills a dip with the level's filler, at most. */
    static final int FILL = 10;
    /** One growth step in this many brings a Facsimile out with it, up to a few round each bleed's leading edge. */
    static final int FACSIMILE_EVERY = 10, FACSIMILES = 4;

    /** Each bleed's storey, and the level's tiles for the chunks it last touched (worked out once, not every step). */
    private static final Map<Integer, Slab> SLABS = new HashMap<>();
    private static final Map<Key, int[]> TILES = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, int[]> e) {
            return size() > 96;
        }
    };

    private record Key(int run, long chunk) {}

    static void clear() {
        SLABS.clear();
        TILES.clear();
    }

    static void start(FightData d, Bleed b, int base) {
        FightData.Run r = new FightData.Run();
        r.id = d.id();
        r.bleed = b;
        if (base != Integer.MIN_VALUE) r.base.put(0, base);
        d.runs.add(r);
        d.setDirty();
    }

    /** Grows every bleed a little (every {@link Pace#BLEED_EVERY} ticks), and lays any chunk it was waiting on. */
    static void tick(ServerLevel level, FightData d) {
        boolean grow = d.clock % Pace.BLEED_EVERY == 0;
        for (FightData.Run r : d.runs) {
            LevelPlan plan = BackroomsLevels.plan(r.bleed.level());
            if (plan == null) continue;
            if (!r.waiting.isEmpty()) {
                var it = r.waiting.iterator();
                while (it.hasNext()) {
                    long c = it.next();
                    if (!level.hasChunk(ChunkPos.getX(c), ChunkPos.getZ(c))) continue;
                    it.remove();
                    lay(level, r, plan, -1, r.reached, c);
                    d.setDirty();
                    break; // a chunk a tick
                }
            }
            if (grow && !r.grown()) {
                double from = r.reached, to = Math.min(r.bleed.length(), from + (r.bleed.kind() == Bleed.POOL ? 1 : Pace.BLEED_STEP));
                lay(level, r, plan, from, to, Long.MIN_VALUE);
                r.reached = to;
                d.setDirty();
                if (level.getRandom().nextInt(FACSIMILE_EVERY) == 0) facsimile(level, r);
            }
        }
    }

    /**
     * Lays the columns of a bleed that lie between {@code from} and {@code to} along it (or, with {@code onlyChunk},
     * every column it has reached in that chunk).
     */
    static void lay(ServerLevel level, FightData.Run r, LevelPlan plan, double from, double to, long onlyChunk) {
        Bleed b = r.bleed;
        int[] box;
        if (onlyChunk != Long.MIN_VALUE) {
            int cx = ChunkPos.getX(onlyChunk), cz = ChunkPos.getZ(onlyChunk);
            box = new int[]{cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15};
        } else {
            box = b.box(from, to);
        }
        Slab slab = SLABS.computeIfAbsent(r.id, k -> Slab.of(plan, (int) Math.floor(b.ox()), (int) Math.floor(b.oz()), Epochs.NONE));
        List<BlockPos> homes = Ground.homes(level);
        java.util.Map<Long, Boolean> spared = new java.util.HashMap<>();
        for (int x = box[0]; x <= box[2]; x++) {
            for (int z = box[1]; z <= box[3]; z++) {
                // only what this step newly reaches (a pool's ragged rim reaches a column at its own distance)
                if (onlyChunk == Long.MIN_VALUE && b.inside(x, z, from) < 1) continue;
                double along = b.along(x, z);
                double inside = b.inside(x, z, to);
                if (inside >= 1) continue;
                long c = Ground.chunk(x, z);
                if (!level.hasChunk(ChunkPos.getX(c), ChunkPos.getZ(c))) {
                    r.waiting.add(c);
                    continue;
                }
                if (!spare(homes, x, z)) continue;
                // a chunk full of chests and machines is someone's base: the bleed goes round it, as takings do
                boolean open = spared.computeIfAbsent(c, k -> Ground.spare(level, new int[]{ChunkPos.getX(k) << 4, ChunkPos.getZ(k) << 4,
                        (ChunkPos.getX(k) << 4) + 15, (ChunkPos.getZ(k) << 4) + 15}, List.of()));
                if (!open) continue;
                int[] chunkTiles = TILES.computeIfAbsent(new Key(r.id, c), k -> tiles(plan, c, slab));
                column(level, r, slab, chunkTiles, x, z, along, inside);
            }
        }
    }

    private static boolean spare(List<BlockPos> homes, int x, int z) {
        for (BlockPos h : homes) if (Math.abs(h.getX() - x) < Ground.HOME / 2 && Math.abs(h.getZ() - z) < Ground.HOME / 2) return false;
        return true;
    }

    /** A chunk's worth of the level's storey: 16 x 16 columns of {@link Slab#height} tiles plus the block under. */
    private static int[] tiles(LevelPlan plan, long chunk, Slab slab) {
        int h = slab.height() + 1;
        int[] out = new int[16 * 16 * h];
        int x0 = ChunkPos.getX(chunk) << 4, z0 = ChunkPos.getZ(chunk) << 4;
        int lo = slab.floor() - 1;
        plan.fill(x0, z0, 16, 16, Epochs.NONE, (x, y, z, tile) -> {
            int dy = y - lo;
            if (dy < 0 || dy >= h) return;
            out[((z - z0) * 16 + (x - x0)) * h + dy] = tile;
        });
        return out;
    }

    /** One column: the level's storey from its floor up, broken off short at the rim, a dip under it filled. */
    private static void column(ServerLevel level, FightData.Run r, Slab slab, int[] tiles, int x, int z, double along, double inside) {
        int base = base(level, r, along, x, z);
        int h = slab.height() + 1;
        int o = ((z & 15) * 16 + (x & 15)) * h;
        int ruin = r.bleed.ruinHeight(x, z, inside);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // the storey: floor block at base, the block under it below, the ceiling at the top
        for (int dy = 0; dy < h; dy++) {
            int up = dy - 1; // blocks above the floor block
            if (up > ruin) break;
            int y = base - 1 + dy;
            p.set(x, y, z);
            BlockState here = level.getBlockState(p);
            if (here.hasBlockEntity()) continue;
            int tile = tiles[o + dy];
            if (dy == 0 && Tile.kind(tile) == Tile.AIR) tile = Tile.FILLER;
            FightBlocks.set(level, p, BackroomsPalette.state(tile));
        }
        // the ground it spilled over: a dip filled to meet it
        BlockState filler = BackroomsPalette.state(Tile.FILLER);
        for (int y = base - 2; y > base - 2 - FILL; y--) {
            p.set(x, y, z);
            BlockState here = level.getBlockState(p);
            if (!here.isAir() && !here.canBeReplaced()) break;
            FightBlocks.set(level, p, filler);
        }
    }

    /** Its residents come with it: a Facsimile steps out onto the bleed's floor near its leading edge. */
    private static void facsimile(ServerLevel level, FightData.Run r) {
        Bleed b = r.bleed;
        double t = Math.max(0, r.reached - 6);
        int x, z;
        if (b.kind() == Bleed.POOL) {
            double a = level.getRandom().nextDouble() * Math.PI * 2;
            x = (int) Math.floor(b.ox() + Math.cos(a) * t * 0.6);
            z = (int) Math.floor(b.oz() + Math.sin(a) * t * 0.6);
        } else {
            x = (int) Math.floor(b.ox() - Math.cos(b.angle()) * t);
            z = (int) Math.floor(b.oz() - Math.sin(b.angle()) * t);
        }
        if (!Ground.loaded(level, x, z) || b.inside(x, z, r.reached) >= 0.7) return;
        BlockPos at = new BlockPos(x, base(level, r, b.along(x, z), x, z) + 1, z);
        if (level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(at).inflate(48), FightBlocks::marked).size() >= FACSIMILES) return;
        com.jams.relicforge.entity.Facsimile f = com.jams.relicforge.registry.ModEntities.FACSIMILE.get().create(level);
        if (f == null) return;
        f.moveTo(x + 0.5, at.getY(), z + 0.5, level.getRandom().nextFloat() * 360, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), net.minecraft.world.entity.MobSpawnType.EVENT, null, null);
        if (!level.noCollision(f)) {
            f.discard();
            return;
        }
        f.setPersistenceRequired();
        level.addFreshEntityWithPassengers(FightBlocks.mark(f));
    }

    /** The floor's height where a column is: by steps along a tongue, following the ground; a pool's is flat. */
    private static int base(ServerLevel level, FightData.Run r, double along, int x, int z) {
        Bleed b = r.bleed;
        if (b.kind() == Bleed.POOL) return r.base.getOrDefault(0, Ground.surface(level, x, z));
        int step = Math.max(0, (int) Math.floor(along / STEP));
        Integer known = r.base.get(step);
        if (known != null) return known;
        // the ground is sampled on the middle line at each step, so every column of a step agrees on it
        int[] at = b.centre((step + 0.5) * STEP);
        int ground = Ground.loaded(level, at[0], at[1]) ? Ground.surface(level, at[0], at[1]) : Ground.surface(level, x, z);
        int prev = step == 0 ? (Dome.wall() ? Dome.APRON_Y - 1 : ground) : base(level, r, (step - 1) * STEP, x, z);
        int y = step == 0 ? prev : Math.max(prev - 2, Math.min(prev + 2, ground));
        r.base.put(step, y);
        return y;
    }
}
