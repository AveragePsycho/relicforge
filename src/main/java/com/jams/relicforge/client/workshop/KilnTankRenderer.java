package com.jams.relicforge.client.workshop;

import com.jams.relicforge.block.forge.KilnTankBlock;
import com.jams.relicforge.block.forge.KilnTankBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * rf779d (Jams 2026-11-08: Kiln Tanks "that share a face being visually the same tank, their contained contents reflecting
 * as much"): the fuel standing in a group of joined Kiln Tanks, drawn as one column. The tank models hold no fuel; their
 * joins are the six PipeBlock direction properties (true where the neighbour is another Kiln Tank). The group's fuel stands
 * at FILL/4 of the group's whole inner height (Kilns.gauges writes the same FILL to every tank of a kiln); each tank draws
 * its own slice of that, open where it's joined, so a stack reads as one tank with one surface. Lava glows and churns;
 * coal lies as a dull heap.
 * <p>
 * Inner box per tank (the models thread's numbers): x/z 0.5..15.5, out to the block edge on a joined side; y from 2 px
 * (0 when joined below) to 14 px (16 when joined above).
 */
public class KilnTankRenderer implements BlockEntityRenderer<KilnTankBlockEntity> {
    private static final ResourceLocation LAVA = new ResourceLocation("block/lava_still"), COAL = new ResourceLocation("block/coal_block");
    private static final double IN = 0.5 / 16, FLOOR = 2 / 16.0, LID = 14 / 16.0;
    /** How many joined tanks one group may span before it's treated as its own column (a guard, not a rule). */
    private static final int MAX = 64;

    public KilnTankRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(KilnTankBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        BlockState st = be.getBlockState();
        if (level == null || !(st.getBlock() instanceof KilnTankBlock)) return;
        int fill = st.getValue(KilnTankBlock.FILL);
        if (fill <= 0) return;
        boolean lava = st.getValue(KilnTankBlock.LAVA);
        BlockPos pos = be.getBlockPos();
        // The group's inner floor and lid, in world y.
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (BlockPos p : group(level, pos)) {
            BlockState s = level.getBlockState(p);
            lo = Math.min(lo, p.getY() + (joined(s, Direction.DOWN) ? 0 : FLOOR));
            hi = Math.max(hi, p.getY() + (joined(s, Direction.UP) ? 1 : LID));
        }
        double surface = lo + (hi - lo) * fill / 4.0;
        double y0 = pos.getY() + (joined(st, Direction.DOWN) ? 0 : FLOOR), y1 = Math.min(surface, pos.getY() + (joined(st, Direction.UP) ? 1 : LID));
        if (y1 <= y0 + 1e-4) return;
        boolean top = surface < pos.getY() + (joined(st, Direction.UP) ? 1 : LID) - 1e-4;
        double x0 = joined(st, Direction.WEST) ? 0 : IN, x1 = joined(st, Direction.EAST) ? 1 : 1 - IN;
        double z0 = joined(st, Direction.NORTH) ? 0 : IN, z1 = joined(st, Direction.SOUTH) ? 1 : 1 - IN;
        float ly0 = (float) (y0 - pos.getY()), ly1 = (float) (y1 - pos.getY());
        if (lava) {
            // A slow swell on lava, the same at every tank's matching edge so the column's surface is unbroken.
            float t = level.getGameTime() + partial;
            ly1 -= (float) (top ? 0.03 + 0.012 * Math.sin(t * 0.06) : 0);
        }
        TextureAtlasSprite s = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(lava ? LAVA : COAL);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        int lit = lava ? LightTexture.FULL_BRIGHT : light;
        int rgb = lava ? 0xFFFFFF : 0xB0B0B0;
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float a = (float) x0, b = (float) x1, c = (float) z0, d = (float) z1;
        if (top) quad(vc, m, n, s, a, ly1, c, a, ly1, d, b, ly1, d, b, ly1, c, a, c, b, d, rgb, lit, 0, 1, 0);
        if (!joined(st, Direction.DOWN)) quad(vc, m, n, s, a, ly0, d, a, ly0, c, b, ly0, c, b, ly0, d, a, c, b, d, rgb, lit, 0, -1, 0);
        float v0 = 1 - ly1, v1 = 1 - ly0;
        if (!joined(st, Direction.NORTH)) quad(vc, m, n, s, b, ly1, c, b, ly0, c, a, ly0, c, a, ly1, c, a, v0, b, v1, rgb, lit, 0, 0, -1);
        if (!joined(st, Direction.SOUTH)) quad(vc, m, n, s, a, ly1, d, a, ly0, d, b, ly0, d, b, ly1, d, a, v0, b, v1, rgb, lit, 0, 0, 1);
        if (!joined(st, Direction.WEST)) quad(vc, m, n, s, a, ly1, c, a, ly0, c, a, ly0, d, a, ly1, d, c, v0, d, v1, rgb, lit, -1, 0, 0);
        if (!joined(st, Direction.EAST)) quad(vc, m, n, s, b, ly1, d, b, ly0, d, b, ly0, c, b, ly1, c, c, v0, d, v1, rgb, lit, 1, 0, 0);
    }

    /** Whether the tank in state {@code s} is joined to another on side {@code d} (false on a model without joins). */
    private static boolean joined(BlockState s, Direction d) {
        BooleanProperty p = PipeBlock.PROPERTY_BY_DIRECTION.get(d);
        return s.hasProperty(p) && s.getValue(p);
    }

    /** The joined tanks {@code pos} belongs to, walked through their joins. */
    private static Set<BlockPos> group(Level level, BlockPos pos) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(pos);
        queue.add(pos);
        while (!queue.isEmpty() && seen.size() < MAX) {
            BlockPos p = queue.poll();
            BlockState s = level.getBlockState(p);
            for (Direction d : Direction.values()) {
                if (!joined(s, d)) continue;
                BlockPos o = p.relative(d);
                if (level.getBlockState(o).getBlock() instanceof KilnTankBlock && seen.add(o)) queue.add(o);
            }
        }
        return seen;
    }

    /** A quad, corners top-left, bottom-left, bottom-right, top-right; uv (u0,v0) top-left to (u1,v1) bottom-right, 0-1. */
    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1,
                             float z1, float x2, float y2, float z2, float x3, float y3, float z3, double u0, double v0, double u1, double v1,
                             int rgb, int light, float nx, float ny, float nz) {
        vert(vc, m, n, s, x0, y0, z0, u0, v0, rgb, light, nx, ny, nz);
        vert(vc, m, n, s, x1, y1, z1, u0, v1, rgb, light, nx, ny, nz);
        vert(vc, m, n, s, x2, y2, z2, u1, v1, rgb, light, nx, ny, nz);
        vert(vc, m, n, s, x3, y3, z3, u1, v0, rgb, light, nx, ny, nz);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, TextureAtlasSprite s, float x, float y, float z, double u, double v,
                             int rgb, int light, float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255)
                .uv(s.getU(Math.max(0, Math.min(16, u * 16))), s.getV(Math.max(0, Math.min(16, v * 16))))
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
