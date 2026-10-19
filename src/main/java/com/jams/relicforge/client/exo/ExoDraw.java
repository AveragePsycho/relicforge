package com.jams.relicforge.client.exo;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.exo.ExoMesh;
import com.jams.relicforge.core.exo.ExoModule;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws the Exosuit's boxes (core.exo.ExoMesh) on one model part, in the part's pose: shaded faces in gunmetal, the
 * relic's paint, each module's colour, and full-bright glows that dim while the suit is offline.
 */
public final class ExoDraw {
    private ExoDraw() {}

    private static final RenderType SOLID = RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE);
    private static final float PX = 1 / 16f;
    private static final int FRAME = 0x434A54, DARK = 0x16181C;

    /** Every box on {@code part}, the pose already in that part's space. */
    public static void part(PoseStack pose, MultiBufferSource buffers, int light, ClientExo.Suit suit, ExoMesh.Part part, float time) {
        VertexConsumer vc = buffers.getBuffer(SOLID);
        float bob = ExoMesh.droneBob(time);
        for (ExoMesh.Box b : suit.boxes()) {
            if (b.part() != part) continue;
            int rgb = colour(b, suit);
            int l = b.tone() == ExoMesh.Tone.GLOW && !suit.offline() ? LightTexture.FULL_BRIGHT : light;
            float dy = b.module() == ExoModule.DRONE.ordinal() ? bob : 0;
            cube(vc, pose, b.x0() * PX, (b.y0() + dy) * PX, b.z0() * PX, b.x1() * PX, (b.y1() + dy) * PX, b.z1() * PX, rgb, l,
                    b.tone() == ExoMesh.Tone.GLOW);
        }
    }

    static int colour(ExoMesh.Box b, ClientExo.Suit suit) {
        int module = b.module() >= 0 ? ExoModule.values()[b.module()].colour : suit.colour();
        return switch (b.tone()) {
            case FRAME -> FRAME;
            case DARK -> DARK;
            case PAINT -> suit.colour();
            // A module's plates: its colour worked into the steel, so a whole suit still reads as one machine.
            case MODULE -> mix(0x7C848F, module, 0.55f);
            case GLOW -> suit.offline() ? mix(DARK, module, 0.25f) : module;
        };
    }

    /** A box's six faces, shaded top bright, sides mid, bottom dark (glows unshaded). */
    private static void cube(VertexConsumer vc, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int light,
                             boolean glow) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        // y runs down in model space: y0 is the top face.
        quad(vc, m, n, rgb, glow ? 1 : 1.0f, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, m, n, rgb, glow ? 1 : 0.55f, light, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(vc, m, n, rgb, glow ? 1 : 0.85f, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(vc, m, n, rgb, glow ? 1 : 0.7f, light, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
        quad(vc, m, n, rgb, glow ? 1 : 0.78f, light, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
        quad(vc, m, n, rgb, glow ? 1 : 0.78f, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int rgb, float shade, int light, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        int r = (int) (((rgb >> 16) & 255) * shade), g = (int) (((rgb >> 8) & 255) * shade), b = (int) ((rgb & 255) * shade);
        vertex(vc, m, n, ax, ay, az, r, g, b, light, nx, ny, nz);
        vertex(vc, m, n, bx, by, bz, r, g, b, light, nx, ny, nz);
        vertex(vc, m, n, cx, cy, cz, r, g, b, light, nx, ny, nz);
        vertex(vc, m, n, dx, dy, dz, r, g, b, light, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, int r, int g, int b, int light,
                               float nx, float ny, float nz) {
        vc.vertex(m, x, y, z).color(r, g, b, 255).uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
