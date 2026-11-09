package com.jams.relicforge.client.rune;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.rune.works.GlyphArt;
import com.jams.relicforge.core.rune.works.WritLook;
import com.jams.relicforge.core.rune.works.WritScene;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Comparator;
import java.util.List;

/**
 * A writ-language writ's cartouches and glow in the world (core.rune.works.WritLook), laid over its grooves: the cold
 * shapes blended and lit by the world, the lit ones blended at full brightness, then the soft glows added on top. Nearer
 * writs first, so a crowded hall runs out of its budget on the far ones.
 */
final class WritFx {
    private WritFx() {}

    /** Quads a frame may spend on cartouches and glow before farther writs fall back to their grooves alone. */
    static final int BUDGET = 24000;
    private static final RenderType GLOW = RelicRenderTypes.additive(RelicRenderTypes.GLOW);

    /** {@code writs}: each a {@link ClientWrits.Shown} and how far it is; {@code flame}, whether a guttering word shows this frame. */
    static void draw(MultiBufferSource.BufferSource buffers, PoseStack pose, Vec3 cam, ClientLevel level, boolean flame, double time, List<Object[]> writs) {
        WritLook.Setting setting = ClientConfig.writVfx();
        if (setting == WritLook.Setting.OFF || writs.isEmpty()) return;
        writs.sort(Comparator.comparingDouble(o -> (double) o[1]));
        Matrix4f m = pose.last().pose();
        float sky = level.getSkyDarken(1);
        int spent = 0;
        Pen[] pens = new Pen[writs.size()];
        for (int i = 0; i < writs.size() && spent < BUDGET; i++) {
            ClientWrits.Shown w = (ClientWrits.Shown) writs.get(i)[0];
            double dist = (double) writs.get(i)[1];
            WritLook.Detail detail = WritLook.detail(dist, setting);
            if (detail == WritLook.Detail.GROOVES) continue;
            Direction side = w.side();
            Vec3 n = new Vec3(side.getStepX(), side.getStepY(), side.getStepZ());
            ClientInscriptions.Face anchor = new ClientInscriptions.Face(w.anchor(), side, List.of(), 0, 0, false, 0, false, (byte) 0, 0);
            if (cam.subtract(ClientInscriptions.at(anchor, 0.5, 0.5, 0)).dot(n) <= 0) continue; // behind the wall
            // The brass trim round it takes on a little of the stone it's cut in (p7).
            int stone = level.getBlockState(w.anchor()).getMapColor(level, w.anchor()).col;
            List<WritLook.Part> parts = new java.util.ArrayList<>(WritLook.trim(w.cells(), w.path(), WritLook.trimOn(stone), (a, b) -> !level.getBlockState(wallBlock(w, a + 0.5, b + 0.5)).isAir()));
            parts.addAll(w.parts());
            parts.addAll(WritLook.running(w.cells(), w.path(), w.colour(), time));
            pens[i] = new Pen(w, parts, anchor, cam, m, detail, light(level, w, sky), ClientInscriptions.lift(dist), ClientInscriptions.step(dist), flame);
            spent += pens[i].count();
        }
        VertexConsumer flat = buffers.getBuffer(RelicRenderTypes.HOLD_WINDOW);
        for (Pen p : pens) if (p != null) p.flat(flat, WritLook.Layer.BASE);
        for (Pen p : pens) if (p != null) p.flat(flat, WritLook.Layer.BRIGHT);
        buffers.endBatch(RelicRenderTypes.HOLD_WINDOW);
        VertexConsumer glow = buffers.getBuffer(GLOW);
        for (Pen p : pens) if (p != null) p.glow(glow);
        buffers.endBatch(GLOW);
        // What each bead carries, small over it (p5), up close only.
        for (Pen p : pens) {
            if (p == null || p.detail != WritLook.Detail.FULL) continue;
            String item = WritLook.carried(p.w.path(), time);
            double[] at = WritLook.bead(p.w.path(), time);
            if (item == null || at == null) continue;
            icon(pose, buffers, level, p, item, at[0], at[1] - WritLook.ICON_RISE);
        }
        buffers.endBatch();
    }

    /**
     * rf791: one writ's cartouches and glow somewhere other than the level (a Ponder scene, its pose already in the scene's
     * block space): seen from about {@code dist} blocks, lit as by day. Batches are left for the caller's buffers to end.
     */
    static void drawOne(MultiBufferSource buffers, PoseStack pose, net.minecraft.world.level.Level level, ClientWrits.Shown w, double dist, double time) {
        WritLook.Setting setting = ClientConfig.writVfx();
        if (setting == WritLook.Setting.OFF || !w.lang()) return;
        WritLook.Detail detail = WritLook.detail(dist, setting);
        if (detail == WritLook.Detail.GROOVES) return;
        ClientInscriptions.Face anchor = new ClientInscriptions.Face(w.anchor(), w.side(), List.of(), 0, 0, false, 0, false, (byte) 0, 0);
        int stone = level.getBlockState(w.anchor()).getMapColor(level, w.anchor()).col;
        List<WritLook.Part> parts = new java.util.ArrayList<>(WritLook.trim(w.cells(), w.path(), WritLook.trimOn(stone), (a, b) -> !level.getBlockState(wallBlock(w, a + 0.5, b + 0.5)).isAir()));
        parts.addAll(w.parts());
        parts.addAll(WritLook.running(w.cells(), w.path(), w.colour(), time));
        float[] light = new float[w.cells().size()];
        java.util.Arrays.fill(light, 1f);
        Pen p = new Pen(w, parts, anchor, Vec3.ZERO, pose.last().pose(), detail, light, ClientInscriptions.lift(dist), ClientInscriptions.step(dist), true);
        VertexConsumer flat = buffers.getBuffer(RelicRenderTypes.HOLD_WINDOW);
        p.flat(flat, WritLook.Layer.BASE);
        p.flat(flat, WritLook.Layer.BRIGHT);
        p.glow(buffers.getBuffer(GLOW));
        if (detail != WritLook.Detail.FULL) return;
        String item = WritLook.carried(w.path(), time);
        double[] at = WritLook.bead(w.path(), time);
        if (item != null && at != null) icon(pose, buffers, level, p, item, at[0], at[1] - WritLook.ICON_RISE);
    }

    /** {@code item} drawn flat on the wall at wall point (u, v), facing out, as an item frame holds it. */
    private static void icon(PoseStack pose, MultiBufferSource buffers, net.minecraft.world.level.Level level, Pen p, String item, double u, double v) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(item);
        if (id == null) return;
        net.minecraft.world.item.Item it = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
        if (it == null || it == net.minecraft.world.item.Items.AIR) return;
        Direction side = p.w.side();
        double h = p.lift + 7 * p.step + WritLook.ICON / 24;
        pose.pushPose();
        pose.translate(p.ox + p.ux * u + p.vx * v + p.nx * h, p.oy + p.uy * u + p.vy * v + p.ny * h, p.oz + p.uz * u + p.vz * v + p.nz * h);
        // As ItemFrameRenderer turns a frame's item to face out of its block.
        if (side.getAxis().isVertical()) pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90f * side.getAxisDirection().getStep()));
        else pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f - side.toYRot()));
        pose.scale((float) WritLook.ICON, (float) WritLook.ICON, (float) WritLook.ICON);
        net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(new net.minecraft.world.item.ItemStack(it),
                net.minecraft.world.item.ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                pose, buffers, level, 0);
        pose.popPose();
    }

    /** How brightly the world lights each cell (0.15 in the dark to 1), NaN where its block is gone. */
    private static float[] light(ClientLevel level, ClientWrits.Shown w, float sky) {
        List<WritScene.Cell> cells = w.cells();
        float[] out = new float[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            double[] mid = cells.get(i).centre();
            BlockPos pos = wallBlock(w, mid[0], mid[1]);
            if (level.getBlockState(pos).isAir()) {
                out[i] = Float.NaN;
                continue;
            }
            int packed = LevelRenderer.getLightColor(level, pos.relative(w.side()));
            float lit = Math.max(LightTexture.block(packed), LightTexture.sky(packed) * sky) / 15f;
            out[i] = 0.15f + 0.85f * lit;
        }
        return out;
    }

    /** The block wall point (u, v) is cut on: a hair inside the face, so the point falls in that block. */
    private static BlockPos wallBlock(ClientWrits.Shown w, double u, double v) {
        double[] p = WritScene.world(w.side().getName(), u, v);
        return BlockPos.containing(w.anchor().getX() + p[0] - w.side().getStepX() * 0.01, w.anchor().getY() + p[1] - w.side().getStepY() * 0.01,
                w.anchor().getZ() + p[2] - w.side().getStepZ() * 0.01);
    }

    /** One writ's shapes, mapped from its wall onto the world. */
    private static final class Pen {
        final ClientWrits.Shown w;
        final List<WritLook.Part> parts;
        final Matrix4f m;
        final WritLook.Detail detail;
        final float[] light;
        final boolean flame;
        final double ox, oy, oz, ux, uy, uz, vx, vy, vz, nx, ny, nz, lift, step;

        Pen(ClientWrits.Shown w, List<WritLook.Part> parts, ClientInscriptions.Face anchor, Vec3 cam, Matrix4f m, WritLook.Detail detail, float[] light,
            double lift, double step, boolean flame) {
            this.w = w;
            this.parts = parts;
            this.m = m;
            this.detail = detail;
            this.light = light;
            this.flame = flame;
            this.lift = lift;
            this.step = step;
            // The wall is one plane: wall (u, v) runs the anchor face's own u and v on past its edges (WritScene.world).
            Vec3 o = ClientInscriptions.at(anchor, 0, 0, 0), u = ClientInscriptions.at(anchor, 1, 0, 0).subtract(o),
                    v = ClientInscriptions.at(anchor, 0, 1, 0).subtract(o);
            ox = o.x - cam.x;
            oy = o.y - cam.y;
            oz = o.z - cam.z;
            ux = u.x;
            uy = u.y;
            uz = u.z;
            vx = v.x;
            vy = v.y;
            vz = v.z;
            nx = w.side().getStepX();
            ny = w.side().getStepY();
            nz = w.side().getStepZ();
        }

        boolean shows(WritLook.Part p) {
            return WritLook.shows(p, detail) && (p.cell() < 0 || !Float.isNaN(light[p.cell()])) && (flame || !p.flicker());
        }

        /** About how many quads it draws. */
        int count() {
            int n = 0;
            for (WritLook.Part p : parts) if (shows(p)) n += p.prim() instanceof GlyphArt.Line ? 1 : segments(p.prim());
            return n;
        }

        int segments(GlyphArt.Prim p) {
            double r = p instanceof GlyphArt.Disc d ? d.r() : p instanceof GlyphArt.Annulus a ? a.r1() : 0;
            return r < 0.03 ? 6 : detail == WritLook.Detail.FULL ? 20 : 12;
        }

        /** Its {@code layer} shapes as flat colour: a cold one dimmed by the world's light, a bright one as it is. */
        void flat(VertexConsumer vc, WritLook.Layer layer) {
            // Insets under the grooves, rings over the groove fills (ClientWrits.render's lifts).
            double h = layer == WritLook.Layer.BASE ? lift * 0.4 : lift + 4 * step;
            for (WritLook.Part part : parts) {
                if (part.layer() != layer || !shows(part)) continue;
                float k = layer == WritLook.Layer.BASE && part.cell() >= 0 ? light[part.cell()] : 1;
                int c = WritLook.argb(part.prim());
                float r = ((c >> 16) & 255) / 255f * k, g = ((c >> 8) & 255) / 255f * k, b = (c & 255) / 255f * k, a = (c >>> 24) / 255f;
                GlyphArt.Prim p = part.prim();
                if (p instanceof GlyphArt.Disc d) {
                    int n = segments(d);
                    for (int i = 0; i < n; i++) {
                        double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                        put(vc, d.cx(), d.cy(), h, r, g, b, a);
                        put(vc, d.cx(), d.cy(), h, r, g, b, a);
                        put(vc, d.cx() + Math.cos(a0) * d.r(), d.cy() + Math.sin(a0) * d.r(), h, r, g, b, a);
                        put(vc, d.cx() + Math.cos(a1) * d.r(), d.cy() + Math.sin(a1) * d.r(), h, r, g, b, a);
                    }
                } else if (p instanceof GlyphArt.Annulus an) {
                    int n = segments(an);
                    for (int i = 0; i < n; i++) {
                        double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                        double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
                        put(vc, an.cx() + c0 * an.r0(), an.cy() + s0 * an.r0(), h, r, g, b, a);
                        put(vc, an.cx() + c0 * an.r1(), an.cy() + s0 * an.r1(), h, r, g, b, a);
                        put(vc, an.cx() + c1 * an.r1(), an.cy() + s1 * an.r1(), h, r, g, b, a);
                        put(vc, an.cx() + c1 * an.r0(), an.cy() + s1 * an.r0(), h, r, g, b, a);
                    }
                } else if (p instanceof GlyphArt.Line l) {
                    double[][] q = band(l.x0(), l.y0(), l.x1(), l.y1(), l.width());
                    if (q == null) continue;
                    for (double[] c4 : q) put(vc, c4[0], c4[1], h, r, g, b, a);
                }
            }
        }

        /** Its glows, each a soft blot from the glow texture: a disc as one, a line or ring as a soft band. */
        void glow(VertexConsumer vc) {
            double h = lift + 5 * step;
            for (WritLook.Part part : parts) {
                if (part.layer() != WritLook.Layer.GLOW || !shows(part)) continue;
                int c = WritLook.argb(part.prim());
                float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f, a = (c >>> 24) / 255f;
                GlyphArt.Prim p = part.prim();
                if (p instanceof GlyphArt.Disc d) {
                    glowPut(vc, d.cx() - d.r(), d.cy() - d.r(), h, r, g, b, a, 0, 0);
                    glowPut(vc, d.cx() + d.r(), d.cy() - d.r(), h, r, g, b, a, 1, 0);
                    glowPut(vc, d.cx() + d.r(), d.cy() + d.r(), h, r, g, b, a, 1, 1);
                    glowPut(vc, d.cx() - d.r(), d.cy() + d.r(), h, r, g, b, a, 0, 1);
                } else if (p instanceof GlyphArt.Line l) {
                    double[][] q = band(l.x0(), l.y0(), l.x1(), l.y1(), l.width());
                    if (q == null) continue;
                    // Across the band the glow texture's middle column: bright down the line, soft to its sides.
                    glowPut(vc, q[0][0], q[0][1], h, r, g, b, a, 0.5f, 0);
                    glowPut(vc, q[1][0], q[1][1], h, r, g, b, a, 0.5f, 0);
                    glowPut(vc, q[2][0], q[2][1], h, r, g, b, a, 0.5f, 1);
                    glowPut(vc, q[3][0], q[3][1], h, r, g, b, a, 0.5f, 1);
                } else if (p instanceof GlyphArt.Annulus an) {
                    int n = segments(an);
                    for (int i = 0; i < n; i++) {
                        double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                        double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
                        glowPut(vc, an.cx() + c0 * an.r0(), an.cy() + s0 * an.r0(), h, r, g, b, a, 0.5f, 0);
                        glowPut(vc, an.cx() + c0 * an.r1(), an.cy() + s0 * an.r1(), h, r, g, b, a, 0.5f, 1);
                        glowPut(vc, an.cx() + c1 * an.r1(), an.cy() + s1 * an.r1(), h, r, g, b, a, 0.5f, 1);
                        glowPut(vc, an.cx() + c1 * an.r0(), an.cy() + s1 * an.r0(), h, r, g, b, a, 0.5f, 0);
                    }
                }
            }
        }

        void put(VertexConsumer vc, double u, double v, double h, float r, float g, float b, float a) {
            vc.vertex(m, (float) (ox + ux * u + vx * v + nx * h), (float) (oy + uy * u + vy * v + ny * h), (float) (oz + uz * u + vz * v + nz * h))
                    .color(r, g, b, a).endVertex();
        }

        void glowPut(VertexConsumer vc, double u, double v, double h, float r, float g, float b, float a, float tu, float tv) {
            vc.vertex(m, (float) (ox + ux * u + vx * v + nx * h), (float) (oy + uy * u + vy * v + ny * h), (float) (oz + uz * u + vz * v + nz * h))
                    .color(r, g, b, a).uv(tu, tv).uv2(LightTexture.FULL_BRIGHT).endVertex();
        }
    }

    /** A line {@code width} wide from (x0, y0) to (x1, y1), run on half its width past each end: its four corners, one side then the other. */
    static double[][] band(double x0, double y0, double x1, double y1, double width) {
        double du = x1 - x0, dv = y1 - y0, len = Math.hypot(du, dv);
        if (len < 1e-6) return null;
        du /= len;
        dv /= len;
        double hw = width / 2, pu = -dv * hw, pv = du * hw;
        double ax = x0 - du * hw, ay = y0 - dv * hw, bx = x1 + du * hw, by = y1 + dv * hw;
        return new double[][] {{ax - pu, ay - pv}, {bx - pu, by - pv}, {bx + pu, by + pv}, {ax + pu, ay + pv}};
    }
}
