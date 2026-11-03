package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.Samples;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Signage;
import com.jams.relicforge.core.secret.Word;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.SealPanelPacket;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Sampler (puzzle audit rf675, Jams 2026-11-01): an admin room with one station for every way a secret's Fact is
 * answered ({@link Samples}), run through the same checks as the real seals, so each input can be seen working. Its
 * sample Facts are its own: solving one never answers anything real. {@code /relicforge secrets sampler} brings you
 * here (and lists the stations), {@code reset} puts the lamps out, {@code hour} sets the time of day.
 *
 * <p>Inside, {@link Acts} reads the room as the Lobby ({@link Acts#levelId}) and asks {@link #waiting} for the Facts in
 * play; {@link Seals} hands panels and knocks here ({@link #panel}, {@link #tryAnswer}).
 */
public final class Sampler {
    private Sampler() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("sampler"));

    /** Floor height; the arrival spot (Place counts from here); the back wall's z; stations' spacing. */
    static final int FLOOR = 64, WALL_Z = -3, GAP = 6;
    static final BlockPos ORIGIN = new BlockPos(0, FLOOR + 1, 4);
    /** Built version: raise to rebuild every Sampler. */
    static final int VERSION = 3;   // 2: longer knock and anvil samples; 3: the gold block 40 out (tens)

    static {
        DimensionTravel.register(LEVEL, p -> Vec3.atBottomCenterOf(ORIGIN));
    }

    public static boolean is(@Nullable Level level) {
        return level != null && level.dimension().equals(LEVEL);
    }

    // --- state ---------------------------------------------------------------------------------------

    static final class Data extends SavedData {
        int version;
        final Set<Integer> solved = new HashSet<>();

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putInt("Version", version);
            tag.putIntArray("Solved", solved.stream().mapToInt(Integer::intValue).toArray());
            return tag;
        }

        static Data load(CompoundTag tag) {
            Data d = new Data();
            d.version = tag.getInt("Version");
            for (int i : tag.getIntArray("Solved")) d.solved.add(i);
            return d;
        }
    }

    static Data data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Data::load, Data::new, "relicforge_sampler");
    }

    @Nullable
    static ServerLevel level(MinecraftServer server) {
        return server.getLevel(LEVEL);
    }

    /** The sample Facts of {@code kind} still unsolved. */
    static List<SecretWeb.Fact> waiting(MinecraftServer server, FactKind kind) {
        ServerLevel l = level(server);
        return l == null ? List.of() : Samples.waiting(kind, data(l).solved);
    }

    // --- layout --------------------------------------------------------------------------------------

    /** Station {@code i}'s centre column x. */
    static int x(int i) {
        return (i - Samples.ALL.size() / 2) * GAP;
    }

    /** The station whose column {@code pos} stands in, or -1. */
    static int station(BlockPos pos) {
        for (int i = 0; i < Samples.ALL.size(); i++) if (Math.abs(pos.getX() - x(i)) <= 2) return i;
        return -1;
    }

    /** Where the Place station's gold block is: 40 blocks east of the arrival (4 tens, as its line says). */
    static BlockPos gold() {
        return ORIGIN.east(4 * com.jams.relicforge.core.secret.ActRules.PLACE_UNIT).below();
    }

    /** Builds the room if it isn't built yet (or is an older version). */
    static void build(ServerLevel level) {
        Data d = data(level);
        if (d.version == VERSION) return;
        int x0 = x(0) - 4, x1 = Math.max(x(Samples.ALL.size() - 1), gold().getX()) + 4;
        BlockState floor = Blocks.POLISHED_ANDESITE.defaultBlockState(), wall = Blocks.STONE_BRICKS.defaultBlockState();
        for (int x = x0; x <= x1; x++)
            for (int z = WALL_Z - 1; z <= 10; z++)
                for (int y = FLOOR; y <= FLOOR + 6; y++) {
                    BlockState s = y == FLOOR ? floor : z == WALL_Z && y <= FLOOR + 5 ? wall : Blocks.AIR.defaultBlockState();
                    if (y == FLOOR && (x == x0 || x == x1 || z == 10) || y == FLOOR + 1 && (x == x0 || x == x1 || z == 10) && (x + z) % 4 == 0)
                        s = y == FLOOR ? Blocks.CHISELED_STONE_BRICKS.defaultBlockState() : Blocks.LANTERN.defaultBlockState();
                    level.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS);
                }
        level.setBlock(gold(), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i < Samples.ALL.size(); i++) station(level, i);
        d.version = VERSION;
        d.setDirty();
        lamps(level);
    }

    /** One station: its lift, bell, bed or the like, its House Sign line, its name sign and lamp. */
    static void station(ServerLevel level, int i) {
        Samples.Station st = Samples.ALL.get(i);
        int x = x(i);
        BlockPos front = new BlockPos(x, FLOOR + 1, WALL_Z + 1);
        Direction south = Direction.SOUTH;
        switch (st.use()) {
            case BOARD, PANEL, KNOCK -> {
                BlockState lift = ModBlocks.STAFF_LIFT.get().defaultBlockState().setValue(StaffLiftBlock.FACING, south);
                level.setBlock(front, lift.setValue(StaffLiftBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
                level.setBlock(front.above(), lift.setValue(StaffLiftBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
            }
            case ANVIL -> level.setBlock(front.south(), ModBlocks.FORGE_ANVIL.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            case ACT -> {
                switch (st.fact().kind()) {
                    case BELL_SEQUENCE -> level.setBlock(front.south(), Blocks.BELL.defaultBlockState()
                            .setValue(BellBlock.FACING, south).setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR), Block.UPDATE_CLIENTS);
                    case HOUR -> {
                        BlockPos d = front.north();
                        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, south);
                        level.setBlock(d, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
                        level.setBlock(d.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
                        level.setBlock(d.north(), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);   // a door onto nothing
                        level.setBlock(d.north().above(), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    case SLEEP_SPOT -> {
                        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
                        BlockPos head = front.south().east(), foot = front.south();
                        level.setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), Block.UPDATE_CLIENTS);
                        level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS);
                    }
                    case WAIT_TIME -> level.setBlock(front.south(), Blocks.WHITE_CARPET.defaultBlockState(), Block.UPDATE_CLIENTS);
                    case RITE -> {
                        for (int dx = -1; dx <= 1; dx++)
                            level.setBlock(front.east(dx), Blocks.BARREL.defaultBlockState()
                                    .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, south), Block.UPDATE_CLIENTS);
                    }
                    case LIFT_CALL -> HouseSigns.put(level, front.above(), south, Signage.Kind.CALL, new Word[0], "", 0, false);
                    default -> { }
                }
            }
        }
        // The line in this world's glyphs (raw glyphs too), the station's name under it.
        BlockPos signAt = new BlockPos(x, FLOOR + 4, WALL_Z + 1);
        if (st.fact() != null && HouseSigns.put(level, signAt, south, Signage.Kind.LEVEL, new Word[0], st.name(), 0, false)
                && level.getBlockEntity(signAt) instanceof HouseSignBlockEntity hs) {
            hs.words = st.fact().line().clone();   // tokens: words, or RAW + glyph
            hs.setChanged();
            level.sendBlockUpdated(signAt, level.getBlockState(signAt), level.getBlockState(signAt), Block.UPDATE_CLIENTS);
        }
        // A plain sign in English, beside it.
        BlockPos plain = new BlockPos(x + 2, FLOOR + 2, WALL_Z + 1);
        level.setBlock(plain, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, south), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(plain) instanceof SignBlockEntity sign) {
            String[] l = signLines(st);
            SignText text = new SignText();
            for (int k = 0; k < 4; k++) text = text.setMessage(k, Component.literal(l[k]));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
            level.sendBlockUpdated(plain, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** A station's sign: its name and the gist. */
    static String[] signLines(Samples.Station st) {
        return switch (st.name()) {
            case "Board" -> new String[] {"BOARD", "lamps only", "act stations", ""};
            case "Code" -> new String[] {"CODE", "key the code", "(3 glyphs)", ""};
            case "Room" -> new String[] {"ROOM", "key 4 1 7", "", ""};
            case "Name" -> new String[] {"NAME", "key the name", "(4 glyphs)", ""};
            case "Knock" -> new String[] {"KNOCK", "hit 2.3.1.4.2", "", ""};
            case "Anvil" -> new String[] {"ANVIL", "strike", "1.3.2.1.2.3.1", ""};
            case "Bell" -> new String[] {"BELL", "ring 3 . 1 . 2", "", ""};
            case "Thin wall" -> new String[] {"THIN WALL", "dusk, face N,", "knock 2+", ""};
            case "Hour" -> new String[] {"HOUR", "noon, crouch 3s", "by the door", ""};
            case "Bed" -> new String[] {"BED", "midnight,", "lie down", "(head east)"};
            case "Wait" -> new String[] {"WAIT", "crouch 12-15s", "then stand", ""};
            case "Rite" -> new String[] {"RITE", "open 3 times", "in a minute", ""};
            case "Place" -> new String[] {"PLACE", "crouch 3s on", "the gold block", "40 east of start"};
            case "Lift call" -> new String[] {"LIFT CALL", "plate: UP 3 0 7", "then the lever", ""};
            default -> new String[] {st.name().toUpperCase(Locale.ROOT), "", "", ""};
        };
    }

    /** Every station's lamp, lit or not, set into the wall over it. */
    static void lamps(ServerLevel level) {
        Data d = data(level);
        for (int i = 0; i < Samples.ALL.size(); i++) {
            Samples.Station st = Samples.ALL.get(i);
            boolean lit = st.fact() == null ? d.solved.size() >= Samples.ALL.size() - 1 : d.solved.contains(st.fact().id());
            level.setBlock(new BlockPos(x(i), FLOOR + 5, WALL_Z), (lit ? Blocks.SEA_LANTERN : Blocks.BLACK_CONCRETE).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // --- going there, resetting ----------------------------------------------------------------------

    /** Takes {@code p} to the Sampler and lists its stations. */
    public static boolean go(ServerPlayer p) {
        ServerLevel level = level(p.server);
        if (level == null) return false;
        build(level);
        if (p.level() != level) DimensionTravel.send(p, LEVEL, Vec3.atBottomCenterOf(ORIGIN), 180);
        else p.teleportTo(level, ORIGIN.getX() + 0.5, ORIGIN.getY(), ORIGIN.getZ() + 0.5, 180, 0);
        list(p);
        return true;
    }

    /** The stations in English, with the time of day now. */
    public static void list(ServerPlayer p) {
        ServerLevel level = level(p.server);
        Set<Integer> solved = level == null ? Set.of() : data(level).solved;
        int hour = SealRules.timeOfDay(p.level().getDayTime());
        p.sendSystemMessage(Component.literal("Sampler: " + Samples.ALL.size() + " stations, west to east. It's "
                + Word.values()[Word.DAWN.ordinal() + hour].english() + " (/relicforge secrets sampler hour <dawn|noon|dusk|midnight>).")
                .withStyle(ChatFormatting.GOLD));
        for (Samples.Station st : Samples.ALL) {
            boolean done = st.fact() != null && solved.contains(st.fact().id());
            p.sendSystemMessage(Component.literal((done ? "[done] " : "") + st.name() + ": " + st.how())
                    .withStyle(done ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
        }
    }

    /** Sets every level to the time of day {@code name} (dawn, noon, dusk or midnight); false for none such. */
    public static boolean hour(MinecraftServer server, String name) {
        for (int h = 0; h < 4; h++)
            if (Word.values()[Word.DAWN.ordinal() + h].english().equals(name.toLowerCase(Locale.ROOT))) {
                TestKit.setHour(server, h);
                return true;
            }
        return false;
    }

    /** Puts every lamp out. */
    public static void reset(MinecraftServer server) {
        ServerLevel level = level(server);
        if (level == null) return;
        Data d = data(level);
        d.solved.clear();
        d.setDirty();
        lamps(level);
    }

    // --- answers -------------------------------------------------------------------------------------

    /** A sample Fact done right: its lamp lights, with the same clunk a real one gets. */
    static void solve(ServerPlayer p, int fact, BlockPos at) {
        ServerLevel level = level(p.server);
        if (level == null) return;
        Data d = data(level);
        if (!d.solved.add(fact)) return;
        d.setDirty();
        lamps(level);
        p.playNotifySound(SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.AMBIENT, 0.8f, 0.4f);
        Samples.Station st = Samples.byFact(fact);
        if (st != null) p.displayClientMessage(Component.literal("Sampler: " + st.name() + " solved").withStyle(ChatFormatting.GREEN), true);
    }

    /** {@code p} pressed the lift at {@code lower}: the board's lamps, or a panel station's keys and lamp. */
    static void panel(ServerPlayer p, BlockPos lower) {
        int i = station(lower);
        if (i < 0) return;
        Samples.Station st = Samples.ALL.get(i);
        Set<Integer> solved = data(p.serverLevel()).solved;
        SealPanelPacket packet;
        if (st.use() == Samples.Use.BOARD) {
            int lit = 0;
            for (Samples.Station s : Samples.ALL) if (s.use() == Samples.Use.ACT && solved.contains(s.fact().id())) lit++;
            packet = new SealPanelPacket(lower, Samples.acts(), lit, false);
        } else {
            boolean done = st.fact() != null && solved.contains(st.fact().id());
            packet = new SealPanelPacket(lower, 1, done ? 1 : 0, st.use() == Samples.Use.PANEL && !done);
        }
        ModNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p), packet);
        p.serverLevel().playSound(null, lower, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4f, 0.6f);
    }

    /** Whether the station at {@code lower} takes knocks now (a knock or anvil station, unsolved). */
    static boolean knockable(ServerLevel level, BlockPos lower) {
        int i = station(lower);
        if (i < 0) return false;
        Samples.Station st = Samples.ALL.get(i);
        return (st.use() == Samples.Use.KNOCK || st.use() == Samples.Use.ANVIL) && !data(level).solved.contains(st.fact().id());
    }

    /** A line keyed, or knocks knocked, at the station at {@code lower}. */
    static void tryAnswer(ServerPlayer p, BlockPos lower, int[] entered, boolean knocked) {
        int i = station(lower);
        if (i < 0) return;
        Samples.Station st = Samples.ALL.get(i);
        if (Samples.answers(WorldSecrets.web(p.server).script, st, entered, knocked)) solve(p, st.fact().id(), lower);
        else p.serverLevel().playSound(null, lower, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 0.5f);
    }
}
