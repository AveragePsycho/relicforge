package com.jams.relicforge.secret;

import com.jams.relicforge.core.secret.LoungeRules;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SealPanelPacket;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

/**
 * The Staff Lounge (secrets: a seal the roll can pick, layer 1): a door with no handle in a Lobby border wall. Shut, it
 * is the seal's site (its panel; knocks). Open, it lets you into a small quiet room kept on the Research Floor's level,
 * well away from the floor itself: carpet, couches, a lamp-lit ceiling, and a vending counter that takes only House
 * Script words ({@link LoungeRules}). The door inside takes you back out the one you came in by.
 */
public final class Lounge {
    private Lounge() {}

    /** The room's corner on the Research Floor's level, and its size (shell included). */
    static final BlockPos ORIGIN = new BlockPos(300, 63, 0);
    static final int SX = 15, SY = 6, SZ = 11;
    static final int VERSION = 1;
    /** Player data: where they came in (kept), and what they bought today. */
    static final String FROM = "relicforge_lounge_from", BOUGHT = "relicforge_lounge_bought";
    /** About one Lobby doorway in this many gets the door beside it (when the world rolled the Lounge). */
    static final int ONE_IN = 36;

    static BlockPos at(int x, int y, int z) {
        return ORIGIN.offset(x, y, z);
    }

    /** The lounge seal's id, or -1 if this world didn't roll one. */
    static int seal(MinecraftServer server) {
        for (SecretWeb.Seal s : WorldSecrets.web(server).seals) if (s.kind() == SealKind.STAFF_LOUNGE) return s.id();
        return -1;
    }

    /** Whether this world has a Lounge at all. */
    public static boolean rolled(MinecraftServer server) {
        return !WorldSecrets.off(server) && seal(server) >= 0;
    }

    public static boolean inside(Level level, BlockPos p) {
        return level.dimension() == ResearchFloor.LEVEL && p.getX() >= ORIGIN.getX() && p.getX() < ORIGIN.getX() + SX
                && p.getZ() >= ORIGIN.getZ() && p.getZ() < ORIGIN.getZ() + SZ && p.getY() >= ORIGIN.getY() && p.getY() < ORIGIN.getY() + SY;
    }

    // --- the door ------------------------------------------------------------------------------------

    /** {@code p} pressed a lounge door at {@code lower}. */
    public static void use(ServerPlayer p, BlockPos lower) {
        ServerLevel level = p.serverLevel();
        if (inside(level, lower)) {
            leave(p);
            return;
        }
        int s = seal(p.server);
        if (WorldSecrets.off(p.server) || s >= 0 && WorldSecrets.open(p.server, s)) {
            enter(p, lower);
        } else if (s >= 0) {
            Seals.panel(p, lower, SealRules.Site.LOUNGE_DOOR);
        } else {
            level.playSound(null, lower, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.BLOCKS, 0.5f, 0.6f);
        }
    }

    static void enter(ServerPlayer p, BlockPos door) {
        ServerLevel to = p.server.getLevel(ResearchFloor.LEVEL);
        if (to == null) return;
        build(to);
        CompoundTag from = new CompoundTag();
        from.putString("Dim", p.level().dimension().location().toString());
        from.putLong("Pos", door.asLong());
        p.getPersistentData().put(FROM, from);
        p.level().playSound(null, door, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 0.6f, 0.8f);
        Vec3 arrive = Vec3.atBottomCenterOf(at(7, 1, 2));
        DimensionTravel.soon(p, () -> DimensionTravel.send(p, ResearchFloor.LEVEL, arrive, 0), "staff lounge");
    }

    static void leave(ServerPlayer p) {
        CompoundTag from = p.getPersistentData().getCompound(FROM);
        ResourceKey<Level> dim = from.contains("Dim") ? ResourceKey.create(Registries.DIMENSION, new ResourceLocation(from.getString("Dim"))) : null;
        ServerLevel back = dim == null ? null : p.server.getLevel(dim);
        p.level().playSound(null, p.blockPosition(), SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 0.6f, 0.8f);
        if (back == null) {
            DimensionTravel.soon(p, () -> DimensionTravel.returnHome(p), "staff lounge");
            return;
        }
        BlockPos door = BlockPos.of(from.getLong("Pos"));
        BlockState st = back.getBlockState(door);
        Direction out = st.hasProperty(StaffLiftBlock.FACING) ? st.getValue(StaffLiftBlock.FACING) : Direction.NORTH;
        Vec3 there = Vec3.atBottomCenterOf(door.relative(out));
        DimensionTravel.soon(p, () -> DimensionTravel.send(p, dim, there, out.toYRot()), "staff lounge");
    }

    // --- the vendor ----------------------------------------------------------------------------------

    /** The vendor's panel: no lamps, only keys. */
    public static void vendor(ServerPlayer p, BlockPos pos) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new SealPanelPacket(pos, 0, 0, true));
        p.serverLevel().playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 1.1f);
    }

    /** A word keyed at the vendor: what it buys drops into the tray, once a real day each; anything else, a dull buzz. */
    public static void buy(ServerPlayer p, BlockPos pos, int[] glyphs) {
        ServerLevel level = p.serverLevel();
        Word w = LoungeRules.word(WorldSecrets.web(p.server).script, glyphs);
        LoungeRules.Ware ware = w == null ? null : LoungeRules.ware(w);
        CompoundTag d = p.getPersistentData();
        CompoundTag bought = d.getCompound(BOUGHT);
        long today = WorldSecrets.today();
        if (bought.getLong("Day") != today) {
            bought = new CompoundTag();
            bought.putLong("Day", today);
        }
        ListTag words = bought.getList("Words", Tag.TAG_STRING);
        Item item = ware == null ? null : BuiltInRegistries.ITEM.get(new ResourceLocation(ware.item()));
        if (ware == null || item == null || item == net.minecraft.world.item.Items.AIR || words.contains(StringTag.valueOf(w.name()))) {
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.5f, 0.5f);
            return;
        }
        words.add(StringTag.valueOf(w.name()));
        bought.put("Words", words);
        d.put(BOUGHT, bought);
        ItemStack st = new ItemStack(item, ware.count());
        if (!p.getInventory().add(st)) p.drop(st, false);
        level.playSound(null, pos, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.BLOCKS, 0.6f, 1.2f);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4f, 0.8f);
    }

    // --- building ------------------------------------------------------------------------------------

    static final class Built extends SavedData {
        int version;

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Version", version);
            return tag;
        }

        static Built load(CompoundTag tag) {
            Built b = new Built();
            b.version = tag.getInt("Version");
            return b;
        }
    }

    /** Builds the room if it isn't yet. */
    public static void build(ServerLevel level) {
        Built b = level.getDataStorage().computeIfAbsent(Built::load, Built::new, "relicforge_lounge");
        if (b.version == VERSION) return;
        BlockState plank = Blocks.DARK_OAK_PLANKS.defaultBlockState(), wall = Blocks.WHITE_TERRACOTTA.defaultBlockState(),
                ceil = Blocks.SMOOTH_QUARTZ.defaultBlockState(), carpet = Blocks.BROWN_CARPET.defaultBlockState(),
                lamp = Blocks.OCHRE_FROGLIGHT.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int x = 0; x < SX; x++)
            for (int y = 0; y < SY; y++)
                for (int z = 0; z < SZ; z++) {
                    boolean shell = x == 0 || x == SX - 1 || z == 0 || z == SZ - 1;
                    BlockState s;
                    if (y == 0) s = plank;
                    else if (y == SY - 1) s = x % 4 == 3 && z % 4 == 3 ? lamp : ceil;
                    else if (shell) s = y == 1 ? plank : wall;
                    else s = y == 1 ? carpet : air;
                    level.setBlock(at(x, y, z), s, Block.UPDATE_CLIENTS);
                }
        // Couches along both long walls, backs to the wall; a table between them; plants, shelves, the vendor.
        for (int z = 3; z <= 6; z++) {
            level.setBlock(at(1, 1, z), Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST), Block.UPDATE_CLIENTS);
            level.setBlock(at(SX - 2, 1, z), Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST), Block.UPDATE_CLIENTS);
        }
        for (int z = 4; z <= 5; z++) {
            level.setBlock(at(3, 1, z), Blocks.SPRUCE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(at(SX - 4, 1, z), Blocks.SPRUCE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(at(1, 1, 1), Blocks.POTTED_FERN.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(at(SX - 2, 1, 1), Blocks.POTTED_FERN.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int x = 1; x <= 4; x++) {
            level.setBlock(at(x, 1, SZ - 2), Blocks.BOOKSHELF.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(at(SX - 1 - x, 1, SZ - 2), Blocks.BOOKSHELF.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(at(7, 1, SZ - 2), ModBlocks.LOUNGE_VENDOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH),
                Block.UPDATE_CLIENTS);
        // The door back out, in the south wall, facing in.
        BlockState door = ModBlocks.LOUNGE_DOOR.get().defaultBlockState().setValue(StaffLiftBlock.FACING, Direction.SOUTH);
        level.setBlock(at(7, 1, 0), door, Block.UPDATE_CLIENTS);
        level.setBlock(at(7, 2, 0), door.setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        b.version = VERSION;
        b.setDirty();
    }
}
