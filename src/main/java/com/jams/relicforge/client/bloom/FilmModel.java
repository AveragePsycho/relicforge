package com.jams.relicforge.client.bloom;

import com.jams.relicforge.bloom.dress.BloomFilmBlock;
import com.jams.relicforge.bloom.dress.GrowthBlock;
import com.jams.relicforge.core.dressing.FilmPattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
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

/**
 * The particulate Bloom film (thread G v3). Each film face is drawn from its place in one world-wide speck field
 * (core {@link FilmPattern}), its thickness blended from the film round it, so patches neither repeat block to block nor
 * end in block squares. The neighbours are read once per chunk build (model data), the quads made then: no per-frame
 * cost, and a face whose corners agree is still one quad. Without model data (an item, a piston) it draws as baked.
 */
public class FilmModel extends BakedModelWrapper<BakedModel> {
    /** Corner thresholds by face (Direction 3D value) x 4; NaN where the block has no film on that face. */
    public static final ModelProperty<float[]> CORNERS = new ModelProperty<>();
    public static final ModelProperty<Long> POS = new ModelProperty<>();
    /** The film sits this far off its support (vanilla lichen's 0.1 px). */
    static final float LIFT = 0.1f / 16f;

    public FilmModel(BakedModel original) {
        super(original);
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull ModelData data) {
        float[] c = new float[24];
        java.util.Arrays.fill(c, Float.NaN);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        float[][] around = new float[3][3];
        for (int f = 0; f < 6; f++) {
            Direction d = Direction.from3DDataValue(f);
            if (!state.getValue(MultifaceBlock.getFaceProperty(d))) continue;
            int[] ax = FilmPattern.axes(f);
            for (int db = -1; db <= 1; db++) for (int da = -1; da <= 1; da++) {
                int[] o = new int[3];
                o[ax[0]] += da;
                o[ax[1]] += db;
                m.set(pos.getX() + o[0], pos.getY() + o[1], pos.getZ() + o[2]);
                BlockState s = da == 0 && db == 0 ? state : level.getBlockState(m);
                around[db + 1][da + 1] = s.getBlock() instanceof BloomFilmBlock && s.getValue(MultifaceBlock.getFaceProperty(d))
                        ? FilmPattern.threshold(s.getValue(BloomFilmBlock.LEVEL))
                        : s.getBlock() instanceof GrowthBlock ? Float.NaN : FilmPattern.NONE;   // growth: film runs on under it
            }
            float own = around[1][1];
            for (float[] row : around) for (int k = 0; k < 3; k++) if (Float.isNaN(row[k])) row[k] = own;
            float[] k = FilmPattern.corners(around);
            System.arraycopy(k, 0, c, f * 4, 4);
        }
        return data.derive().with(CORNERS, c).with(POS, pos.asLong()).build();
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                             @NotNull ModelData data, @Nullable RenderType type) {
        float[] c = data.get(CORNERS);
        Long p = data.get(POS);
        if (state == null || c == null || p == null || !(state.getBlock() instanceof BloomFilmBlock)) {
            return originalModel.getQuads(state, side, rand, data, type);
        }
        if (side != null) return List.of();
        boolean ashen = state.getValue(GrowthBlock.ASHEN);
        BlockPos pos = BlockPos.of(p);
        List<BakedQuad> out = new ArrayList<>();
        for (int f = 0; f < 6; f++) {
            if (Float.isNaN(c[f * 4])) continue;
            int[] cell = FilmPattern.cell(f, pos.getX(), pos.getY(), pos.getZ());
            for (FilmPattern.Rect r : FilmPattern.rects(c[f * 4], c[f * 4 + 1], c[f * 4 + 2], c[f * 4 + 3])) {
                out.add(quad(f, r, cell, sprite(ashen, r.level())));
            }
        }
        return out;
    }

    /** One rect of film on face {@code f}: flat, {@link #LIFT} off the support, facing away from it. */
    static BakedQuad quad(int f, FilmPattern.Rect r, int[] cell, TextureAtlasSprite sprite) {
        Direction support = Direction.from3DDataValue(f);
        Direction facing = support.getOpposite();
        int[] ax = FilmPattern.axes(f);
        float step = 1f / FilmPattern.STEPS;
        float[] lo = new float[3], hi = new float[3];
        lo[ax[0]] = r.u0() * step;
        hi[ax[0]] = r.u1() * step;
        lo[ax[1]] = r.v0() * step;
        hi[ax[1]] = r.v1() * step;
        int n = support.getAxis().ordinal();   // x 0, y 1, z 2
        float plane = support.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 - LIFT : LIFT;
        lo[n] = plane;
        hi[n] = plane;
        float[] shape = new float[6];
        shape[FaceInfo.Constants.MIN_X] = lo[0];
        shape[FaceInfo.Constants.MIN_Y] = lo[1];
        shape[FaceInfo.Constants.MIN_Z] = lo[2];
        shape[FaceInfo.Constants.MAX_X] = hi[0];
        shape[FaceInfo.Constants.MAX_Y] = hi[1];
        shape[FaceInfo.Constants.MAX_Z] = hi[2];
        FaceInfo info = FaceInfo.fromFacing(facing);
        int[] v = new int[32];
        int normal = (facing.getStepX() * 127 & 255) | (facing.getStepY() * 127 & 255) << 8 | (facing.getStepZ() * 127 & 255) << 16;
        for (int i = 0; i < 4; i++) {
            FaceInfo.VertexInfo vi = info.getVertexInfo(i);
            float x = shape[vi.xFace], y = shape[vi.yFace], z = shape[vi.zFace];
            float[] w = {x, y, z};
            // texel in the 256 px field: the cell's 16 px plus the place across the block
            double u = cell[0] * 16 + w[ax[0]] * 16, vv = cell[1] * 16 + w[ax[1]] * 16;
            int o = i * 8;
            v[o] = Float.floatToRawIntBits(x);
            v[o + 1] = Float.floatToRawIntBits(y);
            v[o + 2] = Float.floatToRawIntBits(z);
            v[o + 3] = -1;
            v[o + 4] = Float.floatToRawIntBits(sprite.getU(u / 16.0));
            v[o + 5] = Float.floatToRawIntBits(sprite.getV(vv / 16.0));
            v[o + 6] = 0;
            v[o + 7] = normal;
        }
        return new BakedQuad(v, -1, facing, sprite, true, true);
    }

    // ------------------------------------------------------------------------------------------ sprites

    private static final ResourceLocation[] NAMES = new ResourceLocation[FilmPattern.LEVELS.length * 2];

    static {
        for (int i = 0; i < FilmPattern.LEVELS.length; i++) {
            NAMES[i] = new ResourceLocation("relicforge", "block/bloom/film_field/overgrown_" + i);
            NAMES[FilmPattern.LEVELS.length + i] = new ResourceLocation("relicforge", "block/bloom/film_field/ashen_" + i);
        }
    }

    /** Looked up each time (a map lookup): the atlas swaps its sprites on a resource reload. */
    static TextureAtlasSprite sprite(boolean ashen, int level) {
        TextureAtlas a = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        return a.getSprite(NAMES[(ashen ? FilmPattern.LEVELS.length : 0) + level]);
    }
}
