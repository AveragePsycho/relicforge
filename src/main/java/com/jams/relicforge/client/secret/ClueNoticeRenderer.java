package com.jams.relicforge.client.secret;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.secret.HouseScript;
import com.jams.relicforge.secret.ClueBlock;
import com.jams.relicforge.secret.ClueBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * A House Script notice (secrets step 6): its line in dark enamel strokes on the cream plate, up to six glyphs a row. A
 * glyph scratched off is a pale scuffed patch where it was. Bells draw nothing here: they're heard. The carriers pass
 * (rf653): a flap board's glyphs on dark flaps (shuffling while it clatters), cut stone's cut into the block's face, a
 * lit stencil lamp's thrown in warm light on the floor before it; a recipe's materials or reagents drawn under theirs.
 */
public class ClueNoticeRenderer implements BlockEntityRenderer<ClueBlockEntity> {
    static final int INK = 0xFF23324A, SCUFF = 0xFFBFB49A;
    /** The plate's face on the block (blocks): 10 x 8 px, centred, 1 px off the wall. */
    static final float PW = 10 / 16f, PH = 8 / 16f, FACE = 0.5f - 1 / 16f, LIFT = 0.003f;

    public ClueNoticeRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public int getViewDistance() {
        return 24;
    }

    /** Flap board: dark tiles, pale strokes; cut stone: deep grey cuts; a lamp's thrown light: warm. */
    static final int FLAP_BG = 0xFF1C1C1E, FLAP_INK = 0xFFE9E4D2, CUT = 0xFF3A3834, LAMP = 0xE0FFD98A;

    @Override
    public void render(ClueBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof ClueBlock b)) return;
        if (b.isBell()) {
            bellLabel(be, pose, buffers, light);
            return;
        }
        int[] glyphs = be.glyphs();
        if (glyphs.length == 0) return;
        Direction face = be.getBlockState().getValue(ClueBlock.FACING);
        ClueBlock.Look look = b.look();
        if (look == ClueBlock.Look.LAMP && !be.getBlockState().getValue(com.jams.relicforge.secret.StencilLampBlock.LIT)) return;
        pose.pushPose();
        float pw = PW, ph = PH;
        int ink = INK, bg = 0;
        if (look == ClueBlock.Look.LAMP) {
            // Thrown on the floor two blocks out, read from the lamp's side.
            net.minecraft.world.phys.Vec3 at = ClueBlockEntity.throwAt(be.getBlockPos(), face);
            pose.translate(at.x - be.getBlockPos().getX(), at.y - be.getBlockPos().getY(), at.z - be.getBlockPos().getZ());
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
            pw = 1.6f;
            ph = 0.9f;
            ink = LAMP;
            light = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
        } else {
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
            switch (look) {
                case FLAPS -> {
                    pose.translate(0, 0, -(0.5f - 2 / 16f) + LIFT);
                    pw = 12 / 16f;
                    ph = 6 / 16f;
                    ink = FLAP_INK;
                    bg = FLAP_BG;
                }
                case STONE -> {
                    pose.translate(0, 0, 0.5f + LIFT);
                    pw = 14 / 16f;
                    ph = 10 / 16f;
                    ink = CUT;
                    BlockPos front = be.getBlockPos().relative(face);
                    if (be.getLevel() != null) light = net.minecraft.client.renderer.LevelRenderer.getLightColor(be.getLevel(), front);
                }
                default -> pose.translate(0, 0, -FACE + LIFT);
            }
        }
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        int nx = face.getStepX(), nz = face.getStepZ();
        String[] items = be.items();
        boolean anyItem = false;
        for (String it : items) anyItem |= !it.isEmpty();
        int rows = glyphs.length > 6 ? 2 : 1, per = (glyphs.length + rows - 1) / rows;
        float rowH = anyItem ? ph * 0.6f : ph;
        float cw = Math.min(pw * 0.9f / per, rowH * 0.8f / rows * 0.75f), ch = cw / 0.75f;
        float gapY = (rowH - rows * ch) / (rows + 1), top = ph / 2;
        boolean flapping = look == ClueBlock.Look.FLAPS && be.getLevel() != null
                && ClueBlockEntity.flapping(be.getBlockPos(), be.getLevel().getGameTime());
        long shuffle = be.getLevel() == null ? 0 : be.getLevel().getGameTime() / 2;
        for (int i = 0; i < glyphs.length; i++) {
            int row = i / per, col = i % per, inRow = Math.min(per, glyphs.length - row * per);
            float x0 = -inRow * cw / 2 + col * cw, y0 = top - gapY - (row + 1) * ch - row * gapY;
            if (bg != 0) quad(vc, m, x0 + cw * 0.06f, y0 + ch * 0.04f, x0 + cw * 0.94f, y0 + ch * 0.96f, 0, bg, light, nx, nz);
            int g = glyphs[i];
            if (flapping) g = (int) Math.floorMod(shuffle * 31 + i * 17 + be.getBlockPos().asLong(), (long) HouseScript.COUNT);
            if (g < 0) {
                if (look == ClueBlock.Look.NOTICE) quad(vc, m, x0 + cw * 0.15f, y0 + ch * 0.2f, x0 + cw * 0.85f, y0 + ch * 0.8f, LIFT, SCUFF, light, nx, nz);
                continue;
            }
            glyph(vc, m, g, x0, y0, cw, ch, ink, light, nx, nz);
            if (!flapping && i < items.length && !items[i].isEmpty()) {
                item(pose, buffers, items[i], x0 + cw / 2, -ph / 2 + (ph - rowH) / 2, Math.min(cw, (ph - rowH) * 0.8f), light, be);
                // An item's render can end the batch our buffer belongs to (rf665 crash): fetch it again.
                vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
            }
        }
        pose.popPose();
    }

    /** rf667: BELL stencilled on the floor in front of a house bell, read from the side it faces. */
    private static void bellLabel(ClueBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light) {
        if (be.label < 0) return;
        Direction face = be.getBlockState().getValue(ClueBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.01, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-face.toYRot()));
        pose.translate(0, 0, 0.36);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        float cw = 0.15f, ch = cw / 0.75f;
        glyph(vc, m, be.label, -cw / 2, -ch / 2, cw, ch, 0xE0D8C890, light, 0, 1);
        pose.popPose();
    }

    private static final java.util.Map<String, net.minecraft.world.item.ItemStack> STACKS = new java.util.HashMap<>();

    /** What a glyph stands for, drawn flat under it. */
    private static void item(PoseStack pose, MultiBufferSource buffers, String id, float x, float y, float size, int light, ClueBlockEntity be) {
        net.minecraft.world.item.ItemStack st = STACKS.computeIfAbsent(id, k -> {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(k);
            var item = rl == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl);
            return item == null ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(item);
        });
        if (st.isEmpty()) return;
        pose.pushPose();
        pose.translate(x, y, 0.01f);
        pose.scale(size, size, 0.02f);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(st, net.minecraft.world.item.ItemDisplayContext.GUI, light,
                OverlayTexture.NO_OVERLAY, pose, buffers, be.getLevel(), 0);
        pose.popPose();
    }

    private static void glyph(VertexConsumer vc, Matrix4f m, int g, float x0, float y0, float w, float h, int ink, int light, int nx, int nz) {
        float gx = x0 + w * 0.2f, gy = y0 + h * 0.14f, sw = w * 0.6f / 2, sh = h * 0.72f / 2, t = w * 0.07f;
        for (int[] s : HouseScript.strokes(g)) {
            float ax = gx + s[0] * sw, ay = gy + (2 - s[1]) * sh, bx = gx + s[2] * sw, by = gy + (2 - s[3]) * sh;
            quad(vc, m, Math.min(ax, bx) - t, Math.min(ay, by) - t, Math.max(ax, bx) + t, Math.max(ay, by) + t, LIFT, ink, light, nx, nz);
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
