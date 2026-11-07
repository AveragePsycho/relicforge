package com.jams.relicforge.withheld.stacks;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.Facing;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Builds a grown wing into the Stacks (Vault dungeons step 4), a step at a time: each room from its structure file
 * (turned to its place) or drawn by code from the wing's {@link Palette}; then the joins cut through (locked ones
 * barred by a numbered gate, secret ones a narrow gap), the House Conduit laid under the floors from the Font to the
 * Conservator, and the rooms dressed (keys in chests, the Conservator over the whole wing, the cabinet, the way out).
 */
public final class WingBuilder {
    /** Blocks for the rooms code draws. */
    public record Palette(BlockState wall, BlockState floor, BlockState ceiling, BlockState light) {
        /** Plain House rooms, for a suite whose wing has no look of its own yet. */
        public static Palette standIn() {
            return new Palette(Blocks.MUD_BRICKS.defaultBlockState(), Blocks.DARK_OAK_PLANKS.defaultBlockState(),
                    Blocks.SMOOTH_STONE.defaultBlockState(), Blocks.OCHRE_FROGLIGHT.defaultBlockState());
        }
    }

    /** Ceiling lights every this many blocks in a drawn room. */
    static final int LIGHT_EVERY = 4;
    /** Block flags: tell clients, no neighbour updates, no drops. */
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private final ServerLevel level;
    private final DungeonPlan plan;
    private final BlockPos origin;
    private final Palette palette;
    private final Suite suite;
    private final int growth;
    private final Map<String, StructureTemplate> templates = new HashMap<>();
    @Nullable
    private BlockPos conservator;

    public WingBuilder(ServerLevel level, DungeonPlan plan, BlockPos origin, Palette palette, Suite suite, int growth) {
        this.level = level;
        this.plan = plan;
        this.origin = origin;
        this.palette = palette;
        this.suite = suite;
        this.growth = growth;
    }

    // --- the kit ---------------------------------------------------------------------------------------------

    /** Where a suite's room files live: {@code data/relicforge/structures/withheld/<suite>/<kind>_<name>.nbt}. */
    static String folder(Suite s) {
        return "withheld/" + s.id + "/";
    }

    /**
     * A suite's room kit: every structure file in its folder (kind from the name's start, sockets from its jigsaw
     * blocks), and stand-in rooms for any kind it has none of yet.
     */
    public static DungeonKit kit(MinecraftServer server, Suite s) {
        DungeonKit kit = new DungeonKit();
        String folder = folder(s);
        List<ResourceLocation> ids = server.getStructureManager().listTemplates()
                .filter(id -> id.getNamespace().equals(RelicForge.MODID) && id.getPath().startsWith(folder)).sorted().toList();
        for (ResourceLocation id : ids) {
            DungeonKit.Room r = room(server, id, id.getPath().substring(folder.length()));
            if (r != null) kit.add(r);
        }
        DungeonKit stand = DungeonKit.standIn();
        for (DungeonKit.Kind k : DungeonKit.Kind.values()) if (!kit.has(k)) for (DungeonKit.Room r : stand.of(k)) kit.add(r);
        return kit;
    }

    /** A room template read from its structure file, or null (logged) if it can't be one. */
    @Nullable
    static DungeonKit.Room room(MinecraftServer server, ResourceLocation id, String name) {
        int u = name.indexOf('_');
        DungeonKit.Kind kind;
        try {
            kind = DungeonKit.Kind.valueOf((u < 0 ? name : name.substring(0, u)).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            RelicForge.LOGGER.warn("[Relicforge] Stacks room {}: its name doesn't start with a kind", id);
            return null;
        }
        Optional<StructureTemplate> t = server.getStructureManager().get(id);
        if (t.isEmpty()) return null;
        var size = t.get().getSize();
        List<DungeonKit.Socket> sockets = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : t.get().filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.JIGSAW)) {
            String full = info.nbt() == null ? "" : info.nbt().getString("name");
            String[] parts = full.substring(full.indexOf(':') + 1).split("/");
            if (parts.length != 2) continue;
            DungeonKit.Tag tag;
            try {
                tag = DungeonKit.Tag.valueOf(parts[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                continue;
            }
            Facing f = facing(JigsawBlock.getFrontFacing(info.state()));
            try {
                sockets.add(new DungeonKit.Socket(info.pos().getX(), info.pos().getY(), info.pos().getZ(), f, parts[0], tag));
            } catch (IllegalArgumentException e) {
                RelicForge.LOGGER.warn("[Relicforge] Stacks room {}: {}", id, e.getMessage());
            }
        }
        try {
            return new DungeonKit.Room(id.toString(), kind, size.getX(), size.getY(), size.getZ(), sockets, false);
        } catch (IllegalArgumentException e) {
            RelicForge.LOGGER.warn("[Relicforge] Stacks room {}: {}", id, e.getMessage());
            return null;
        }
    }

    static Facing facing(Direction d) {
        return switch (d) {
            case NORTH -> Facing.NORTH;
            case SOUTH -> Facing.SOUTH;
            case EAST -> Facing.EAST;
            case WEST -> Facing.WEST;
            case UP -> Facing.UP;
            case DOWN -> Facing.DOWN;
        };
    }

    static Direction direction(Facing f) {
        return switch (f) {
            case NORTH -> Direction.NORTH;
            case SOUTH -> Direction.SOUTH;
            case EAST -> Direction.EAST;
            case WEST -> Direction.WEST;
            case UP -> Direction.UP;
            case DOWN -> Direction.DOWN;
        };
    }

    // --- building --------------------------------------------------------------------------------------------

    /** Empties a box ({min x, y, z, max x, y, z}): the last growth's room. */
    static void clear(ServerLevel level, int[] box) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = box[0]; x <= box[3]; x++) for (int y = box[1]; y <= box[4]; y++) for (int z = box[2]; z <= box[5]; z++) {
            m.set(x, y, z);
            if (!level.getBlockState(m).isAir()) {
                level.removeBlockEntity(m);
                level.setBlock(m, air, FLAGS);
            }
        }
    }

    BlockPos world(int[] c) {
        return origin.offset(c[0], c[1], c[2]);
    }

    BlockPos corner(DungeonPlan.Placed r) {
        return origin.offset(r.x(), r.y(), r.z());
    }

    /** Sets a room down: its structure file turned into place, or a hollow room drawn from the palette. */
    void room(DungeonPlan.Placed r) {
        if (!r.room().drawn()) {
            StructureTemplate t = template(r.room().id());
            if (t != null) {
                int[] off = DungeonPlan.turned(0, 0, r.room().sx(), r.room().sz(), r.rot());
                StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation(r.rot()))
                        .addProcessor(JigsawReplacementProcessor.INSTANCE).setIgnoreEntities(false);
                BlockPos at = corner(r).offset(off[0], 0, off[1]);
                t.placeInWorld(level, at, at, settings, RandomSource.create(plan.seed() ^ r.index()), Block.UPDATE_CLIENTS);
                return;
            }
        }
        drawn(r);
    }

    @Nullable
    StructureTemplate template(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !rl.getNamespace().equals(RelicForge.MODID)) return null;
        return templates.computeIfAbsent(id, k -> level.getStructureManager().get(rl).orElse(null));
    }

    static Rotation rotation(int rot) {
        return switch (Math.floorMod(rot, 4)) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** A hollow box: walls, floor, ceiling with lights in it every few blocks (corridors one in the middle). */
    void drawn(DungeonPlan.Placed r) {
        BlockPos c = corner(r);
        int sx = r.sx(), sy = r.sy(), sz = r.sz();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
            boolean side = x == 0 || x == sx - 1 || z == 0 || z == sz - 1;
            BlockState s;
            if (y == 0) s = palette.floor;
            else if (y == sy - 1) s = lit(r, x, z) ? palette.light : palette.ceiling;
            else s = side ? palette.wall : Blocks.AIR.defaultBlockState();
            m.set(c.getX() + x, c.getY() + y, c.getZ() + z);
            level.setBlock(m, s, FLAGS);
        }
    }

    static boolean lit(DungeonPlan.Placed r, int x, int z) {
        int sx = r.sx(), sz = r.sz();
        if (x == 0 || z == 0 || x == sx - 1 || z == sz - 1) return false;
        if (r.room().drawn()) return x == sx / 2 && z % LIGHT_EVERY == LIGHT_EVERY / 2;
        return (x - sx / 2) % LIGHT_EVERY == 0 && (z - sz / 2) % LIGHT_EVERY == 0;
    }

    /** Cuts every join through, gates its locked ones, and walls up the sockets nothing joins. */
    void joins() {
        for (DungeonPlan.Link l : plan.links()) {
            DungeonPlan.Placed a = plan.room(l.a()), b = plan.room(l.b());
            if (l.secret()) {
                gap(a, l.socketA());
                gap(b, l.socketB());
                continue;
            }
            BlockState gate = null;
            if (l.lock() != null) {
                int n = Math.max(0, Math.min(3, number(l.lock())));
                gate = ModBlocks.STACKS_GATE.get().defaultBlockState().setValue(StacksGateBlock.KEY, n);
            }
            open(a, l.socketA(), Blocks.AIR.defaultBlockState());
            open(b, l.socketB(), gate != null ? gate : Blocks.AIR.defaultBlockState());
        }
        for (int[] s : plan.sealed()) open(plan.room(s[0]), s[1], palette.wall);
    }

    static int number(String key) {
        try {
            return Integer.parseInt(key.substring(key.lastIndexOf('_') + 1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Fills a socket's whole opening with {@code with} (air to open it). */
    void open(DungeonPlan.Placed r, int socket, BlockState with) {
        DungeonKit.Socket s = r.room().sockets().get(socket);
        for (BlockPos p : opening(world(r.cell(socket)), r.facing(socket), s.width(), s.height())) level.setBlock(p, with, FLAGS);
    }

    /** A secret join: only a gap one wide and two tall in the middle of the opening. */
    void gap(DungeonPlan.Placed r, int socket) {
        BlockPos c = world(r.cell(socket));
        Facing f = r.facing(socket);
        level.setBlock(c, Blocks.AIR.defaultBlockState(), FLAGS);
        if (!f.vertical()) level.setBlock(c.above(), Blocks.AIR.defaultBlockState(), FLAGS);
    }

    /** The cells of an opening {@code w} by {@code h} whose bottom middle is {@code c}, in a wall facing {@code f}. */
    static List<BlockPos> opening(BlockPos c, Facing f, int w, int h) {
        List<BlockPos> out = new ArrayList<>();
        int half = w / 2;
        if (f.vertical()) {
            for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) out.add(c.offset(dx, 0, dz));
        } else {
            boolean alongX = f == Facing.NORTH || f == Facing.SOUTH;
            for (int d = -half; d <= half; d++) for (int dy = 0; dy < h; dy++) out.add(alongX ? c.offset(d, dy, 0) : c.offset(0, dy, d));
        }
        return out;
    }

    /** Lays House Conduit under the floors from the Font's room to the Conservator's, along the joins between. */
    void conduits() {
        List<DungeonPlan.Placed> fonts = plan.of(DungeonKit.Kind.FONT), keepers = plan.of(DungeonKit.Kind.CONSERVATOR);
        if (fonts.isEmpty() || keepers.isEmpty()) return;
        int from = fonts.get(0).index(), to = keepers.get(0).index();
        // The rooms between, by their joins (any join: the conduit runs under locks and secrets alike).
        Map<Integer, DungeonPlan.Link> came = new HashMap<>();
        Deque<Integer> open = new ArrayDeque<>(List.of(from));
        came.put(from, null);
        while (!open.isEmpty() && !came.containsKey(to)) {
            int r = open.poll();
            for (DungeonPlan.Link l : plan.links()) {
                if (l.a() != r && l.b() != r) continue;
                int o = l.other(r);
                if (came.containsKey(o)) continue;
                came.put(o, l);
                open.add(o);
            }
        }
        if (!came.containsKey(to)) return;
        BlockState conduit = ModBlocks.HOUSE_CONDUIT.get().defaultBlockState();
        int at = to;
        BlockPos here = floorMiddle(plan.room(to));
        while (came.get(at) != null) {
            DungeonPlan.Link l = came.get(at);
            int prev = l.other(at);
            BlockPos out = below(world(plan.room(at).cell(at == l.a() ? l.socketA() : l.socketB())));
            BlockPos in = below(world(plan.room(prev).cell(prev == l.a() ? l.socketA() : l.socketB())));
            line(here, out, conduit);
            line(out, in, conduit);
            here = in;
            at = prev;
        }
        line(here, floorMiddle(plan.room(from)), conduit);
    }

    /** The floor block under a socket's bottom middle (a floor socket is its own floor). */
    static BlockPos below(BlockPos socket) {
        return socket.below();
    }

    BlockPos floorMiddle(DungeonPlan.Placed r) {
        return corner(r).offset(r.sx() / 2, 0, r.sz() / 2);
    }

    /** A run of blocks from a to b, along x, then z, then y. */
    void line(BlockPos a, BlockPos b, BlockState s) {
        BlockPos.MutableBlockPos m = a.mutable();
        level.setBlock(m, s, FLAGS);
        while (m.getX() != b.getX()) level.setBlock(m.move(Integer.signum(b.getX() - m.getX()), 0, 0), s, FLAGS);
        while (m.getZ() != b.getZ()) level.setBlock(m.move(0, 0, Integer.signum(b.getZ() - m.getZ())), s, FLAGS);
        while (m.getY() != b.getY()) level.setBlock(m.move(0, Integer.signum(b.getY() - m.getY()), 0), s, FLAGS);
    }

    /** Puts what a room is for in it: keys, the Conservator, the Font, the cabinet, the way out. */
    void dress(DungeonPlan.Placed r) {
        BlockPos stand = floorMiddle(r).above();
        switch (r.kind()) {
            case KEY -> {
                for (Map.Entry<String, Integer> k : plan.keys().entrySet()) {
                    if (k.getValue() != r.index()) continue;
                    level.setBlock(stand, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
                    if (level.getBlockEntity(stand) instanceof ChestBlockEntity chest) {
                        chest.setItem(13, StacksKeyItem.of(suite.id, k.getKey(), growth));
                    }
                }
            }
            case CONSERVATOR -> {
                level.setBlock(stand.below(), ModBlocks.HOUSE_CONDUIT.get().defaultBlockState(), FLAGS);
                level.setBlock(stand, ModBlocks.HOUSE_CONSERVATOR.get().defaultBlockState(), Block.UPDATE_ALL);
                BlockEntity be = level.getBlockEntity(stand);
                if (be instanceof HouseConservatorBlockEntity c) {
                    int[] b = plan.bounds();
                    int x = stand.getX() - origin.getX(), y = stand.getY() - origin.getY(), z = stand.getZ() - origin.getZ();
                    c.set(Math.max(x - b[0], b[3] - x) + 1, Math.max(y - b[1], b[4] - y) + 1, Math.max(z - b[2], b[5] - z) + 1);
                    c.orders(Stacks.KEPT);
                }
                conservator = stand;
            }
            case FONT -> {
                level.setBlock(stand.below(), ModBlocks.HOUSE_CONDUIT.get().defaultBlockState(), FLAGS);
                level.setBlock(stand, ModBlocks.HOUSE_FONT.get().defaultBlockState(), Block.UPDATE_ALL);
            }
            case CABINET -> level.setBlock(stand, ModBlocks.INDEX_CABINET.get().defaultBlockState()
                    .setValue(IndexCabinetBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            case ENTRY -> wayOut(r);
            default -> {}
        }
    }

    /** The way back out: a Vault door in a wall the entry room joins nothing through (else beside where you arrive). */
    void wayOut(DungeonPlan.Placed r) {
        for (int[] s : plan.sealed()) {
            if (s[0] != r.index() || r.facing(s[1]).vertical()) continue;
            BlockPos at = world(r.cell(s[1]));
            Direction in = direction(r.facing(s[1])).getOpposite();
            door(at, in);
            return;
        }
        door(floorMiddle(r).above().relative(Direction.NORTH, 2), Direction.SOUTH);
    }

    void door(BlockPos lower, Direction facing) {
        BlockState d = ModBlocks.VAULT_DOOR.get().defaultBlockState().setValue(VaultDoorBlock.FACING, facing);
        level.setBlock(lower, d.setValue(VaultDoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_ALL);
        level.setBlock(lower.above(), d.setValue(VaultDoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    /** Where you arrive: the middle of the entry room's floor. */
    BlockPos entry() {
        return floorMiddle(plan.room(plan.main().get(0))).above();
    }

    @Nullable
    BlockPos conservator() {
        return conservator;
    }
}
