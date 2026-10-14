package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.List;

/**
 * Small shifts: the halls rearranging just out of sight. Now and then, somewhere a player can't see (more
 * than {@link #MIN_DISTANCE} blocks off, every line of sight blocked), a wall opens into a doorway, a
 * doorway walls itself up (only where there's another way round, so nothing is ever cut off), or a
 * light dies or comes back. Each one is heard: a door closing somewhere, a ballast giving out.
 *
 * <p>Works on the blocks themselves, not the plan, so it suits any level whose walls are in the
 * {@code relicforge:backrooms_walls} tag. Never near a set piece (whose folds need it to look as drawn)
 * and never in a region players have built in.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BackroomsShifts {
    private BackroomsShifts() {}

    public static final TagKey<Block> WALLS = TagKey.create(Registries.BLOCK, RelicForge.id("backrooms_walls"));
    /** Ticks between rolls, and the chance per player per roll. */
    static final int EVERY = 20;
    static final double CHANCE = 1.0 / 12;
    static final int MIN_DISTANCE = 12, REACH = 40;
    /** How far round a closing doorway the other way must be found. */
    static final int DETOUR = 40;

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        if (level.getGameTime() % EVERY != 0) return;
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        LevelPlan plan = BackroomsLevels.plan(level);
        if (d == null || plan == null) return;
        Epochs epochs = BackroomsLevels.epochs(d.id());
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || level.getRandom().nextDouble() >= CHANCE) continue;
            attempt(level, plan, epochs, p, level.getRandom());
        }
    }

    /** One try somewhere around a player. @return whether anything moved */
    static boolean attempt(ServerLevel level, LevelPlan plan, Epochs epochs, ServerPlayer player, RandomSource r) {
        double a = r.nextDouble() * Math.PI * 2;
        int dist = MIN_DISTANCE + 2 + r.nextInt(REACH - MIN_DISTANCE - 2);
        int x = player.getBlockX() + (int) Math.round(Math.cos(a) * dist);
        int z = player.getBlockZ() + (int) Math.round(Math.sin(a) * dist);
        BlockPos spot = feet(level, x, player.getBlockY(), z);
        if (spot == null || !plan.shiftable(x, spot.getY(), z, epochs)) return false;
        long region = BackroomsShuffle.key(plan.regionOf(x), plan.regionOf(z));
        if (BackroomsShuffle.pinned(level, plan, region)) return false;
        return switch (r.nextInt(5)) {
            case 0, 1 -> open(level, plan, epochs, spot, r);
            case 2, 3 -> close(level, plan, epochs, spot, r);
            default -> light(level, spot);
        };
    }

    /** A spot with two blocks of air over floor near (x, y, z), or null. */
    static BlockPos feet(ServerLevel level, int x, int y, int z) {
        for (int dy : new int[] {0, -1, 1, -2, 2}) {
            BlockPos p = new BlockPos(x, y + dy, z);
            if (air(level, p) && air(level, p.above()) && !air(level, p.below())) return p;
        }
        return null;
    }

    static boolean air(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    static boolean wall(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).is(WALLS);
    }

    /** Three blocks of wall from the feet up, with a fourth over them. */
    static boolean wallColumn(ServerLevel level, BlockPos p) {
        return wall(level, p) && wall(level, p.above()) && wall(level, p.above(2)) && !air(level, p.above(3));
    }

    static boolean gapColumn(ServerLevel level, BlockPos p) {
        return air(level, p) && air(level, p.above()) && air(level, p.above(2)) && wall(level, p.above(3)) && !air(level, p.below());
    }

    /** A thin wall with rooms both sides becomes a two-wide doorway. Always safe: it only joins things. */
    static boolean open(ServerLevel level, LevelPlan plan, Epochs epochs, BlockPos spot, RandomSource r) {
        for (Direction d : shuffled(r)) {
            BlockPos w = null;
            for (int k = 1; k <= 6; k++) {
                BlockPos p = spot.relative(d, k);
                if (!air(level, p)) { w = p; break; }
            }
            if (w == null || !wallColumn(level, w)) continue;
            Direction side = r.nextBoolean() ? d.getClockWise() : d.getCounterClockWise();
            BlockPos w2 = w.relative(side);
            if (!wallColumn(level, w2)) continue;
            // One block thick, open floor on both sides of both columns.
            boolean ok = true;
            for (BlockPos c : List.of(w, w2)) {
                for (Direction across : List.of(d, d.getOpposite())) {
                    BlockPos o = c.relative(across);
                    if (!air(level, o) || !air(level, o.above()) || air(level, o.below())) ok = false;
                }
                if (!plan.shiftable(c.getX(), c.getY(), c.getZ(), epochs)) ok = false;
            }
            if (!ok) continue;
            List<BlockPos> changed = List.of(w, w.above(), w.above(2), w2, w2.above(), w2.above(2));
            if (seen(level, changed)) return false;
            for (BlockPos c : changed) level.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            slam(level, w, r);
            return true;
        }
        return false;
    }

    /** A two-wide doorway is walled up, matching the wall beside it, if there's another way round. */
    static boolean close(ServerLevel level, LevelPlan plan, Epochs epochs, BlockPos spot, RandomSource r) {
        for (Direction d : shuffled(r)) {
            for (int k = 1; k <= 6; k++) {
                BlockPos g = spot.relative(d, k);
                if (!air(level, g)) break;
                Direction side = d.getClockWise();
                // The doorway's two columns: g and one beside it, walled at both ends.
                for (int shift : new int[] {0, -1}) {
                    BlockPos g1 = g.relative(side, shift), g2 = g1.relative(side);
                    BlockPos end1 = g1.relative(side.getOpposite()), end2 = g2.relative(side);
                    if (!gapColumn(level, g1) || !gapColumn(level, g2) || !wallColumn(level, end1) || !wallColumn(level, end2)) continue;
                    BlockPos front = g1.relative(d.getOpposite()), back = g1.relative(d);
                    if (!air(level, front) || !air(level, back) || wall(level, front.above(3)) || wall(level, back.above(3))) continue;
                    if (!plan.shiftable(g1.getX(), g1.getY(), g1.getZ(), epochs) || !plan.shiftable(g2.getX(), g2.getY(), g2.getZ(), epochs)) continue;
                    if (!detour(level, front, back, g1, g2)) return false;
                    List<BlockPos> changed = List.of(g1, g1.above(), g1.above(2), g2, g2.above(), g2.above(2));
                    if (seen(level, changed)) return false;
                    for (int dy = 0; dy < 3; dy++) {
                        BlockState like = plain(level.getBlockState(end1.above(dy)));
                        level.setBlock(g1.above(dy), like, Block.UPDATE_ALL);
                        level.setBlock(g2.above(dy), like, Block.UPDATE_ALL);
                    }
                    slam(level, g1, r);
                    return true;
                }
            }
        }
        return false;
    }

    /** The wall beside a closed doorway, without its outlet or vent (one of those is enough). */
    private static BlockState plain(BlockState s) {
        if (s.hasProperty(WallpaperBlock.DECOR)) s = s.setValue(WallpaperBlock.DECOR, WallpaperBlock.Decor.values()[0]).setValue(WallpaperBlock.TEAR, 0);
        return s;
    }

    /** Whether there's a walk from {@code a} to {@code b} on their level that doesn't use the doorway. */
    static boolean detour(ServerLevel level, BlockPos a, BlockPos b, BlockPos g1, BlockPos g2) {
        int size = DETOUR * 2 + 1, y = a.getY(), ox = a.getX() - DETOUR, oz = a.getZ() - DETOUR;
        BitSet seen = new BitSet(size * size);
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {a.getX(), a.getZ()});
        seen.set((a.getX() - ox) + (a.getZ() - oz) * size);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            if (c[0] == b.getX() && c[1] == b.getZ()) return true;
            for (int[] dd : dirs) {
                int nx = c[0] + dd[0], nz = c[1] + dd[1];
                if (nx < ox || nz < oz || nx >= ox + size || nz >= oz + size) continue;
                int i = (nx - ox) + (nz - oz) * size;
                if (seen.get(i)) continue;
                seen.set(i);
                if ((nx == g1.getX() && nz == g1.getZ()) || (nx == g2.getX() && nz == g2.getZ())) continue;
                p.set(nx, y, nz);
                if (!air(level, p) || !air(level, p.above()) || !level.isLoaded(p)) continue;
                queue.add(new int[] {nx, nz});
            }
        }
        return false;
    }

    /** A ceiling light dies, or a dead one comes back. */
    static boolean light(ServerLevel level, BlockPos spot) {
        for (int dy = 2; dy <= 6; dy++) {
            BlockPos p = spot.above(dy);
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof FluorescentPanelBlock)) {
                if (!air(level, p)) return false;
                continue;
            }
            if (s.getValue(FluorescentPanelBlock.FLICKERS) || seen(level, List.of(p))) return false;
            level.setBlock(p, s.setValue(FluorescentPanelBlock.LIT, !s.getValue(FluorescentPanelBlock.LIT)), Block.UPDATE_ALL);
            level.playSound(null, p, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.AMBIENT, 0.6f, 0.5f);
            return true;
        }
        return false;
    }

    /** Whether any player could see any of these blocks (or is too close to them to risk it). */
    static boolean seen(ServerLevel level, List<BlockPos> blocks) {
        for (ServerPlayer p : level.players()) {
            Vec3 eye = p.getEyePosition();
            for (BlockPos b : blocks) {
                Vec3 c = Vec3.atCenterOf(b);
                double dist = eye.distanceTo(c);
                if (dist < MIN_DISTANCE) return true;
                if (dist > 80) continue;
                BlockHitResult hit = level.clip(new ClipContext(eye, c, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
                if (hit.getType() == HitResult.Type.MISS || blocks.contains(hit.getBlockPos())) return true;
            }
        }
        return false;
    }

    /** Somewhere a door closes. */
    private static void slam(ServerLevel level, BlockPos at, RandomSource r) {
        level.playSound(null, at, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.AMBIENT, 2.0f, 0.55f + r.nextFloat() * 0.2f);
    }

    private static List<Direction> shuffled(RandomSource r) {
        List<Direction> ds = new java.util.ArrayList<>(List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST));
        for (int i = ds.size() - 1; i > 0; i--) java.util.Collections.swap(ds, i, r.nextInt(i + 1));
        return ds;
    }
}
