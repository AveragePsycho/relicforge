package com.jams.relicforge.client;

import com.jams.relicforge.block.FoldMembraneBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;

/** Draws the fold membrane as a whole cube of the end portal's parallax starfield: a window into the void round a
 *  pocket realm, the same from every side (the end portal draws only a sunk top). */
public class FoldMembraneRenderer extends TheEndPortalRenderer<FoldMembraneBlockEntity> {
    public FoldMembraneRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected float getOffsetUp() {
        return 1.0f;
    }

    @Override
    protected float getOffsetDown() {
        return 0.0f;
    }
}
