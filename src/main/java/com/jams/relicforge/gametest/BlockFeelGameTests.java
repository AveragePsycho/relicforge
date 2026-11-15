package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Plan 07 (block feel): every block of the mod that faces a way turns with a structure or schematic (four quarter turns
 * bring it back), and every block with an item gives that item on pick block.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class BlockFeelGameTests {
    private BlockFeelGameTests() {}

    private static boolean facesSideways(BlockState s) {
        for (Property<?> p : s.getProperties()) {
            Object v = s.getValue(p);
            if (v instanceof Direction d && d.getAxis().isHorizontal()) return true;
            if (v instanceof Direction.Axis a && a.isHorizontal()) return true;
        }
        return false;
    }

    @GameTest(template = "workshop_empty")
    public static void everyFacingBlockTurns(GameTestHelper t) {
        List<String> bad = new ArrayList<>();
        int blocks = 0;
        for (var e : ForgeRegistries.BLOCKS.getEntries()) {
            if (!e.getKey().location().getNamespace().equals(RelicForge.MODID)) continue;
            Block b = e.getValue();
            boolean counted = false, failed = false;
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                if (!facesSideways(s)) continue;
                if (!counted) {
                    blocks++;
                    counted = true;
                }
                BlockState once = s.rotate(Rotation.CLOCKWISE_90);
                BlockState back = once.rotate(Rotation.CLOCKWISE_90).rotate(Rotation.CLOCKWISE_90).rotate(Rotation.CLOCKWISE_90);
                if (once == s || back != s) {
                    failed = true;
                    break;
                }
            }
            if (failed) bad.add(e.getKey().location().getPath());
        }
        // Plan 07 asks for the cost of waterlogging: the states added to the part, station and lab blocks (half their count).
        int wet = 0;
        for (Block b : ForgeRegistries.BLOCKS.getValues()) {
            if (b instanceof com.jams.relicforge.block.forge.ForgePartBlock || b instanceof com.jams.relicforge.block.WorkshopStationBlock
                    || b instanceof com.jams.relicforge.block.LabStationBlock) wet += b.getStateDefinition().getPossibleStates().size() / 2;
        }
        RelicForge.LOGGER.info("BlockFeelGameTests: {} facing blocks checked, {} do not turn {}; waterlogging added {} states", blocks, bad.size(), bad, wet);
        if (!bad.isEmpty()) t.fail(bad.size() + " of " + blocks + " facing blocks don't turn: " + bad);
        t.succeed();
    }

    @GameTest(template = "workshop_empty")
    public static void pickBlockGivesTheBlocksItem(GameTestHelper t) {
        List<String> bad = new ArrayList<>();
        BlockPos at = t.absolutePos(new BlockPos(1, 1, 1));
        for (var e : ForgeRegistries.BLOCKS.getEntries()) {
            if (!e.getKey().location().getNamespace().equals(RelicForge.MODID)) continue;
            Block b = e.getValue();
            if (b.asItem() == Items.AIR) continue;
            ItemStack clone = b.getCloneItemStack(t.getLevel(), at, b.defaultBlockState());
            if (clone.isEmpty() || clone.getItem() != b.asItem()) bad.add(e.getKey().location().getPath());
        }
        if (!bad.isEmpty()) t.fail(bad.size() + " blocks pick the wrong item: " + bad);
        t.succeed();
    }
}
