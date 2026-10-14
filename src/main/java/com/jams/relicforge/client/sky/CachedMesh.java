package com.jams.relicforge.client.sky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A sky mesh kept on the GPU and rebuilt only when what shapes it changes (rf358). The painted wall's strips were built
 * vertex by vertex every frame (some 100k vertices, a third of the frame in Jams's client profile); now each part is
 * built round the dome's floor, as {@link SkyScreens}'s fixed parts are, and redrawn in the frame's pose. The key holds
 * whatever the part reads (light, fog colour, where you stand) quantised, so it is rebuilt every few blocks walked or
 * as the light turns, not every frame.
 */
final class CachedMesh {
    private VertexBuffer vb;
    private int[] key;
    private boolean empty = true;

    /** Draws the mesh {@code build} makes (in the identity pose), rebuilding it first if {@code key} changed. */
    void draw(int[] key, VertexFormat format, Consumer<BufferBuilder> build, Matrix4f pose, Supplier<ShaderInstance> shader) {
        if (this.key == null || !Arrays.equals(key, this.key)) {
            BufferBuilder b = SkyScreens.begin(format);
            build.accept(b);
            BufferBuilder.RenderedBuffer rendered = b.end();
            this.key = key;
            empty = rendered.isEmpty();
            if (empty) {
                rendered.release();
            } else {
                if (vb == null) vb = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                vb.bind();
                vb.upload(rendered);
                VertexBuffer.unbind();
            }
        }
        if (empty || vb == null) return;
        vb.bind();
        vb.drawWithShader(pose, RenderSystem.getProjectionMatrix(), shader.get());
        VertexBuffer.unbind();
    }

    /** A float in steps of {@code step}, for a key. */
    static int q(double v, double step) {
        return (int) Math.floor(v / step);
    }
}
