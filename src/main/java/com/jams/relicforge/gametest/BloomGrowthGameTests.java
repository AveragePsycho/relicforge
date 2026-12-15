package com.jams.relicforge.gametest;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.dress.BloomBlocks;
import com.jams.relicforge.bloom.dress.StackedGrowthBlock;
import com.jams.relicforge.bloom.dress.TripstrandBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Outbreak thread G v3 in game: the long growths hold together and come down together, and the traps go off when
 * something living walks into them.
 */
@GameTestHolder(RelicForge.MODID)
@PrefixGameTestTemplate(false)
public final class BloomGrowthGameTests {
    private BloomGrowthGameTests() {}

    private static final String PLOT = "workshop_empty";

    private static void floor(GameTestHelper t) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) t.setBlock(x, 1, z, Blocks.STONE);
    }

    /** A towering cap stands three blocks tall; breaking its foot brings the whole of it down. */
    @GameTest(template = PLOT)
    public static void aTowerComesDownWhole(GameTestHelper t) {
        floor(t);
        StackedGrowthBlock b = (StackedGrowthBlock) BloomBlocks.TOWERING_CAP.get();
        BlockState[] piece = b.piece(3, false, Direction.NORTH);
        for (int i = 0; i < piece.length; i++) t.setBlock(new BlockPos(2, 2 + i, 2), piece[i]);
        for (int i = 0; i < piece.length; i++) t.assertBlockState(new BlockPos(2, 2 + i, 2), s -> s.is(b), () -> "the piece stands");
        t.destroyBlock(new BlockPos(2, 2, 2));
        t.succeedWhen(() -> {
            t.assertBlockNotPresent(b, new BlockPos(2, 3, 2));
            t.assertBlockNotPresent(b, new BlockPos(2, 4, 2));
        });
    }

    /** Something walking into a tripstrand snaps it. */
    @GameTest(template = PLOT)
    public static void aTripstrandSnaps(GameTestHelper t) {
        floor(t);
        t.setBlock(new BlockPos(2, 2, 2), BloomBlocks.TRIPSTRAND.get().defaultBlockState().setValue(TripstrandBlock.AXIS, Direction.Axis.X));
        t.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
        t.succeedWhen(() -> t.assertBlockNotPresent(BloomBlocks.TRIPSTRAND.get(), new BlockPos(2, 2, 2)));
    }

    /** Something stepping on a spore mine bursts it. */
    @GameTest(template = PLOT)
    public static void aSporeMineBursts(GameTestHelper t) {
        floor(t);
        t.setBlock(new BlockPos(2, 2, 2), BloomBlocks.SPORE_MINE.get());
        t.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
        t.succeedWhen(() -> t.assertBlockNotPresent(BloomBlocks.SPORE_MINE.get(), new BlockPos(2, 2, 2)));
    }

    /** A snare mat holds what walks onto it, and stays put. */
    @GameTest(template = PLOT)
    public static void aSnareMatHolds(GameTestHelper t) {
        floor(t);
        t.setBlock(new BlockPos(2, 2, 2), BloomBlocks.SNARE_MAT.get());
        var pig = t.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
        t.succeedWhen(() -> {
            t.assertBlockPresent(BloomBlocks.SNARE_MAT.get(), new BlockPos(2, 2, 2));
            if (pig.getPersistentData().getLong("relicforge_snare_held") <= 0) t.fail("not held yet");
        });
    }
}
