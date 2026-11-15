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
        // Level.getBlockEntity would make a fresh one on the spot; CHECK only looks, as a chunk loaded from an old save has none.
        var chunk = t.getLevel().getChunkAt(at);
        if (chunk.getBlockEntity(at, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK) != null)
            t.fail("the block entity is gone, as in a world saved before");
        int healed = LivingHeal.heal(chunk);
        if (healed < 1) t.fail("the heal found the bare bellows, healed " + healed);
        if (!(chunk.getBlockEntity(at, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK) instanceof LivingBlockEntity))
            t.fail("the heal gives it back its living block entity");
        t.succeed();
    }

    @GameTest(template = "workshop_empty")
    public static void everyLivingBlockHasABlockEntityThatDrawsIt(GameTestHelper t) {
        // Every block with moving parts or drops (core.living.LivingSpecs) gets a block entity whose renderer draws them:
        // a living block's own, or a station core's.
        int n = 0;
        StringBuilder bad = new StringBuilder();
        for (com.jams.relicforge.core.living.LivingSpec spec : com.jams.relicforge.core.living.LivingSpecs.all()) {
            var block = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new net.minecraft.resources.ResourceLocation(RelicForge.MODID, spec.block()));
            if (block == null || block == net.minecraft.world.level.block.Blocks.AIR) {
                bad.append(spec.block()).append(" (no block) ");
                continue;
            }
            t.setBlock(2, 2, 2, block);
            var be = t.getLevel().getBlockEntity(t.absolutePos(new BlockPos(2, 2, 2)));
            if (!(be instanceof LivingBlockEntity) && !(be instanceof com.jams.relicforge.block.StationBlockEntity))
                bad.append(spec.block()).append(" (").append(be).append(") ");
            n++;
        }
        RelicForge.LOGGER.info("[living] {} living blocks checked", n);
        if (bad.length() > 0) t.fail("no block entity to draw their parts: " + bad);
        if (n < 20) t.fail("expected at least 20 living blocks, found " + n);
        t.succeed();
    }
}
