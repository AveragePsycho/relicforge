package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightVeinBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The vein's model (rf194): on each face it holds, a lumpy node, and an arm out to every edge a neighbouring vein
 * meets ({@link BlightVeinBlock#links}), so strands run on block to block like redstone, over any face and round any
 * corner. Every part has a chitin layer and a lit layer over it that the Hive's colour tints (tint index 0); the lit
 * layer's pulse is an animated texture, so all of a Hive's strands beat together.
 */
public class VeinModel extends BakedModelWrapper<BakedModel> {
    public static final ModelProperty<Long> LINKS = new ModelProperty<>();
    /** How far in from the face each layer sits: chitin under light, nodes over arms (so no two coincide). */
    private static final float ARM = 0.006f, NODE = 0.0075f, ARM_GLOW = 0.009f, NODE_GLOW = 0.0105f;

    private final Map<Long, List<BakedQuad>> cache = new ConcurrentHashMap<>();
    private TextureAtlasSprite arm, armGlow, node, nodeGlow;

    public VeinModel(BakedModel original) {
        super(original);
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull ModelData data) {
        return data.derive().with(LINKS, BlightVeinBlock.links(level, pos, state)).build();
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand) {
        return getQuads(state, side, rand, ModelData.EMPTY, null);
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                             @NotNull ModelData data, @Nullable RenderType type) {
        if (state == null || side != null) return List.of();
        Long l = data.get(LINKS);
        long links = l == null ? 0 : l;
        int faces = 0;
        for (Direction d : Direction.values()) if (MultifaceBlock.hasFace(state, d)) faces |= 1 << d.ordinal();
        final int f = faces;
        return cache.computeIfAbsent((links << 6) | faces, k -> build(f, links));
    }

    private List<BakedQuad> build(int faces, long links) {
        if (arm == null) {
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            arm = atlas.apply(new ResourceLocation(RelicForge.MODID, "block/blight_vein_arm"));
            armGlow = atlas.apply(new ResourceLocation(RelicForge.MODID, "block/blight_vein_arm_glow"));
            node = atlas.apply(new ResourceLocation(RelicForge.MODID, "block/blight_vein_node"));
            nodeGlow = atlas.apply(new ResourceLocation(RelicForge.MODID, "block/blight_vein_node_glow"));
        }
        List<BakedQuad> out = new ArrayList<>();
        for (Direction face : Direction.values()) {
            if ((faces & (1 << face.ordinal())) == 0) continue;
            Direction first = null;
            for (Direction edge : Direction.values()) {
                if (edge.getAxis() == face.getAxis()) continue;
                if (first == null) first = edge;
                if ((links & BlightVeinBlock.bit(face, edge)) == 0) continue;
                out.add(quad(face, edge, ARM, arm, false));
                out.add(quad(face, edge, ARM_GLOW, armGlow, true));
            }
            out.add(quad(face, first, NODE, node, false));
            out.add(quad(face, first, NODE_GLOW, nodeGlow, true));
        }
        return List.copyOf(out);
    }

    /**
     * A full-face quad on the vein's {@code face} (the side its support is on), {@code in} from it, its texture's top
     * edge toward {@code edge}: the arm sprite reaches from the middle out over that edge.
     */
    private static BakedQuad quad(Direction face, Direction edge, float in, TextureAtlasSprite sprite, boolean glow) {
        float[] n = {-face.getStepX(), -face.getStepY(), -face.getStepZ()}; // out from the support
        float[] b = {edge.getStepX(), edge.getStepY(), edge.getStepZ()};
        float[] a = {b[1] * n[2] - b[2] * n[1], b[2] * n[0] - b[0] * n[2], b[0] * n[1] - b[1] * n[0]}; // a x b = n
        float[] c = {0.5f - n[0] * (0.5f - in), 0.5f - n[1] * (0.5f - in), 0.5f - n[2] * (0.5f - in)};
        float[][] st = {{0, 0}, {0, 1}, {1, 1}, {1, 0}}; // counter-clockwise seen from n
        int[] v = new int[32];
        int normal = (((int) (n[0] * 127)) & 0xFF) | ((((int) (n[1] * 127)) & 0xFF) << 8) | ((((int) (n[2] * 127)) & 0xFF) << 16);
        for (int i = 0; i < 4; i++) {
            float s = st[i][0], t = st[i][1];
            int o = i * 8;
            for (int k = 0; k < 3; k++) v[o + k] = Float.floatToRawIntBits(c[k] + a[k] * (s - 0.5f) + b[k] * (0.5f - t));
            v[o + 3] = -1;
            v[o + 4] = Float.floatToRawIntBits(sprite.getU(s * 16));
            v[o + 5] = Float.floatToRawIntBits(sprite.getV(t * 16));
            v[o + 6] = 0;
            v[o + 7] = normal;
        }
        return new BakedQuad(v, glow ? 0 : -1, face.getOpposite(), sprite, !glow);
    }
}
