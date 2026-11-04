package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.fight.Bleed;
import com.jams.relicforge.core.archivist.fight.CoreShape;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Taking (Act 1): an arm lowers somewhere a few hundred blocks from someone, closes on the ground and lifts a core of
 * it out through the tear, roots trailing; the crater stays. Every block goes in the journal and the core's blocks are
 * kept ({@link TakenGround}), and one taking in three leaves the Backrooms showing in the crater's floor. After every
 * third, one of its own arms (the uncorrupted ones) sets an earlier core back down, gently, somewhere else, wrong way
 * up: the clue it's still in there.
 */
final class Takings {
    private Takings() {}

    /** Blocks taken (or set down) per tick, across the work under way. */
    static final int BUDGET = 2000;
    /** How long a taking arm lowers, and a gentle one setting ground down. */
    static final long LOWER = 120, LOWER_GENTLE = 200;
    /** How far from someone an arm reaches in. */
    static final int NEAR = 90, FAR = 420;

    /** A core being taken, column by column. */
    private static final class Work {
        final FightData.Core core;
        final int[] cols; // x, z, top, bottom per column
        final TakenGround.Builder kept;
        int col, y = Integer.MIN_VALUE;

        Work(FightData.Core core, int[] cols, TakenGround.Builder kept) {
            this.core = core;
            this.cols = cols;
            this.kept = kept;
        }
    }

    /** Ground being set down: a kept core, its place, and how far through it. */
    private static final class Setting {
        final TakenGround.Snapshot snap;
        final int x0, y0, z0, height;
        int i;

        Setting(TakenGround.Snapshot snap, int x0, int y0, int z0) {
            this.snap = snap;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.height = snap.height();
        }
    }

    private static final Map<Integer, Work> WORK = new HashMap<>();
    private static final List<Setting> SETTING = new ArrayList<>();

    static void clear() {
        WORK.clear();
        SETTING.clear();
    }

    // ---- starting ---------------------------------------------------------------------------------------------------

    /** Sends an arm down to take ground near someone; false if nowhere would do this time. */
    static boolean begin(ServerLevel level, FightData d, ServerPlayer near, boolean blighted) {
        return begin(level, d, near, blighted, NEAR, FAR);
    }

    /** As above, {@code nearR} to {@code farR} blocks from them (0 to 0: right under them). */
    static boolean begin(ServerLevel level, FightData d, ServerPlayer near, boolean blighted, int nearR, int farR) {
        RandomSource rng = level.getRandom();
        List<BlockPos> homes = Ground.homes(level);
        double scale = Math.min(1, d.taken / (double) Pace.MAX_TAKEN + 0.3);
        for (int tries = 0; tries < 10; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = nearR + rng.nextDouble() * (farR - nearR);
            int cx = (int) Math.floor(near.getX() + Math.cos(a) * r), cz = (int) Math.floor(near.getZ() + Math.sin(a) * r);
            CoreShape shape = CoreShape.pick(cx, cz, rng.nextLong(), scale);
            if (!placeable(level, shape, homes)) continue;
            return begin(level, d, shape, blighted);
        }
        return false;
    }

    /** Whether ground can be taken there now: loaded, inside the dome, nobody's home, not open sea. */
    static boolean placeable(ServerLevel level, CoreShape shape, List<BlockPos> homes) {
        int[] box = shape.box();
        for (int cx = box[0] >> 4; cx <= box[2] >> 4; cx++) for (int cz = box[1] >> 4; cz <= box[3] >> 4; cz++) if (!level.hasChunk(cx, cz)) return false;
        if (!Ground.inside(shape.cx(), shape.cz(), shape.radius() * 2)) return false;
        if (!Ground.spare(level, box, homes)) return false;
        BlockPos mid = new BlockPos(shape.cx(), Ground.top(level, shape.cx(), shape.cz()), shape.cz());
        return level.getFluidState(mid).isEmpty();
    }

    /** Sends an arm down to take this core. */
    static boolean begin(ServerLevel level, FightData d, CoreShape shape, boolean blighted) {
        FightData.Core core = new FightData.Core();
        core.id = d.id();
        core.shape = shape;
        core.surface = Ground.surface(level, shape.cx(), shape.cz());
        core.at = d.clock;
        d.cores.add(core);
        d.taken++;
        d.lastTake = d.clock;
        d.setDirty();
        Arms.reach(level, Arms.TAKE, shape.cx() + 0.5, shape.cz() + 0.5, core.surface, LOWER, blighted, shape.radius(), core.id);
        return true;
    }

    // ---- acting -----------------------------------------------------------------------------------------------------

    /** The arm has closed on the ground: work out the core's columns, tell clients, and start taking it. */
    static void grip(ServerLevel level, FightData d, int coreId) {
        grip(level, d, coreId, false);
    }

    /** {@code again}: a restart cut the taking short, so the ground is half gone and the bottom goes by the core's centre. */
    static void grip(ServerLevel level, FightData d, int coreId, boolean again) {
        FightData.Core core = d.core(coreId);
        if (core == null || core.lifted || WORK.containsKey(coreId)) return;
        CoreShape s = core.shape;
        int[] box = s.box();
        int w = box[2] - box[0] + 1, dd = box[3] - box[1] + 1;
        int[] bottoms = new int[w * dd];
        List<int[]> cols = new ArrayList<>();
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int floor = level.getMinBuildHeight() + 4;
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < dd; j++) {
                int x = box[0] + i, z = box[1] + j;
                bottoms[j * w + i] = Integer.MIN_VALUE;
                int depth = s.depthAt(x, z);
                if (depth <= 0 || !Ground.loaded(level, x, z)) continue;
                int top = Ground.top(level, x, z);
                int ground = again ? core.surface : Math.min(Ground.surface(level, x, z), core.surface + 6);
                int bottom = Math.max(floor, ground - depth + 1);
                if (top < bottom) continue;
                cols.add(new int[]{x, z, top, bottom});
                bottoms[j * w + i] = bottom;
                minY = Math.min(minY, bottom);
                maxY = Math.max(maxY, top);
            }
        }
        if (cols.isEmpty()) {
            core.lifted = true;
            d.setDirty();
            return;
        }
        int[] flat = new int[cols.size() * 4];
        for (int i = 0; i < cols.size(); i++) System.arraycopy(cols.get(i), 0, flat, i * 4, 4);
        WORK.put(coreId, new Work(core, flat, new TakenGround.Builder(box[0], minY, box[1])));
        int[] ints = new int[6 + bottoms.length];
        ints[0] = coreId;
        ints[1] = box[0];
        ints[2] = box[1];
        ints[3] = w;
        ints[4] = dd;
        ints[5] = maxY;
        System.arraycopy(bottoms, 0, ints, 6, bottoms.length);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(new BlockPos(s.cx(), 0, s.cz()))),
                new FightPacket(FightPacket.CAPTURE, ints, new long[0], level.getGameTime(), 0));
        BlockPos mid = new BlockPos(s.cx(), core.surface, s.cz());
        level.playSound(null, mid, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 8, 0.4f);
        level.playSound(null, mid, ArchivistSounds.BURST, SoundSource.HOSTILE, 8, 0.3f);
    }

    /** One of its own arms has brought a core down: set it there, wrong way up. */
    static void setDown(ServerLevel level, FightData d, int coreId, int x, int z) {
        FightData.Core core = d.core(coreId);
        if (core == null) return;
        TakenGround.Snapshot snap = TakenGround.load(level.getServer(), coreId);
        if (snap == null || snap.size() == 0) return;
        int[] box = core.shape.box();
        int w = box[2] - box[0] + 1, dd = box[3] - box[1] + 1;
        int x0 = x - w / 2, z0 = z - dd / 2;
        if (!Ground.loaded(level, x, z)) return;
        // Sunk a little, so the upturned roots sit in the ground and the old surface hangs over it.
        int y0 = Ground.surface(level, x, z) - 4;
        SETTING.add(new Setting(snap, x0, y0, z0));
        level.playSound(null, new BlockPos(x, y0, z), SoundEvents.ROOTED_DIRT_PLACE, SoundSource.HOSTILE, 8, 0.3f);
    }

    /** Picks somewhere for a hill to be set down, near someone, and sends its own arm down there. */
    static void putBack(ServerLevel level, FightData d, ServerPlayer near) {
        FightData.Core core = null;
        for (FightData.Core c : d.cores) if (c.lifted && !c.putBack) { core = c; break; }
        if (core == null) return;
        RandomSource rng = level.getRandom();
        List<BlockPos> homes = Ground.homes(level);
        for (int tries = 0; tries < 10; tries++) {
            double a = rng.nextDouble() * Math.PI * 2, r = NEAR + rng.nextDouble() * (FAR - NEAR);
            int x = (int) Math.floor(near.getX() + Math.cos(a) * r), z = (int) Math.floor(near.getZ() + Math.sin(a) * r);
            CoreShape at = new CoreShape(x, z, core.shape.radius(), core.shape.depth(), core.shape.seed());
            if (!placeable(level, at, homes)) continue;
            core.putBack = true;
            d.setDirty();
            Arms.reach(level, Arms.PUT_BACK, x + 0.5, z + 0.5, Ground.surface(level, x, z), LOWER_GENTLE, false, core.shape.radius(), core.id);
            return;
        }
    }

    // ---- the work, a slice a tick -----------------------------------------------------------------------------------

    static void tick(ServerLevel level, FightData d) {
        int budget = BUDGET;
        var it = WORK.values().iterator();
        while (it.hasNext() && budget > 0) {
            Work w = it.next();
            budget = take(level, w, budget);
            if (w.col * 4 >= w.cols.length) {
                it.remove();
                finish(level, d, w);
            }
        }
        var st = SETTING.iterator();
        while (st.hasNext() && budget > 0) {
            Setting s = st.next();
            budget = set(level, s, budget);
            if (s.i >= s.snap.size()) st.remove();
        }
        // a core whose taking a restart cut short is gripped again
        if (WORK.isEmpty()) {
            for (FightData.Core c : d.cores) {
                if (!c.lifted && d.clock - c.at > LOWER + 40) {
                    grip(level, d, c.id, true);
                    break;
                }
            }
        }
    }

    private static int take(ServerLevel level, Work w, int budget) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (budget > 0 && w.col * 4 < w.cols.length) {
            int o = w.col * 4, x = w.cols[o], z = w.cols[o + 1], top = w.cols[o + 2], bottom = w.cols[o + 3];
            if (!Ground.loaded(level, x, z)) {
                w.col++;
                w.y = Integer.MIN_VALUE;
                continue;
            }
            if (w.y == Integer.MIN_VALUE) w.y = top;
            for (; w.y >= bottom && budget > 0; w.y--) {
                p.set(x, w.y, z);
                BlockState s = level.getBlockState(p);
                if (s.isAir()) continue;
                if (!s.hasBlockEntity()) w.kept.add(x, w.y, z, s);
                FightBlocks.clear(level, p);
                budget--;
            }
            if (w.y < bottom) {
                w.col++;
                w.y = Integer.MIN_VALUE;
            }
        }
        return budget;
    }

    private static void finish(ServerLevel level, FightData d, Work w) {
        w.core.lifted = true;
        d.setDirty();
        TakenGround.save(level.getServer(), w.core.id, w.kept.build());
        // one in three: under the Grounds is the building's plumbing, and the crater's floor shows it
        if (d.taken % Pace.POOL_EVERY == 0) {
            CoreShape s = w.core.shape;
            int floor = Integer.MAX_VALUE;
            for (int i = 0; i < w.cols.length; i += 4) if (Math.abs(w.cols[i] - s.cx()) <= 1 && Math.abs(w.cols[i + 1] - s.cz()) <= 1) floor = Math.min(floor, w.cols[i + 3]);
            if (floor != Integer.MAX_VALUE) Bleeds.start(d, Bleed.pool(s.cx(), s.cz(), (int) (s.radius() * 0.7), level.getRandom().nextLong()), floor);
        }
    }

    private static int set(ServerLevel level, Setting s, int budget) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        TakenGround.Snapshot snap = s.snap;
        while (budget > 0 && s.i < snap.size()) {
            int i = s.i++;
            int x = s.x0 + snap.dx(i), z = s.z0 + snap.dz(i), y = s.y0 + (s.height - snap.dy(i));
            if (!Ground.loaded(level, x, z)) continue;
            p.set(x, y, z);
            if (level.getBlockState(p).hasBlockEntity()) continue;
            FightBlocks.set(level, p, snap.state(i));
            budget--;
        }
        return budget;
    }

    static int working() {
        return WORK.size() + SETTING.size();
    }
}
