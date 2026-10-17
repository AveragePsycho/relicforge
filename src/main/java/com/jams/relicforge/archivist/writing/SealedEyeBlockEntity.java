package com.jams.relicforge.archivist.writing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Holds where the Sealed Eye's iris is looking, eased towards the nearest player each frame on the client (the
 * renderer moves it), so it turns rather than snaps.
 */
public class SealedEyeBlockEntity extends BlockEntity {
    /** The iris's offset across the eye, -1 to 1 each way, and when it was last eased (client only). */
    public float lookX, lookY;
    public long lastFrame;

    public SealedEyeBlockEntity(BlockPos pos, BlockState state) {
        super(WritingRegistry.SEALED_EYE_BE.get(), pos, state);
    }
}
