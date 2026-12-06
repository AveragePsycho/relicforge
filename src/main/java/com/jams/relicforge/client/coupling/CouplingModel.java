package com.jams.relicforge.client.coupling;

import com.jams.relicforge.block.coupling.CouplingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A Coupling's model (Create integration): the stone it holds, drawn as that stone's own model, so a coupled port
 * looks like the rest of its frame. The flange the Create part bolts to is drawn over it by {@link CouplingRenderer}.
 */
public class CouplingModel extends BakedModelWrapper<BakedModel> {
    public CouplingModel(BakedModel original) {
        super(original);
    }

    private static @Nullable BlockState held(ModelData data) {
        return data.has(CouplingBlockEntity.HELD) ? data.get(CouplingBlockEntity.HELD) : null;
    }

    private static BakedModel model(BlockState held) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(held);
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                             @NotNull ModelData data, @Nullable RenderType type) {
        BlockState held = held(data);
        if (held == null) return super.getQuads(state, side, rand, data, type);
        return model(held).getQuads(held, side, rand, ModelData.EMPTY, type);
    }

    @Override
    public @NotNull ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand, @NotNull ModelData data) {
        BlockState held = held(data);
        return held == null ? super.getRenderTypes(state, rand, data) : model(held).getRenderTypes(held, rand, ModelData.EMPTY);
    }

    @Override
    public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        BlockState held = held(data);
        return held == null ? super.getParticleIcon(data) : model(held).getParticleIcon(ModelData.EMPTY);
    }
}
