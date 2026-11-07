package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlock;
import com.jams.relicforge.core.workshop.WorkshopRoom;
import com.jams.relicforge.core.workshop.WorkshopRoom.P;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Workshop rooms (Jams 2026-11-07, K1-K3 A, K9 A): the Minecraft side of {@link WorkshopRoom}. A station's room is
 * flooded from the air round its body; a closed room's floor is the station's footing and its surfaces hold its room
 * parts. Reads are kept for {@link #KEEP} ticks per start, so a hall full of stations costs a flood now and then, not one
 * per use; the Smith's Square always reads afresh.
 */
public final class Rooms {
    private Rooms() {}

    /** How long a room read is kept. */
    static final int KEEP = 40;

    private record Kept(long at, WorkshopRoom.Room room) {}

    private static final Map<Level, Map<Long, Kept>> CACHE = new WeakHashMap<>();

    public static P p(BlockPos b) {
        return new P(b.getX(), b.getY(), b.getZ());
    }

    public static BlockPos pos(P p) {
        return new BlockPos(p.x(), p.y(), p.z());
    }

    /** The world as the room reader sees it. */
    public static WorkshopRoom.World world(Level level) {
        return new WorkshopRoom.World() {
            @Override
            public boolean air(int x, int y, int z) {
                return level.getBlockState(new BlockPos(x, y, z)).isAir();
            }

            @Override
            public int floor(int x, int y, int z) {
                BlockPos at = new BlockPos(x, y, z);
                return floorGrade(level, at, level.getBlockState(at));
            }
        };
    }

    /**
     * A block's grade as a floor, or -1 to look under it: air, rugs, furniture (anything with a block entity, anything
     * not a full block, the mod's own blocks, a station's part), unless it is a graded stone (a graded slab or stair counts
     * as its stone).
     */
    static int floorGrade(Level level, BlockPos at, BlockState s) {
        if (s.isAir()) return -1;
        int g = Stations.grade(s);
        if (g > 0) return g;
        if (s.hasBlockEntity() || s.is(BlockTags.WOOL_CARPETS) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.CRAFTING_TABLE)
                || !s.getFluidState().isEmpty() || !s.isCollisionShapeFullBlock(level, at)) return -1;
        var key = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        if (key != null && key.getNamespace().equals(RelicForge.MODID)) return -1;
        if (Stations.anyPart(s)) return -1;
        return 0;
    }

    /** The room round {@code body} (a station's core and body blocks), never flooding into {@code blocked}. */
    public static WorkshopRoom.Room of(Level level, Collection<BlockPos> body, Set<BlockPos> blocked, boolean fresh) {
        BlockPos first = body.iterator().next();
        long key = first.asLong();
        long now = level.getGameTime();
        Map<Long, Kept> kept = CACHE.computeIfAbsent(level, l -> new LinkedHashMap<>());
        if (!fresh) {
            Kept k = kept.get(key);
            if (k != null && now - k.at() < KEEP && now >= k.at()) return k.room();
        }
        Set<P> bodyP = new HashSet<>();
        for (BlockPos b : body) bodyP.add(p(b));
        Set<P> blockedP = new HashSet<>();
        for (BlockPos b : blocked) blockedP.add(p(b));
        List<P> starts = new ArrayList<>();
        for (BlockPos b : body) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                P n = p(b.relative(d));
                if (!bodyP.contains(n)) starts.add(n);
            }
        }
        WorkshopRoom.Room room = WorkshopRoom.read(world(level), starts, blockedP);
        if (kept.size() > 512) kept.clear();
        kept.put(key, new Kept(now, room));
        return room;
    }

    /** K1 A: the station's grade: its closed room's floor, or in the open the floor under and round its body. */
    public static int grade(Level level, WorkshopRoom.Room room, Collection<BlockPos> body) {
        if (room.closed()) return room.grade();
        List<P> b = new ArrayList<>();
        for (BlockPos x : body) b.add(p(x));
        return WorkshopRoom.openGrade(world(level), b);
    }

    /**
     * K3 A: where a room part may stand for the station at {@code core}: any surface of its closed room within
     * {@code ROOM_REACH} blocks, or in the open any block within {@code OPEN_REACH} on its floor; nearest first, never
     * one of {@code skip} (the body, the spots already read as touching).
     */
    public static List<BlockPos> roomSpots(Level level, BlockPos core, WorkshopRoom.Room room, Set<BlockPos> skip) {
        List<BlockPos> out = new ArrayList<>();
        int reach = com.jams.relicforge.core.workshop.StationBody.ROOM_REACH;
        if (room.closed()) {
            for (P s : room.surfaces()) {
                BlockPos b = pos(s);
                if (b.distSqr(core) <= (double) reach * reach && !skip.contains(b)) out.add(b);
            }
        } else {
            int r = com.jams.relicforge.core.workshop.StationBody.OPEN_REACH, up = com.jams.relicforge.core.workshop.StationBody.OPEN_RISE;
            for (BlockPos b : BlockPos.betweenClosed(core.offset(-r, -up, -r), core.offset(r, up, r))) {
                if (b.distSqr(core) > (double) r * r + up * up || skip.contains(b)) continue;
                if (level.getBlockState(b).isAir()) continue;
                out.add(b.immutable());
            }
        }
        out.sort(java.util.Comparator.<BlockPos>comparingDouble(b -> b.distSqr(core)).thenComparingLong(BlockPos::asLong));
        return out;
    }

    // --- K9 A: the hall is the room -------------------------------------------------------------------

    private static final Map<Level, Map<Long, Boolean>> HALLS = new WeakHashMap<>();
    private static final Map<Level, Long> HALLS_AT = new WeakHashMap<>();

    /** Whether {@code at} (a smith's feet) stands in a closed room with a Casting Forge in its walls or floor. */
    public static boolean forgeHall(Level level, BlockPos at) {
        long now = level.getGameTime();
        Long since = HALLS_AT.get(level);
        Map<Long, Boolean> m = HALLS.computeIfAbsent(level, l -> new java.util.HashMap<>());
        if (since == null || now - since >= KEEP * 3 || now < since) {
            m.clear();
            HALLS_AT.put(level, now);
        }
        Boolean known = m.get(at.asLong());
        if (known != null) return known;
        WorkshopRoom.Room room = WorkshopRoom.read(world(level), List.of(p(at), p(at.above())), Set.of());
        boolean hall = false;
        if (room.closed()) {
            for (P s : room.surfaces()) {
                if (level.getBlockState(pos(s)).getBlock() instanceof RelicForgeBlock) {
                    hall = true;
                    break;
                }
            }
            // Everyone in the room shares the answer until it is read again.
            for (P a : room.air()) m.put(pos(a).asLong(), hall);
        }
        m.put(at.asLong(), hall);
        return hall;
    }
}
