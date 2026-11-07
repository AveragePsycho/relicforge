package com.jams.relicforge.block.forge;

import com.jams.relicforge.block.Station;
import com.jams.relicforge.block.WorkshopStationBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * rf750: the Soul Font, the last station a cast piece visits. Lay a similar item on it (use it holding the item;
 * sneak with an empty hand to take it back), then bring the piece: the binding's rings open, and the sacrifice's rarity,
 * stepped by the craft's quality and capped by the font's level, becomes the piece's (core.workshop.SoulRules).
 */
public class SoulFontBlock extends WorkshopStationBlock {
    public SoulFontBlock(Properties properties, double[][] boxes) {
        super(Station.SOUL_FONT, properties, boxes);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SoulFontBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof HeldItemsBlockEntity be) be.dropAll();
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        super.animateTick(state, level, pos, random);
        if (level.getBlockEntity(pos) instanceof SoulFontBlockEntity font && !font.get(0).isEmpty() && random.nextInt(2) == 0) {
            level.addParticle(ParticleTypes.SOUL, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5, pos.getY() + 1.1,
                    pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.5, 0, 0.02, 0);
        }
    }
}
