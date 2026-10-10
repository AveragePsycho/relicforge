package com.jams.relicforge.client.blight;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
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
 * Textures larger than a block (rf205). The model shows the top-left cell of a sheet {@code cells} across on every
 * face; this moves each face's UVs to the cell its block's position picks.
 * <ul>
 *   <li>{@link Mode#LARGE}: the cell follows the position across the face, so a 32 px panel spans 2x2 blocks on any
 *   wall, floor or ceiling (plating, chitin).</li>
 *   <li>{@link Mode#GLYPH}: one cell for the whole block, hashed from its position, so a wall of glyph plates reads as
 *   writing (one glyph a block, the same on all its faces).</li>
 *   <li>{@link Mode#CONNECTED}: a 4x4 sheet whose column is the block's place across a panel (alone, first, middle,
 *   last) and whose row its place down it; neighbours on the same face of the same block join it, in panels of up to
 *   {@link #PANEL} blocks a side on a fixed grid, so plating always has a frame round it (plating).</li>
 * </ul>
 * Only culled (whole-face) quads move; anything else is drawn as baked.
 */
public class TiledModel extends BakedModelWrapper<BakedModel> {
    public enum Mode { LARGE, GLYPH, CONNECTED }

    /** The largest connected panel, in blocks a side. */
    public static final int PANEL = 3;

    public static final ModelProperty<Long> POS = new ModelProperty<>();

    private final Mode mode;
    private final int cells;
    private final Map<Integer, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    public TiledModel(BakedModel original, Mode mode, int cells) {
        super(original);
        this.mode = mode;
        this.cells = cells;
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull ModelData data) {
        if (mode == Mode.CONNECTED) return data.derive().with(POS, roles(level, pos, state)).build();
        return data.derive().with(POS, pos.asLong()).build();
    }

    /** Every face's connected cell, four bits a face (by direction ordinal). */
    static long roles(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        long out = 0;
        for (Direction side : Direction.values()) {
            Direction[] uv = axes(side);
            int h = place(level, pos, state, uv[0]), v = place(level, pos, state, uv[1]);
            out |= (long) (h + 4 * v) << (side.ordinal() * 4);
        }
        return out;
    }

    /** The world directions a face's texture runs across (u) and down (v), as vanilla's default face UVs do. */
    static Direction[] axes(Direction side) {
        return switch (side) {
            case DOWN -> new Direction[]{Direction.EAST, Direction.NORTH};
            case UP -> new Direction[]{Direction.EAST, Direction.SOUTH};
            case NORTH -> new Direction[]{Direction.WEST, Direction.DOWN};
            case SOUTH -> new Direction[]{Direction.EAST, Direction.DOWN};
            case WEST -> new Direction[]{Direction.SOUTH, Direction.DOWN};
            case EAST -> new Direction[]{Direction.NORTH, Direction.DOWN};
        };
    }

    /** The block's place along {@code dir} in its panel: 0 alone, 1 first, 2 middle, 3 last. */
    static int place(BlockAndTintGetter level, BlockPos pos, BlockState state, Direction dir) {
        int a = pos.getX() * dir.getStepX() + pos.getY() * dir.getStepY() + pos.getZ() * dir.getStepZ();
        return com.jams.relicforge.core.blight.Panels.place(a, level.getBlockState(pos.relative(dir)).is(state.getBlock()),
                level.getBlockState(pos.relative(dir.getOpposite())).is(state.getBlock()), PANEL);
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand,
                                             @NotNull ModelData data, @Nullable RenderType type) {
        List<BakedQuad> quads = originalModel.getQuads(state, side, rand, data, type);
        Long p = data.get(POS);
        if (side == null || p == null || quads.isEmpty()) return quads;
        int cell = cell(side, p);
        if (cell == 0) return quads;
        int key = (side.ordinal() * cells * cells + cell) * 2 + (type == null ? 0 : 1);
        return cache.computeIfAbsent(key, k -> shifted(quads, cell));
    }

    /** The cell (u + v * cells) a block shows on its {@code side}, from its model data (its position, or its roles). */
    int cell(Direction side, long p) {
        if (mode == Mode.CONNECTED) return (int) ((p >>> (side.ordinal() * 4)) & 15);
        BlockPos pos = BlockPos.of(p);
        if (mode == Mode.GLYPH) return Math.floorMod((int) (Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()) >>> 16), cells * cells);
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        // Across and down each face's texture, in world terms (vanilla's default face UVs).
        int a, b;
        switch (side) {
            case DOWN -> { a = x; b = -z; }
            case UP -> { a = x; b = z; }
            case NORTH -> { a = -x; b = -y; }
            case SOUTH -> { a = x; b = -y; }
            case WEST -> { a = z; b = -y; }
            default -> { a = -z; b = -y; }
        }
        return Math.floorMod(a, cells) + Math.floorMod(b, cells) * cells;
    }

    private List<BakedQuad> shifted(List<BakedQuad> quads, int cell) {
        int cu = cell % cells, cv = cell / cells;
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad q : quads) {
            var sprite = q.getSprite();
            float du = (sprite.getU1() - sprite.getU0()) * cu / cells;
            float dv = (sprite.getV1() - sprite.getV0()) * cv / cells;
            int[] v = q.getVertices().clone();
            int stride = v.length / 4;
            for (int i = 0; i < 4; i++) {
                int o = i * stride;
                v[o + 4] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 4]) + du);
                v[o + 5] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 5]) + dv);
            }
            out.add(new BakedQuad(v, q.getTintIndex(), q.getDirection(), sprite, q.isShade(), q.hasAmbientOcclusion()));
        }
        return List.copyOf(out);
    }
}
