package com.jams.relicforge.client.blight;

import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.blight.block.BlightWindowBlock;
import com.jams.relicforge.blight.block.BlightWindowBlockEntity;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.WindowView;
import com.jams.relicforge.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A Hold window (E2, mid-game plan): the pane's corner cell (its lowest, leftmost as you face it) measures the pane
 * and draws the Annex through all of it ({@link WindowView}), projected from your eye so it stands at its depth behind
 * the wall, then the pane's lattice over it. The view is seeded from where the pane stands, so it is the same for
 * everyone, and beats on the Blight's clock.
 */
public class HoldWindowRenderer implements BlockEntityRenderer<BlightWindowBlockEntity> {
    /** The biggest pane it measures. */
    static final int MOST = 8;
    /** The pane sits this far off the wall's face. */
    static final float OFF = 0.004f;

    /** Each pane's view, by its corner, built once (a few kept). */
    private static final Map<Long, WindowView.Scene> SCENES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, WindowView.Scene> eldest) {
            return size() > 12;
        }
    };

    public HoldWindowRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public boolean shouldRenderOffScreen(BlightWindowBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 64;
    }

    @Override
    public void render(BlightWindowBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(BlightWindowBlock.FACING);
        Direction right = facing.getCounterClockWise();
        BlockPos pos = be.getBlockPos();
        if (pane(level, pos.relative(right.getOpposite()), facing) || pane(level, pos.below(), facing)) return; // not the corner
        int w = 1, h = 1;
        while (w < MOST && pane(level, pos.relative(right, w), facing)) w++;
        while (h < MOST && pane(level, pos.above(h), facing)) h++;

        // The pane's frame, in the block's own space: origin at its left foot on the face, s rightward, u up, n out.
        float nx = facing.getStepX(), nz = facing.getStepZ(), rx = right.getStepX(), rz = right.getStepZ();
        float ox = 0.5f + nx * (0.5f + OFF) - rx * 0.5f, oz = 0.5f + nz * (0.5f + OFF) - rz * 0.5f;
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float cx = (float) (cam.x - pos.getX()) - ox, cy = (float) (cam.y - pos.getY()), cz = (float) (cam.z - pos.getZ()) - oz;
        float es = cx * rx + cz * rz, eu = cy, ed = -(cx * nx + cz * nz);
        if (ed > -0.05f) return; // behind it, or on its face

        long key = pos.asLong() * 4 + facing.get2DDataValue();
        final int fw = w;
        WindowView.Scene scene = SCENES.computeIfAbsent(key, k -> WindowView.scene(k * 0x9E3779B97F4A7C15L, fw));
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.HOLD_WINDOW);
        Matrix4f m = pose.last().pose();
        WindowView.Sink sink = (su, n, r, g, b, a) -> {
            // a fan of quads (the last corner doubled where a quad runs out)
            for (int i = 1; i + 1 < n; i++) {
                put(vc, m, ox, oz, rx, rz, su[0], su[1], r, g, b, a);
                put(vc, m, ox, oz, rx, rz, su[i * 2], su[i * 2 + 1], r, g, b, a);
                put(vc, m, ox, oz, rx, rz, su[i * 2 + 2], su[i * 2 + 3], r, g, b, a);
                put(vc, m, ox, oz, rx, rz, su[i * 2 + 2], su[i * 2 + 3], r, g, b, a);
            }
        };
        double beat = BlightClock.beat(partial), phase = BlightClock.phase(partial);
        WindowView.draw(scene, w, h, es, eu, ed, beat, phase, BlightClock.ticks() + partial, sink);
        WindowView.pane(w, h, BlightBlocks.colour(state), beat, sink);
    }

    private static void put(VertexConsumer vc, Matrix4f m, float ox, float oz, float rx, float rz, float s, float u, float r, float g, float b, float a) {
        vc.vertex(m, ox + rx * s, u, oz + rz * s).color(r, g, b, a).endVertex();
    }

    /** Whether {@code pos} is a pane cell facing the same way. */
    private static boolean pane(Level level, BlockPos pos, Direction facing) {
        BlockState s = level.getBlockState(pos);
        return s.is(ModBlocks.BLIGHT_WINDOW.get()) && s.getValue(BlightWindowBlock.FACING) == facing;
    }
}
