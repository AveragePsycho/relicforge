package com.jams.relicforge.client.archivist.setpieces;

import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.core.archivist.setpieces.FingerShape;
import com.jams.relicforge.core.archivist.setpieces.ReturnClient;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The Fingers in the world, below the build limit (the Return reworked, Jams R4A): the stare's lit line on the ground
 * and its column of hot light, the column of light under the hole while it leans in, and for a giant near a finger a
 * beat ring under the crosshair to time the wrestle and the parry by. The sky's side is {@code client.archivist.FingerSky}.
 */
final class FingerFx {
    private FingerFx() {}

    static boolean on() {
        return ReturnClient.piece() == SetPiece.FINGERS && ReturnClient.points().length >= ReturnClient.F_LEN;
    }

    private static float age(int[] p, int i) {
        return p[i] < 0 ? -1 : p[i] + ReturnClient.since();
    }

    /** The stare and the lean's column, drawn additively ({@code buf} is the lightning type), camera-relative. */
    static void draw(PoseStack pose, VertexConsumer buf, Vec3 cam) {
        int[] p = ReturnClient.points();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Matrix4f m = pose.last().pose();
        double fix = ReturnClient.FIX;
        if (p[ReturnClient.F_STARE] > 0) {
            float age = age(p, ReturnClient.F_STARE_AGE);
            double x0 = p[ReturnClient.F_SX0] / fix, z0 = p[ReturnClient.F_SZ0] / fix, x1 = p[ReturnClient.F_SX1] / fix, z1 = p[ReturnClient.F_SZ1] / fix;
            if (age < ReturnRules.STARE_WARN) {
                // the line it will sweep, lit a little more each tick
                float a = 0.25f + 0.5f * age / ReturnRules.STARE_WARN;
                double len = Math.hypot(x1 - x0, z1 - z0);
                double nx = -(z1 - z0) / Math.max(1e-6, len), nz = (x1 - x0) / Math.max(1e-6, len);
                for (double s = 0; s < len; s += 2) {
                    double xa = x0 + (x1 - x0) * s / len, za = z0 + (z1 - z0) * s / len;
                    double xb = x0 + (x1 - x0) * Math.min(len, s + 2) / len, zb = z0 + (z1 - z0) * Math.min(len, s + 2) / len;
                    float ya = top(mc, xa, za) + 0.08f, yb = top(mc, xb, zb) + 0.08f;
                    float w = 0.9f;
                    GiantFigure.quad(buf, m, (float) (xa - nx * w - cam.x), (float) (ya - cam.y), (float) (za - nz * w - cam.z),
                            (float) (xb - nx * w - cam.x), (float) (yb - cam.y), (float) (zb - nz * w - cam.z),
                            (float) (xb + nx * w - cam.x), (float) (yb - cam.y), (float) (zb + nz * w - cam.z),
                            (float) (xa + nx * w - cam.x), (float) (ya - cam.y), (float) (za + nz * w - cam.z), 1f, 0.55f, 0.2f, a);
                }
            } else {
                float k = Math.min(1, (age - ReturnRules.STARE_WARN) / ReturnRules.STARE_SWEEP);
                double x = x0 + (x1 - x0) * k, z = z0 + (z1 - z0) * k;
                float y = top(mc, x, z);
                float flicker = 0.85f + 0.15f * (float) Math.sin(age * 1.7);
                column(buf, m, x - cam.x, y - cam.y, z - cam.z, ReturnRules.STARE_WIDTH / 2, 1600, 1f, 0.92f, 0.7f, 0.5f * flicker, 12);
                column(buf, m, x - cam.x, y - cam.y, z - cam.z, ReturnRules.STARE_WIDTH / 2 + 1.5, 1600, 1f, 0.6f, 0.25f, 0.18f * flicker, 12);
            }
        }
        float lean = age(p, ReturnClient.F_LEAN_AGE);
        if (lean >= 0 && lean < ReturnRules.LEAN) {
            float in = Math.min(1, Math.max(0, (lean - ReturnRules.YANK / 2f) / 20)), out = Math.min(1, Math.max(0, (ReturnRules.LEAN - lean) / 30));
            float a = Math.min(in, out);
            if (a > 0) {
                double cx = ArchivistClient.tearX() + 0.5, cz = ArchivistClient.tearZ() + 0.5;
                float y = top(mc, cx, cz);
                float h = 63 + ReturnRules.LEAN_CORE - ReturnRules.CORE - y;
                column(buf, m, cx - cam.x, y - cam.y, cz - cam.z, ReturnRules.COLUMN, h, 0.85f, 0.92f, 1f, 0.12f * a, 32);
                column(buf, m, cx - cam.x, y - cam.y, cz - cam.z, ReturnRules.COLUMN * 0.4, h, 1f, 0.97f, 0.85f, 0.18f * a, 24);
            }
        }
    }

    /** A column of light {@code r} across, from the ground {@code h} up, as an n-sided prism. */
    static void column(VertexConsumer b, Matrix4f m, double x, double y, double z, double r, double h, float cr, float cg, float cb, float a, int n) {
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            float xa = (float) (x + Math.cos(a0) * r), za = (float) (z + Math.sin(a0) * r), xb = (float) (x + Math.cos(a1) * r), zb = (float) (z + Math.sin(a1) * r);
            GiantFigure.quad(b, m, xa, (float) y, za, xb, (float) y, zb, xb, (float) (y + h), zb, xa, (float) (y + h), za, cr, cg, cb, a);
        }
    }

    private static float top(Minecraft mc, double x, double z) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
    }

    /** What the Ascended player's body should be doing: guarding against a swat at them, or holding the finger. */
    static int stance(int entityId) {
        if (!on()) return GiantFigure.FREE;
        int[] p = ReturnClient.points();
        if ((p[ReturnClient.F_FLAGS] & ReturnClient.SWATTING) != 0 && p[ReturnClient.F_SWAT_ID] == entityId) return GiantFigure.GUARD;
        if (p[ReturnClient.F_GRIP_ID] == entityId) return GiantFigure.GRIP;
        return GiantFigure.FREE;
    }

    /**
     * Under the crosshair for a giant near the finger: two marks closing on the middle, meeting on the beat (lit while a
     * press would count), with what a press would do now.
     */
    static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !on() || !ReturnClient.ascended(mc.player.getId())) return;
        int[] p = ReturnClient.points();
        if (p[ReturnClient.F_STATE] != 1) return;
        boolean grip = p[ReturnClient.F_GRIP_ID] == mc.player.getId();
        boolean swat = (p[ReturnClient.F_FLAGS] & ReturnClient.SWATTING) != 0 && p[ReturnClient.F_SWAT_ID] == mc.player.getId();
        double fix = ReturnClient.FIX;
        FingerShape.Pose pose = new FingerShape.Pose(p[ReturnClient.F_KX] / fix, p[ReturnClient.F_KY] / fix, p[ReturnClient.F_KZ] / fix,
                p[ReturnClient.F_YAW] / (double) ReturnClient.YAW_FIX, p[ReturnClient.F_BUCK] / fix, 0);
        double[] tip = FingerShape.tip(pose);
        boolean near = Math.hypot(mc.player.getX() - tip[0], mc.player.getZ() - tip[2]) < ReturnRules.GRIP_RANGE * 1.4;
        if (!grip && !swat && !near) return;
        float phase = (float) ((p[ReturnClient.F_BEAT] + ReturnClient.since()) % ReturnRules.BEAT);
        float off = phase <= ReturnRules.BEAT / 2f ? phase : phase - ReturnRules.BEAT;
        int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2 + 18;
        float spread = Math.abs(off) / (ReturnRules.BEAT / 2f);
        boolean lit = Math.abs(off) <= ReturnRules.ON_BEAT;
        int col = lit ? 0xFFFFE9A8 : 0xAAFFFFFF;
        int d = 4 + (int) (spread * 40);
        g.fill(cx - d - 2, cy - 5, cx - d, cy + 5, col);
        g.fill(cx + d, cy - 5, cx + d + 2, cy + 5, col);
        g.fill(cx - 1, cy - 2, cx + 1, cy + 2, lit ? 0xFFFFFFFF : 0x66FFFFFF);
        String key = swat ? "archivist.relicforge.return.hud_parry" : grip ? "archivist.relicforge.return.hud_hold" : "archivist.relicforge.return.hud_grab";
        Component c = Component.translatable(key);
        g.drawString(mc.font, c, cx - mc.font.width(c) / 2, cy + 9, swat ? 0xFFFF7A50 : 0xFFFFF2C0, true);
    }
}
