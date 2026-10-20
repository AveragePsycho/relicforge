package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.InsideBlocks;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves.Edge;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Curator reshelving its arena (G6A): a few of the shelf maze's walls round its quarry move: open doorways shelve
 * shut and solid walls slide open, so the ways through change mid-fight. Only walls between posts whose cells either side
 * stay open, never one that would seal a dead end ({@link CuratorMoves#edges}), and never by the battery. What it
 * moved it remembers (and saves) so it all goes back as it was the next time it reshelves, when it rests, and when it
 * falls.
 */
final class CuratorShelves {
    /** Walls moved at most each time: shut, and slid open. */
    static final int SHUT = 2, OPEN = 2;

    private record Change(BlockPos pos, BlockState was, BlockState now) {}

    private final List<Change> changes = new ArrayList<>();
    /** The walls moved now and the deck they stand on, to put players out of their way when they move back. */
    private final List<Edge> moved = new ArrayList<>();
    private int movedY;

    boolean active() {
        return !changes.isEmpty();
    }

    /** The walls it will move near {@code at} on {@code floor}, chosen near its arena's players (the tell shows them first). */
    List<Edge> plan(ServerLevel level, int floor, Vec3 at, List<ServerPlayer> targets, @Nullable Vec3 home, RandomSource rnd) {
        int y = StacksPlan.levelY(floor);
        CuratorMoves.Maze m = maze(floor);
        List<Edge> all = CuratorMoves.edges(m, (int) Math.floor(at.x), (int) Math.floor(at.z), Curator.SHELVE_R);
        List<Edge> shut = new ArrayList<>(), open = new ArrayList<>();
        for (Edge e : all) {
            if (home != null && Math.hypot(e.midX() - home.x, e.midZ() - home.z) < Curator.SHELVE_CLEAR) continue;
            // a wall it already moved stays put until they all go back
            if (e.shut() ? canShut(level, e, y) : canOpen(level, e, y)) (e.shut() ? shut : open).add(e);
        }
        List<Edge> out = new ArrayList<>();
        pick(shut, targets, at, rnd, SHUT, out);
        pick(open, targets, at, rnd, OPEN, out);
        return out;
    }

    /** {@code n} of {@code from}, at random among the nearest to its arena's players. */
    private static void pick(List<Edge> from, List<ServerPlayer> targets, Vec3 at, RandomSource rnd, int n, List<Edge> out) {
        from.sort(Comparator.comparingDouble(e -> nearest(e, targets, at)));
        List<Edge> pool = new ArrayList<>(from.subList(0, Math.min(from.size(), n + 3)));
        for (int i = 0; i < n && !pool.isEmpty(); i++) out.add(pool.remove(rnd.nextInt(pool.size())));
    }

    private static double nearest(Edge e, List<ServerPlayer> targets, Vec3 at) {
        double best = Math.hypot(e.midX() - at.x, e.midZ() - at.z);
        for (ServerPlayer p : targets) best = Math.min(best, Math.hypot(e.midX() - p.getX(), e.midZ() - p.getZ()));
        return best;
    }

    /** The planned walls move: what it moved last goes back first, then these; anyone a shelf closes on is shoved aside. */
    void apply(ServerLevel level, List<Edge> plan, int floor, Curator c) {
        revert(level);
        int y = StacksPlan.levelY(floor);
        movedY = y;
        RandomSource rnd = level.random;
        for (Edge e : plan) {
            if (e.shut() ? !canShut(level, e, y) : !canOpen(level, e, y)) continue;
            if (e.shut()) clear(level, e, y, c, true);
            for (BlockPos p : blocks(e, y)) {
                if (p.getY() == y) continue;
                BlockState was = level.getBlockState(p);
                BlockState now;
                if (e.shut()) {
                    now = p.getY() == y + 4 ? InsideBlocks.SHELF.get().defaultBlockState()
                            : InsideBlocks.BOOKS.get().defaultBlockState().setValue(InsideBlocks.SHUFFLE, rnd.nextInt(4));
                    if (p.getY() == y + 4 && !was.isAir()) continue;
                } else {
                    if (p.getY() == y + 4) continue;
                    now = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                }
                level.setBlock(p, now, Block.UPDATE_CLIENTS);
                changes.add(new Change(p, was, now));
            }
            moved.add(e);
            CuratorCues.reshelveShove(level, lo(e, y), hi(e, y), e.shut());
        }
    }

    /** Everything it moved goes back as it was (where nothing else has changed it since); anyone in a wall's way is put aside. */
    void revert(ServerLevel level) {
        for (Edge e : moved) if (!e.shut()) clear(level, e, movedY, null, false);
        for (int i = changes.size() - 1; i >= 0; i--) {
            Change ch = changes.get(i);
            if (!level.isLoaded(ch.pos)) continue;
            if (level.getBlockState(ch.pos) == ch.now) level.setBlock(ch.pos, ch.was, Block.UPDATE_CLIENTS);
        }
        if (!moved.isEmpty() && !changes.isEmpty()) {
            for (Edge e : moved) CuratorCues.reshelveShove(level, lo(e, movedY), hi(e, movedY), !e.shut());
        }
        changes.clear();
        moved.clear();
    }

    /** Players standing in wall {@code e}'s way are set in the middle of the cell on their side (shoved, if it's the Curator's doing). */
    private static void clear(ServerLevel level, Edge e, int y, @Nullable Curator c, boolean hurt) {
        AABB box = new AABB(e.x0(), y + 1, e.z0(), e.x1() + 1, y + 4, e.z1() + 1);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, box.inflate(0.3))) {
            Vec3 to;
            double mx = e.midX(), mz = e.midZ();
            if (e.alongZ()) to = new Vec3(mx + (p.getX() < mx ? -2 : 2), y + 1, mz);
            else to = new Vec3(mx, y + 1, mz + (p.getZ() < mz ? -2 : 2));
            if (hurt && c != null) c.shoved(p, to);
            else p.teleportTo(to.x, to.y, to.z);
        }
    }

    static boolean canShut(ServerLevel level, Edge e, int y) {
        for (BlockPos p : blocks(e, y)) {
            if (!level.isLoaded(p)) return false;
            BlockState s = level.getBlockState(p);
            if (p.getY() == y) {
                if (s.isAir()) return false;
            } else if (p.getY() <= y + 3 && !s.isAir()) {
                return false;
            }
        }
        return true;
    }

    static boolean canOpen(ServerLevel level, Edge e, int y) {
        for (BlockPos p : blocks(e, y)) {
            if (!level.isLoaded(p)) return false;
            if (p.getY() <= y || p.getY() > y + 3) continue;
            Block b = level.getBlockState(p).getBlock();
            if (b != InsideBlocks.BOOKS.get() && b != InsideBlocks.SHELF.get() && b != InsideBlocks.SPECIMEN.get() && b != InsideBlocks.LAMP.get()) return false;
        }
        return true;
    }

    /** Wall {@code e}'s blocks on deck {@code y}: the deck, three over it, and the board on top. */
    static List<BlockPos> blocks(Edge e, int y) {
        List<BlockPos> out = new ArrayList<>();
        for (int x = e.x0(); x <= e.x1(); x++) for (int z = e.z0(); z <= e.z1(); z++) for (int h = 0; h <= 4; h++) out.add(new BlockPos(x, y + h, z));
        return out;
    }

    static Vec3 lo(Edge e, int y) {
        return new Vec3(e.x0(), y + 1, e.z0());
    }

    static Vec3 hi(Edge e, int y) {
        return new Vec3(e.x1() + 1, y + 4, e.z1() + 1);
    }

    /** Floor {@code floor} of ring two's maze as the reshelving reads it (its grid's lines every four blocks). */
    static CuratorMoves.Maze maze(int floor) {
        return new CuratorMoves.Maze() {
            public int at(int x, int z) {
                return Curator.ground(floor, x, z);
            }

            public boolean lineX(int x) {
                return Math.floorMod(x, 4) == 0;
            }

            public boolean lineZ(int z) {
                int zl = z - Bands.TWO_Z, u = zl >= 0 ? zl : -zl - 1;
                return Math.floorMod(u, 4) == 0;
            }
        };
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag ch = new ListTag();
        for (Change c : changes) {
            CompoundTag e = new CompoundTag();
            e.putLong("P", c.pos.asLong());
            e.putInt("W", Block.getId(c.was));
            e.putInt("N", Block.getId(c.now));
            ch.add(e);
        }
        t.put("Changes", ch);
        ListTag mv = new ListTag();
        for (Edge e : moved) mv.add(new net.minecraft.nbt.IntArrayTag(new int[] {e.x0(), e.z0(), e.x1(), e.z1(), e.shut() ? 1 : 0}));
        t.put("Moved", mv);
        t.putInt("Y", movedY);
        return t;
    }

    void load(CompoundTag t) {
        changes.clear();
        moved.clear();
        for (Tag x : t.getList("Changes", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            changes.add(new Change(BlockPos.of(e.getLong("P")), Block.stateById(e.getInt("W")), Block.stateById(e.getInt("N"))));
        }
        for (Tag x : t.getList("Moved", Tag.TAG_INT_ARRAY)) {
            int[] a = ((net.minecraft.nbt.IntArrayTag) x).getAsIntArray();
            if (a.length == 5) moved.add(new Edge(a[0], a[1], a[2], a[3], a[4] == 1));
        }
        movedY = t.getInt("Y");
    }
}
