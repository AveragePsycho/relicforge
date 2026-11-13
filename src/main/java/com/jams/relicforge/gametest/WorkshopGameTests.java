package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.block.forge.KilnTankBlock;
import com.jams.relicforge.block.forge.KilnWall;
import com.jams.relicforge.core.rune.works.WritStone;
import com.jams.relicforge.core.workshop.StationBody;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.workshop.Stations;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Workshop review (2026-11-13), the playtesting gap: the workshop's in-game tests, run by {@code gradlew
 * runGameTestServer} (CI runs them) or {@code /test runall} in a dev client. Each builds what it needs in an empty 9x7x9
 * plot (data/relicforge/structures/workshop_empty.nbt, written by tools/gen_gametest_plot.py) and reads it the way the
 * game does. They cover what the core tests can't: real blocks, tags, block states and block entities.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class WorkshopGameTests {
    private WorkshopGameTests() {}

    private static final String PLOT = "workshop_empty";

    private static void fill(GameTestHelper t, int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) t.setBlock(x, y, z, b);
    }

    private static void check(GameTestHelper t, boolean ok, String what) {
        if (!ok) t.fail(what);
    }

    /** A 5x5 room of stone brick on a nether brick floor, air 3 tall, the anvil in the middle of it. */
    private static BlockPos room(GameTestHelper t) {
        fill(t, 1, 1, 1, 7, 5, 7, Blocks.STONE_BRICKS);
        fill(t, 1, 1, 1, 7, 1, 7, Blocks.NETHER_BRICKS);
        fill(t, 2, 2, 2, 6, 4, 6, Blocks.AIR);
        t.setBlock(4, 2, 4, ModBlocks.FORGE_ANVIL.get());
        return t.absolutePos(new BlockPos(4, 2, 4));
    }

    private static com.jams.relicforge.core.workshop.WorkshopRoom.Room roomOf(GameTestHelper t, BlockPos core) {
        return Stations.layout(t.getLevel(), core, StationBody.of("forge_anvil"), true).room();
    }

    /** Workshop rooms: a closed room's floor is the anvil's footing, and a doorway two tall doesn't open it. */
    @GameTest(template = PLOT)
    public static void aRoomWithADoorwayGradesItsAnvil(GameTestHelper t) {
        BlockPos core = room(t);
        int nether = Stations.grade(Blocks.NETHER_BRICKS.defaultBlockState());
        check(t, nether > 0, "nether bricks grade a floor");
        var closed = roomOf(t, core);
        check(t, closed.closed(), "a sealed room is closed");
        check(t, closed.grade() == nether, "the floor's grade, got " + closed.grade());
        t.setBlock(1, 2, 4, Blocks.AIR);
        t.setBlock(1, 3, 4, Blocks.AIR);
        var door = roomOf(t, core);
        check(t, door.closed(), "a doorway keeps the room closed");
        check(t, door.grade() == nether, "and its grade, got " + door.grade());
        t.succeed();
    }

    /** A wall missing three wide is open air: no closed room. */
    @GameTest(template = PLOT)
    public static void aMissingWallOpensTheRoom(GameTestHelper t) {
        BlockPos core = room(t);
        fill(t, 1, 2, 3, 1, 4, 5, Blocks.AIR);
        check(t, !roomOf(t, core).closed(), "a gap three wide opens the room");
        t.succeed();
    }

    /** A kiln of deepslate brick round one block of air, the Casting Forge in its north wall. */
    private static BlockPos kiln(GameTestHelper t) {
        fill(t, 3, 1, 3, 5, 3, 5, Blocks.DEEPSLATE_BRICKS);
        t.setBlock(4, 2, 4, Blocks.AIR);
        t.setBlock(4, 2, 3, ModBlocks.RELIC_FORGE.get());
        return t.absolutePos(new BlockPos(4, 2, 3));
    }

    /** Kiln stones: the kiln finds its hollow and reads the stone its walls are built of. */
    @GameTest(template = PLOT)
    public static void aKilnReadsItsHollowAndItsWallStone(GameTestHelper t) {
        BlockPos core = kiln(t);
        Stations.Reading r = Stations.read(t.getLevel(), core);
        check(t, r != null && r.chamber() != null, "the kiln has a hollow");
        check(t, r.capacity() >= 1, "which holds something, got " + r.capacity());
        check(t, r.stone().lead() == WritStone.DEEPSLATE, "deepslate walls, got " + r.stone().lead());
        // Opened to the world, it's no kiln.
        t.setBlock(4, 3, 4, Blocks.AIR);
        Stations.Reading open = Stations.read(t.getLevel(), core);
        check(t, open != null && open.chamber() == null, "a hollow open to the sky isn't a kiln");
        t.succeed();
    }

    /** A Kiln Drain takes the look of the wall stone round it, and goes back to seared brick without one. */
    @GameTest(template = PLOT)
    public static void aDrainTakesItsWallsLook(GameTestHelper t) {
        t.setBlock(4, 2, 4, ModBlocks.KILN_DRAIN.get());
        check(t, t.getBlockState(new BlockPos(4, 2, 4)).getValue(KilnWall.WALL) == KilnWall.SEARED, "seared alone");
        t.setBlock(4, 3, 4, Blocks.DEEPSLATE_BRICKS);
        t.setBlock(4, 1, 4, Blocks.DEEPSLATE_TILES);
        t.setBlock(5, 2, 4, Blocks.STONE_BRICKS);
        check(t, t.getBlockState(new BlockPos(4, 2, 4)).getValue(KilnWall.WALL) == KilnWall.DEEPSLATE, "deepslate in a deepslate wall");
        t.setBlock(4, 3, 4, Blocks.AIR);
        t.setBlock(4, 1, 4, Blocks.AIR);
        check(t, t.getBlockState(new BlockPos(4, 2, 4)).getValue(KilnWall.WALL) == KilnWall.SEARED, "seared beside plain stone");
        t.succeed();
    }

    /** Redstone: a comparator reads a Kiln Tank's gauge and a Casting Forge's melt. */
    @GameTest(template = PLOT)
    public static void comparatorsReadTheKiln(GameTestHelper t) {
        BlockPos at = new BlockPos(4, 2, 4);
        BlockState tank = ModBlocks.KILN_TANK.get().defaultBlockState();
        t.setBlock(at, tank);
        check(t, tank.hasAnalogOutputSignal(), "a tank has a comparator output");
        check(t, t.getBlockState(at).getAnalogOutputSignal(t.getLevel(), t.absolutePos(at)) == 0, "an empty tank reads 0");
        t.setBlock(at, tank.setValue(KilnTankBlock.FILL, 4));
        check(t, t.getBlockState(at).getAnalogOutputSignal(t.getLevel(), t.absolutePos(at)) == 15, "a full tank reads 15");
        BlockPos core = kiln(t);
        BlockState forge = t.getLevel().getBlockState(core);
        check(t, forge.hasAnalogOutputSignal() && forge.getAnalogOutputSignal(t.getLevel(), core) == 0, "an empty kiln reads 0");
        t.succeed();
    }

    /** A crash mid-cast: the charge a smith loaded is kept by the forge and comes through a save and a load. */
    @GameTest(template = PLOT)
    public static void aLoadedChargeSurvivesAReload(GameTestHelper t) {
        BlockPos core = kiln(t);
        if (!(t.getLevel().getBlockEntity(core) instanceof RelicForgeBlockEntity be)) {
            t.fail("the Casting Forge has its block entity");
            return;
        }
        UUID smith = UUID.randomUUID();
        be.keep(smith, List.of(new ItemStack(Items.IRON_INGOT, 3)), Map.of(), Map.of());
        CompoundTag saved = be.saveWithoutMetadata();
        check(t, saved.getList("Kept", Tag.TAG_COMPOUND).size() == 1, "the charge is written with the forge");
        RelicForgeBlockEntity again = new RelicForgeBlockEntity(core, t.getLevel().getBlockState(core));
        again.load(saved);
        check(t, again.saveWithoutMetadata().getList("Kept", Tag.TAG_COMPOUND).size() == 1, "and read back");
        be.release(smith);
        check(t, be.saveWithoutMetadata().getList("Kept", Tag.TAG_COMPOUND).isEmpty(), "a finished cast keeps nothing");
        t.succeed();
    }
}
