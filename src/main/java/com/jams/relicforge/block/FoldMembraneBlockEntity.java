package com.jams.relicforge.block;

import com.jams.relicforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.TheEndPortalBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The fold membrane's window into the void (photo booth 2026-12-07: "a window into space"): holds nothing, never
 * ticks. It is an end portal's block entity so {@code client.FoldMembraneRenderer} can draw it with the end portal's
 * starfield; faces against another membrane or a solid block are skipped (the portal's own shouldRenderFace).
 */
public class FoldMembraneBlockEntity extends TheEndPortalBlockEntity {
    public FoldMembraneBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FOLD_MEMBRANE.get(), pos, state);
    }
}
