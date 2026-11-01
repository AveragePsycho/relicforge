package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.backrooms.RegionPlaqueBlock;
import com.jams.relicforge.backrooms.RegionPlaqueBlockEntity;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.backrooms.RegionCodes;
import com.jams.relicforge.core.secret.HouseScript;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * A region plaque (secrets step 1): the wall it took the place of, then on each face a dark split-flap plate with three
 * House Script glyphs in cream stencil strokes: the code of the region through the doorway, like a sign over a door.
 * When that region moves on, its flaps clatter through a few glyphs (each top flap folding down over the one below) before the new code
 * lands.
 */
public class RegionPlaqueRenderer implements BlockEntityRenderer<RegionPlaqueBlockEntity> {
    /** Ticks each flap takes, and how many flaps go by before the new glyph lands. */
    static final int FLAP = 3, FLAPS = 5;
    static final int PLATE = 0xFF1C1915, CELL = 0xFF2E2923, SPLIT = 0xFF0E0C0A, INK = 0xFFE6D6A4;
    /** Plate size on the face (blocks), and how far each layer stands proud of it. */
    static final float PW = 0.8125f, PH = 0.375f, LIFT = 0.004f;

    public RegionPlaqueRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public void render(RegionPlaqueBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        BlockState look = be.look();
        boolean alongX = be.getBlockState().getValue(RegionPlaqueBlock.AXIS) == Direction.Axis.X;
        Direction lowFace = alongX ? Direction.WEST : Direction.NORTH;
        long now = level.getGameTime();
        if (be.getBlockState().getValue(RegionPlaqueBlock.HANGING)) {
            // rf664: a small sign on two chains under a flush lintel, the same plate on both faces.
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
            int here = LevelRenderer.getLightColor(level, pos);
            hangingBody(pose, vc, alongX, here);
            hung(pose, vc, lowFace, be.code(false), be.highBefore, be.highFlipped, now, partial, here, level, pos);
            hung(pose, vc, lowFace.getOpposite(), be.code(true), be.lowBefore, be.lowFlipped, now, partial, here, level, pos);
            return;
        }
        int lowLight = LevelRenderer.getLightColor(level, pos.relative(lowFace));
        int highLight = LevelRenderer.getLightColor(level, pos.relative(lowFace.getOpposite()));
        if (!look.isAir() && look.getRenderShape() == RenderShape.MODEL)
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(look, pose, buffers, Math.max(lowLight, highLight), OverlayTexture.NO_OVERLAY);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        // Like a sign over a door, each face names the room through the doorway: the one on the far side.
        face(pose, vc, lowFace, be.code(false), be.highBefore, be.highFlipped, now, partial, lowLight, level, pos);
        face(pose, vc, lowFace.getOpposite(), be.code(true), be.lowBefore, be.lowFlipped, now, partial, highLight, level, pos);
    }

    /** Hanging sign: plate scale, how far its centre sits below the block's middle, half its thickness, chain colour. */
    static final float HANG_SCALE = 0.8f, HANG_DROP = 0.05f, HANG_HALF = 0.04f;
    static final int CHAIN = 0xFF3A3632;

    /** One face of a hanging sign: its plate (smaller, a little thick) and the two chains up to the lintel. */
    private static void hung(PoseStack pose, VertexConsumer vc, Direction face, int code, int before, long flipped,
                             long now, float partial, int light, Level level, BlockPos pos) {
        plate(pose, vc, face, code, before, flipped, now, partial, light, level, pos, HANG_HALF, -HANG_DROP, HANG_SCALE);
    }

    /**
     * rf669: a hanging sign's solid body (a closed box, so it isn't see-through from the side or below) and its two
     * chains as square rods from the box's top up into the lintel. Drawn once, in the block's own frame.
     */
    private static void hangingBody(PoseStack pose, VertexConsumer vc, boolean alongX, int light) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        if (alongX) pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(90));   // the plate's faces look along x
        Matrix4f m = pose.last().pose();
        float hw = PW * HANG_SCALE / 2, hh = PH * HANG_SCALE / 2, top = -HANG_DROP + hh, bottom = -HANG_DROP - hh;
        box(vc, m, -hw, bottom, -HANG_HALF, hw, top, HANG_HALF, PLATE, light);
        float cx = hw * 0.7f, cw = 0.018f;
        for (float x : new float[] {-cx, cx}) box(vc, m, x - cw, top, -cw, x + cw, 0.5f, cw, CHAIN, light);
        pose.popPose();
    }

    /** A closed box, every face drawn (no culling), each face's normal outward. */
    private static void box(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light) {
        float[][][] faces = {
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}},
                {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {0, 0, -1}},
                {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {1, 0, 0}},
                {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}},
                {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}},
        };
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        for (float[][] f : faces) {
            for (int i = 0; i < 4; i++)
                vc.vertex(m, f[i][0], f[i][1], f[i][2]).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(f[4][0], f[4][1], f[4][2]).endVertex();
        }
    }

    /** One face's plate and glyphs. */
    private static void face(PoseStack pose, VertexConsumer vc, Direction face, int code, int before, long flipped,
                             long now, float partial, int light, Level level, BlockPos pos) {
        plate(pose, vc, face, code, before, flipped, now, partial, light, level, pos, 0.5f, 0, 1);
    }

    /** A plate and its glyphs on {@code face}, {@code out} from the block's middle, raised {@code dy}, scaled. */
    private static void plate(PoseStack pose, VertexConsumer vc, Direction face, int code, int before, long flipped,
                              long now, float partial, int light, Level level, BlockPos pos, float out, float dy, float scale) {
        if (code < 0) return;
        pose.pushPose();
        // Into the face's own frame: origin at the face's middle, x to the viewer's right, y up, z out of the wall.
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(0, dy, out);
        pose.scale(scale, scale, 1);
        Matrix4f m = pose.last().pose();
        int nx = face.getStepX(), nz = face.getStepZ();
        quad(vc, m, -PW / 2, -PH / 2, PW / 2, PH / 2, LIFT, PLATE, light, nx, nz);
        int[] glyphs = RegionCodes.unpack(code), old = before < 0 ? glyphs : RegionCodes.unpack(before);
        float cw = 0.22f, gap = (PW - 3 * cw) / 4, ch = PH - 2 * gap;
        for (int i = 0; i < RegionCodes.LENGTH; i++) {
            float x0 = -PW / 2 + gap + i * (cw + gap), y0 = -ch / 2;
            // The clatter: each slot starts a little after the one to its left.
            float age = now - flipped + partial - i * 2;
            int shown = glyphs[i], next = glyphs[i];
            float fold = 0;
            if (age >= 0 && age < FLAP * FLAPS) {
                int k = (int) (age / FLAP);
                shown = k == 0 ? old[i] : Math.floorMod(old[i] * 7 + k * 13 + i, HouseScript.COUNT);
                next = k == FLAPS - 1 ? glyphs[i] : Math.floorMod(old[i] * 7 + (k + 1) * 13 + i, HouseScript.COUNT);
                fold = (age % FLAP) / FLAP;
                if (age % FLAP < partial + 0.5f && age > 0) click(level, pos, i);
            } else if (age < 0 && flipped != Long.MIN_VALUE && now - flipped < FLAP * FLAPS + 8) {
                shown = old[i];
            }
            quad(vc, m, x0, y0, x0 + cw, y0 + ch, LIFT * 2, CELL, light, nx, nz);
            // Bottom half: the glyph showing (or, once the flap is past halfway, the next one's bottom).
            glyph(vc, m, fold > 0.5f ? next : shown, x0, y0, cw, ch, y0, y0 + ch / 2, 1, light, nx, nz);
            // Top half: the next glyph behind, the falling flap (the shown glyph's top) folding down over it.
            if (fold > 0) {
                glyph(vc, m, next, x0, y0, cw, ch, y0 + ch / 2, y0 + ch, 1, light, nx, nz);
                float squash = (float) Math.abs(Math.cos(fold * Math.PI));
                if (fold < 0.5f) {
                    quad(vc, m, x0, y0 + ch / 2, x0 + cw, y0 + ch / 2 + ch / 2 * squash, LIFT * 4, CELL, light, nx, nz);
                    glyph(vc, m, shown, x0, y0, cw, ch, y0 + ch / 2, y0 + ch, squash, light, nx, nz);
                }
            } else {
                glyph(vc, m, shown, x0, y0, cw, ch, y0 + ch / 2, y0 + ch, 1, light, nx, nz);
            }
            quad(vc, m, x0, -0.004f, x0 + cw, 0.004f, LIFT * 5, SPLIT, light, nx, nz);
        }
        pose.popPose();
    }

    /** A clack per flap, quiet, once per slot (the client hears its own plaques). */
    private static long lastClick;

    private static void click(Level level, BlockPos pos, int slot) {
        long t = level.getGameTime() * 4 + slot;
        if (t == lastClick) return;
        lastClick = t;
        level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.WOODEN_BUTTON_CLICK_ON,
                SoundSource.BLOCKS, 0.15f, 1.6f + slot * 0.1f, false);
    }

    /**
     * Glyph {@code g}'s strokes inside the cell (x0, y0, w, h), clipped to the band [lo, hi] of the cell's height and
     * squashed toward lo by {@code squash} (a falling flap). Stencilled: each stroke stops short of its nodes.
     */
    private static void glyph(VertexConsumer vc, Matrix4f m, int g, float x0, float y0, float w, float h,
                              float lo, float hi, float squash, int light, int nx, int nz) {
        float gx = x0 + w * 0.2f, gy = y0 + h * 0.14f, sw = w * 0.6f / 2, sh = h * 0.72f / 2, t = w * 0.075f;
        for (int[] s : HouseScript.strokes(g)) {
            float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
            float ex = (bx - ax) * 0.16f, ey = (by - ay) * 0.16f;
            float qx0 = Math.min(ax + ex, bx - ex) - t, qx1 = Math.max(ax + ex, bx - ex) + t;
            float qy0 = Math.min(ay + ey, by - ey) - t, qy1 = Math.max(ay + ey, by - ey) + t;
            qy0 = Math.max(qy0, lo);
            qy1 = Math.min(qy1, hi);
            if (qy1 <= qy0) continue;
            qy0 = lo + (qy0 - lo) * squash;
            qy1 = lo + (qy1 - lo) * squash;
            quad(vc, m, qx0, qy0, qx1, qy1, LIFT * 3 + (squash < 1 ? LIFT * 2 : 0), INK, light, nx, nz);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float z, int argb,
                             int light, int nx, int nz) {
        int a = argb >>> 24, r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        vc.vertex(m, x0, y0, z).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y0, z).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x1, y1, z).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
        vc.vertex(m, x0, y1, z).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nx, 0, nz).endVertex();
    }
}
