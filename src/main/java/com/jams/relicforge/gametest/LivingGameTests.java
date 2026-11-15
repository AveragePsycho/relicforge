package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.block.living.LivingBlockEntity;
import com.jams.relicforge.block.living.LivingHeal;
import com.jams.relicforge.registry.StationPartBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Plan 01 (living blocks): a moving part's block gets its block entity when placed, and a block saved without one (placed
 * before parts moved) gets it back when its chunk is healed (block.living.LivingHeal), so its part is drawn in old worlds.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class LivingGameTests {
    private LivingGameTests() {}

    @GameTest(template = "workshop_empty")
    public static void kilnBellowsHasItsBlockEntityAndHealsWithoutOne(GameTestHelper t) {
        t.setBlock(4, 2, 4, StationPartBlocks.BLOCKS.get("bellows").get());
        BlockPos at = t.absolutePos(new BlockPos(4, 2, 4));
        if (!(t.getLevel().getBlockEntity(at) instanceof LivingBlockEntity)) t.fail("a placed Kiln Bellows has a living block entity");
        t.getLevel().removeBlockEntity(at);
        if (t.getLevel().getBlockEntity(at) != null) t.fail("the block entity is gone, as in a world saved before");
        int healed = LivingHeal.heal(t.getLevel().getChunkAt(at));
        if (healed < 1) t.fail("the heal found the bare bellows, healed " + healed);
        if (!(t.getLevel().getBlockEntity(at) instanceof LivingBlockEntity)) t.fail("the heal gives it back its living block entity");
        t.succeed();
    }

    @GameTest(template = "workshop_empty")
    public static void everyLivingPartBlockHasABlockEntity(GameTestHelper t) {
        int n = 0;
        for (var block : StationPartBlocks.BLOCKS.values()) {
            if (!(block.get() instanceof com.jams.relicforge.block.living.LivingPartBlock)) continue;
            t.setBlock(2, 2, 2, block.get());
            if (!(t.getLevel().getBlockEntity(t.absolutePos(new BlockPos(2, 2, 2))) instanceof LivingBlockEntity))
                t.fail(block.getId() + " has no living block entity");
            n++;
        }
        if (n < 3) t.fail("expected at least 3 living part blocks, found " + n);
        t.succeed();
    }
}
