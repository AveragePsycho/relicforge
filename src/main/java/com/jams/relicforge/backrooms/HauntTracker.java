package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.Mimic;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where each player spends their time (rf151), so the Backrooms can copy it. Every ten seconds a player out in
 * the world warms the 16-block section they're in; sleeping there, opening containers, crafting and building
 * warm it a lot more, and heat fades over a couple of days. A section that gets hot enough is a <b>haunt</b>:
 * the room round where you mostly stand there is copied once (at most every two days), as block states put
 * into the Backrooms' own materials ({@link #snapshot}). Nothing in a container is ever copied. A player keeps
 * their {@link #KEEP} hottest copies; {@link BackroomsMimics} puts them into the Lobby.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HauntTracker {
    private HauntTracker() {}

    static final int SAMPLE_EVERY = 200;
    /** Heat that makes a haunt (about 15 minutes of standing about, much less with a bed and a chest). */
    static final double HAUNT = 90;
    /** Heat halves every two in-game days; a haunt is copied again at most that often. */
    static final double HALF_LIFE = 48000;
    static final long RECOPY = 48000;
    /** Sections tracked per player, and copies kept. */
    static final int CELLS = 24, KEEP = 6;
    static final double SLEEP = 30, CONTAINER = 3, CRAFT = 1, PLACE = 0.5;

    /** A section a player spends time in. */
    static final class Haunt {
        String dim;
        long section;
        double heat;
        long at;
        /** Where in it they stand, weighted by heat (sums, decayed with it). */
        double wx, wy, wz, w;
        long copiedAt = -1;
        @Nullable Mimic copy;

        void decay(long now) {
            if (now <= at) return;
            double k = Math.pow(0.5, (now - at) / HALF_LIFE);
            heat *= k;
            wx *= k;
            wy *= k;
            wz *= k;
            w *= k;
            at = now;
        }

        BlockPos centre() {
            return w <= 0 ? SectionPos.of(section).center() : BlockPos.containing(wx / w, wy / w, wz / w);
        }
    }

    static final class Data extends SavedData {
        static final String NAME = "relicforge_haunts";
        final Map<UUID, List<Haunt>> byPlayer = new LinkedHashMap<>();

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag players = new ListTag();
            for (Map.Entry<UUID, List<Haunt>> e : byPlayer.entrySet()) {
                CompoundTag p = new CompoundTag();
                p.putUUID("Id", e.getKey());
                ListTag hs = new ListTag();
                for (Haunt h : e.getValue()) {
                    CompoundTag t = new CompoundTag();
                    t.putString("Dim", h.dim);
                    t.putLong("Section", h.section);
                    t.putDouble("Heat", h.heat);
                    t.putLong("At", h.at);
                    t.putDouble("WX", h.wx);
                    t.putDouble("WY", h.wy);
                    t.putDouble("WZ", h.wz);
                    t.putDouble("W", h.w);
                    t.putLong("CopiedAt", h.copiedAt);
                    if (h.copy != null) t.put("Copy", write(h.copy));
                    hs.add(t);
                }
                p.put("Haunts", hs);
                players.add(p);
            }
            tag.put("Players", players);
            return tag;
        }

        static Data load(CompoundTag tag) {
            Data d = new Data();
            for (Tag pt : tag.getList("Players", Tag.TAG_COMPOUND)) {
                CompoundTag p = (CompoundTag) pt;
                List<Haunt> list = new ArrayList<>();
                for (Tag ht : p.getList("Haunts", Tag.TAG_COMPOUND)) {
                    CompoundTag t = (CompoundTag) ht;
                    Haunt h = new Haunt();
                    h.dim = t.getString("Dim");
                    h.section = t.getLong("Section");
                    h.heat = t.getDouble("Heat");
                    h.at = t.getLong("At");
                    h.wx = t.getDouble("WX");
                    h.wy = t.getDouble("WY");
                    h.wz = t.getDouble("WZ");
                    h.w = t.getDouble("W");
                    h.copiedAt = t.getLong("CopiedAt");
                    if (t.contains("Copy")) h.copy = read(t.getCompound("Copy"));
                    list.add(h);
                }
                d.byPlayer.put(p.getUUID("Id"), list);
            }
            return d;
        }
    }

    /** A copy for saving: its size and tiles (as a palette and a byte per block when they fit). */
    static CompoundTag write(Mimic m) {
        CompoundTag t = new CompoundTag();
        t.putLong("Id", m.id);
        t.putString("Owner", m.owner);
        t.putIntArray("Size", new int[] {m.sx, m.sy, m.sz});
        int[] tiles = m.tiles();
        Map<Integer, Integer> index = new LinkedHashMap<>();
        for (int c : tiles) index.putIfAbsent(c, index.size());
        if (index.size() <= 256) {
            t.putIntArray("Palette", index.keySet().stream().mapToInt(Integer::intValue).toArray());
            byte[] b = new byte[tiles.length];
            for (int i = 0; i < tiles.length; i++) b[i] = (byte) (int) index.get(tiles[i]);
            t.put("Blocks", new ByteArrayTag(b));
        } else {
            t.put("Tiles", new IntArrayTag(tiles));
        }
        return t;
    }

    @Nullable
    static Mimic read(CompoundTag t) {
        int[] size = t.getIntArray("Size");
        if (size.length != 3) return null;
        int n = size[0] * size[1] * size[2];
        int[] tiles;
        if (t.contains("Palette")) {
            int[] palette = t.getIntArray("Palette");
            byte[] b = t.getByteArray("Blocks");
            if (b.length != n) return null;
            tiles = new int[n];
            for (int i = 0; i < n; i++) {
                int k = b[i] & 255;
                tiles[i] = k < palette.length ? palette[k] : Tile.AIR;
            }
        } else {
            tiles = t.getIntArray("Tiles");
            if (tiles.length != n) return null;
        }
        return new Mimic(t.getLong("Id"), t.getString("Owner"), size[0], size[1], size[2], tiles);
    }

    static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Data::load, Data::new, Data.NAME);
    }

    /** Every copy a player has, hottest first. */
    public static List<Mimic> copies(MinecraftServer server, UUID player) {
        List<Haunt> hs = data(server).byPlayer.getOrDefault(player, List.of());
        return hs.stream().filter(h -> h.copy != null).sorted(Comparator.comparingDouble((Haunt h) -> -h.heat)).map(h -> h.copy).toList();
    }

    /** Every player who has a copy. */
    public static List<UUID> owners(MinecraftServer server) {
        List<UUID> out = new ArrayList<>();
        for (Map.Entry<UUID, List<Haunt>> e : data(server).byPlayer.entrySet())
            if (e.getValue().stream().anyMatch(h -> h.copy != null)) out.add(e.getKey());
        return out;
    }

    // ---- watching -----------------------------------------------------------------------------------

    /** Out in the world: anywhere but our own dimensions (the Backrooms, a fold's pocket). */
    static boolean watched(Player p) {
        return p instanceof ServerPlayer sp && !sp.isSpectator() && !DimensionTravel.ours(sp.level().dimension());
    }

    static void warm(ServerPlayer player, double amount) {
        if (!watched(player)) return;
        Data d = data(player.server);
        long now = player.server.overworld().getGameTime();
        String dim = player.level().dimension().location().toString();
        long section = SectionPos.asLong(player.blockPosition());
        List<Haunt> list = d.byPlayer.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());
        Haunt h = null;
        for (Haunt x : list) if (x.section == section && x.dim.equals(dim)) h = x;
        if (h == null) {
            h = new Haunt();
            h.dim = dim;
            h.section = section;
            h.at = now;
            list.add(h);
        }
        h.decay(now);
        h.heat += amount;
        h.wx += player.getX() * amount;
        h.wy += player.getY() * amount;
        h.wz += player.getZ() * amount;
        h.w += amount;
        // Forget the coldest beyond the limit (keeping ones with copies while they're among the hottest).
        if (list.size() > CELLS) {
            for (Haunt x : list) x.decay(now);
            list.sort(Comparator.comparingDouble((Haunt x) -> -x.heat));
            list.subList(CELLS, list.size()).clear();
        }
        d.setDirty();
    }

    /** On a sample: if this section is a haunt that's due a copy, and they're standing in it, copy it now. */
    static void maybeCopy(ServerPlayer player) {
        Data d = data(player.server);
        List<Haunt> list = d.byPlayer.get(player.getUUID());
        if (list == null) return;
        long now = player.server.overworld().getGameTime();
        long section = SectionPos.asLong(player.blockPosition());
        String dim = player.level().dimension().location().toString();
        for (Haunt h : list) {
            if (h.section != section || !h.dim.equals(dim)) continue;
            h.decay(now);
            if (h.heat < HAUNT || (h.copiedAt >= 0 && now - h.copiedAt < RECOPY)) return;
            BlockPos c = h.centre();
            if (c.distSqr(player.blockPosition()) > 12 * 12) return;
            copy(player, h, c, now);
            return;
        }
    }

    static void copy(ServerPlayer player, Haunt h, BlockPos centre, long now) {
        Mimic m = snapshot(player.serverLevel(), centre, player.getUUID().toString(), player.getRandom().nextLong());
        h.copiedAt = now;
        if (m != null) h.copy = m;
        // Only the hottest few keep their copies.
        List<Haunt> list = data(player.server).byPlayer.get(player.getUUID());
        List<Haunt> withCopy = list.stream().filter(x -> x.copy != null).sorted(Comparator.comparingDouble((Haunt x) -> -x.heat)).toList();
        for (int i = KEEP; i < withCopy.size(); i++) withCopy.get(i).copy = null;
        data(player.server).setDirty();
    }

    /** For the op command: copy where the player stands now, as a haunt, whatever its heat. */
    @Nullable
    public static Mimic copyHere(ServerPlayer player) {
        if (!watched(player)) return null;
        warm(player, 0.01);
        List<Haunt> list = data(player.server).byPlayer.get(player.getUUID());
        long section = SectionPos.asLong(player.blockPosition());
        String dim = player.level().dimension().location().toString();
        for (Haunt h : list) {
            if (h.section != section || !h.dim.equals(dim)) continue;
            h.heat = Math.max(h.heat, HAUNT);
            copy(player, h, player.blockPosition(), player.server.overworld().getGameTime());
            return h.copy;
        }
        return null;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !watched(p)) return;
        if ((p.tickCount + p.getId()) % SAMPLE_EVERY != 0) return;
        warm(p, 1);
        maybeCopy(p);
    }

    @SubscribeEvent
    public static void onSleep(PlayerSleepInBedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) warm(p, SLEEP);
        if (event.getEntity() instanceof ServerPlayer p && Backrooms.inside(p.level())) com.jams.relicforge.advancement.CodeAdvancements.award(p, "personnel/nap");
    }

    /** Trying a bed in here (a placed one won't work: the levels' bed_works is false; a hotel bed is only furniture). */
    @SubscribeEvent
    public static void onBedUse(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !Backrooms.inside(p.level())) return;
        BlockState st = p.level().getBlockState(event.getPos());
        if (st.is(net.minecraft.tags.BlockTags.BEDS) || (st.getBlock() instanceof HotelFurnitureBlock
                && BackroomsFurnitureBlock.piece(st) <= com.jams.relicforge.core.backrooms.Tile.FURN_BED_FOOT_R))
            com.jams.relicforge.advancement.CodeAdvancements.award(p, "personnel/nap");
    }

    @SubscribeEvent
    public static void onContainer(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer p) warm(p, CONTAINER);
    }

    @SubscribeEvent
    public static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) warm(p, CRAFT);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) warm(p, PLACE);
    }

    // ---- the copy -------------------------------------------------------------------------------------

    /**
     * The room round {@code centre}: the open space you can get to from where you stand (doors shut it in),
     * at most {@link Mimic#MAX_X} by {@link Mimic#MAX_Y} by {@link Mimic#MAX_Z}, and the blocks round it, put into
     * the Lobby's materials by what they are and what they do: floors become carpet, ceilings ceiling tile,
     * the rest wallpaper; stairs stairs; doors locked office doors; beds, chests and work tables desks; furnaces
     * dead monitors; fences cubicle partitions; lamps and torches fluorescent panels (some dead). Null if
     * there's no room to speak of (you're standing in a wall).
     */
    @Nullable
    public static Mimic snapshot(ServerLevel level, BlockPos centre, String owner, long id) {
        BlockPos feet = centre;
        for (int i = 0; i < 4 && passable(level, feet.below()); i++) feet = feet.below();
        if (!passable(level, feet)) feet = feet.above();
        if (!passable(level, feet)) return null;
        int R = Mimic.MAX_X / 2, sx = Mimic.MAX_X, sz = Mimic.MAX_Z, sy = Mimic.MAX_Y;
        int bx = feet.getX() - R, by = feet.getY() - 1 - 3, bz = feet.getZ() - R;
        // Read the box once (a block lower than the floor, to see stairs down).
        BlockState[] states = new BlockState[sx * sy * sz];
        boolean[] pass = new boolean[states.length];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++) {
            m.set(bx + x, by + y, bz + z);
            int i = x + sx * (z + sz * y);
            states[i] = level.getBlockState(m);
            pass[i] = states[i].getCollisionShape(level, m).isEmpty();
        }
        // The room: open space joined to where you stand.
        boolean[] room = new boolean[states.length];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        int fx = feet.getX() - bx, fy = feet.getY() - by, fz = feet.getZ() - bz;
        room[fx + sx * (fz + sz * fy)] = true;
        q.add(new int[] {fx, fy, fz});
        int[][] six = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int minX = fx, maxX = fx, minY = fy, maxY = fy, minZ = fz, maxZ = fz;
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int[] d : six) {
                int x = p[0] + d[0], y = p[1] + d[1], z = p[2] + d[2];
                if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) continue;
                int i = x + sx * (z + sz * y);
                if (room[i] || !pass[i]) continue;
                room[i] = true;
                q.add(new int[] {x, y, z});
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            }
        }
        // Cropped to the room and a block round it (its walls, floor and ceiling).
        int x0 = Math.max(0, minX - 1), x1 = Math.min(sx - 1, maxX + 1);
        int y0 = Math.max(0, minY - 1), y1 = Math.min(sy - 1, maxY + 1);
        int z0 = Math.max(0, minZ - 1), z1 = Math.min(sz - 1, maxZ + 1);
        int nx = x1 - x0 + 1, ny = y1 - y0 + 1, nz = z1 - z0 + 1;
        if (nx < 3 || nz < 3 || ny < 3) return null;
        int[] tiles = new int[nx * ny * nz];
        List<int[]> lamps = new ArrayList<>();
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int ax = x + x0, ay = y + y0, az = z + z0, i = ax + sx * (az + sz * ay);
            m.set(bx + ax, by + ay, bz + az);
            int t;
            if (room[i]) {
                BlockState s = states[i];
                if (s.getFluidState().is(FluidTags.WATER)) t = Tile.WATER;
                else t = Tile.AIR;
                if (s.getLightEmission(level, m) > 0) lamps.add(new int[] {x, y, z});
            } else if (pass[i]) {
                t = Tile.of(Tile.WALL, 0); // air the room doesn't reach: solid, as far as the copy goes
            } else {
                t = translate(level, m, states[i], ax, ay, az, sx, sy, sz, room);
            }
            tiles[x + nx * (z + nz * y)] = t;
        }
        // A torch or a lantern: a panel in the ceiling over it.
        long seed = id;
        for (int[] l : lamps) {
            for (int y = l[1] + 1; y < ny; y++) {
                int i = l[0] + nx * (l[2] + nz * y), k = Tile.kind(tiles[i]);
                if (k == Tile.AIR || k == Tile.WATER) continue;
                if (k == Tile.CEILING) {
                    seed = com.jams.relicforge.core.random.Seeds.combine(seed, i);
                    double roll = (seed >>> 11) * 0x1.0p-53;
                    tiles[i] = Tile.of(roll < 0.25 ? Tile.LIGHT_DEAD : roll < 0.35 ? Tile.LIGHT_FLICKER : Tile.LIGHT, Tile.DOWN);
                }
                break;
            }
        }
        joinPartitions(tiles, nx, ny, nz);
        return new Mimic(id, owner, nx, ny, nz, tiles);
    }

    static boolean passable(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /** A solid block of the snapshot (box coordinates ax, ay, az), by what it is and where the room is. */
    static int translate(ServerLevel level, BlockPos pos, BlockState s, int ax, int ay, int az, int sx, int sy, int sz, boolean[] room) {
        int roomSide = -1;
        int[][] four = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // N, E, S, W
        for (int d = 0; d < 4; d++) if (in(room, ax + four[d][0], ay, az + four[d][1], sx, sy, sz) && roomSide < 0) roomSide = d;
        boolean above = in(room, ax, ay + 1, az, sx, sy, sz), below = in(room, ax, ay - 1, az, sx, sy, sz);
        if (roomSide < 0 && !above && !below) return Tile.of(Tile.WALL, 0); // buried: just fill
        var b = s.getBlock();
        if (b instanceof StairBlock) {
            int f = dir(s.getValue(StairBlock.FACING));
            return Tile.of(s.getValue(StairBlock.HALF) == Half.TOP ? Tile.STAIR_TOP : Tile.STAIR, f);
        }
        if (b instanceof DoorBlock) {
            boolean upper = s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
            int facing = roomSide >= 0 ? roomSide : dir(s.getValue(DoorBlock.FACING));
            return Tile.door(upper, facing, false, 0, false);
        }
        if (b instanceof BedBlock || b instanceof EntityBlock && !(b instanceof AbstractFurnaceBlock)
                || b instanceof net.minecraft.world.level.block.CraftingTableBlock) {
            if (!above) return wallFor(above, below, ay, az, ax, room, sx, sy, sz);
            int f = s.hasProperty(HorizontalDirectionalBlock.FACING) ? dir(s.getValue(HorizontalDirectionalBlock.FACING)) : roomSide >= 0 ? roomSide : Tile.S;
            return Tile.of(Tile.DESK, f);
        }
        if (b instanceof AbstractFurnaceBlock) {
            int f = dir(s.getValue(AbstractFurnaceBlock.FACING));
            return above ? Tile.of(Tile.MONITOR, f) : Tile.of(Tile.WALL, 0);
        }
        if (b instanceof CrossCollisionBlock || b instanceof WallBlock || b instanceof FenceGateBlock) return Tile.of(Tile.PARTITION, 0);
        if (s.getLightEmission(level, pos) >= 10 && s.isCollisionShapeFullBlock(level, pos)) {
            if (below) return Tile.of(Tile.LIGHT, Tile.DOWN);
            if (roomSide >= 0) return Tile.wallLight(Tile.LIGHT, roomSide, 0);
        }
        return wallFor(above, below, ay, az, ax, room, sx, sy, sz);
    }

    /** By where it is: floor (room above), ceiling (room below), or wall (a baseboard along the floor). */
    static int wallFor(boolean above, boolean below, int ay, int az, int ax, boolean[] room, int sx, int sy, int sz) {
        if (above) return Tile.CARPET;
        if (below) return Tile.CEILING;
        // The bottom of a wall: room beside it with floor under that.
        int[][] four = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int[] d : four) {
            if (in(room, ax + d[0], ay, az + d[1], sx, sy, sz) && !in(room, ax + d[0], ay - 1, az + d[1], sx, sy, sz))
                return Tile.of(Tile.BASEBOARD, 0);
        }
        return Tile.of(Tile.WALL, 0);
    }

    static boolean in(boolean[] room, int x, int y, int z, int sx, int sy, int sz) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz && room[x + sx * (z + sz * y)];
    }

    static int dir(Direction d) {
        return switch (d) {
            case NORTH -> Tile.N;
            case EAST -> Tile.E;
            case SOUTH -> Tile.S;
            default -> Tile.W;
        };
    }

    /** Partitions join whatever partition or wall is beside them. */
    static void joinPartitions(int[] t, int nx, int ny, int nz) {
        int[][] four = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) {
            int i = x + nx * (z + nz * y);
            if (Tile.kind(t[i]) != Tile.PARTITION) continue;
            int bits = 0;
            for (int d = 0; d < 4; d++) {
                int px = x + four[d][0], pz = z + four[d][1];
                if (px < 0 || pz < 0 || px >= nx || pz >= nz) continue;
                int k = Tile.kind(t[px + nx * (pz + nz * y)]);
                if (k == Tile.PARTITION || k == Tile.WALL || k == Tile.BASEBOARD) bits |= 1 << d;
            }
            t[i] = Tile.of(Tile.PARTITION, bits);
        }
    }
}
