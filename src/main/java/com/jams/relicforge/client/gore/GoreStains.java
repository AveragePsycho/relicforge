package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.Splat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Stains on blocks (design: fluids and stains; Jams: client-only, 3 minutes). Where a spray or a drip lands, a splat
 * of pixels is laid on the block face it hit (core.gore.Splat): fresh and bright, darkening as it dries, fading out at
 * the end. Pixel-sized runs, one block pixel each, so it sits in the world's own grain. Budget: at most {@link #CAP}
 * kept (oldest go first), drawn within {@link #RANGE} blocks, at most {@link #FRAME_BUDGET} a frame.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GoreStains {
    private GoreStains() {}

    static final int CAP = 4096, FRAME_BUDGET = 1500;
    static final double RANGE = 32;
    static final int LIFE = 3 * 60 * 20, FADE = 30 * 20, DRY = 60 * 20;

    private record Stain(BlockPos pos, Direction face, List<int[]> runs, int rgb, long born, int light, float lift) {}

    private static final ArrayDeque<Stain> STAINS = new ArrayDeque<>();
    private static int made;

    /**
     * Throws fluid from {@code from} along {@code dir} (and down): where it lands within {@code reach} blocks, a splat.
     * {@code amount} 0..1 sizes it.
     */
    static void throwAt(ClientLevel level, Entity source, Vec3 from, Vec3 dir, double reach, double amount, int rgb, long seed) {
        if (ClientGore.setting() == GoreSetting.OFF) return;
        Vec3 to = from.add(dir.normalize().scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, source));
        if (hit.getType() != HitResult.Type.BLOCK || !level.getFluidState(hit.getBlockPos()).isEmpty()) return;
        add(level, hit.getBlockPos(), hit.getDirection(), hit.getLocation(), amount, rgb, seed);
    }

    static void add(ClientLevel level, BlockPos pos, Direction face, Vec3 at, double amount, int rgb, long seed) {
        double[] uv = uv(face, at.x - pos.getX(), at.y - pos.getY(), at.z - pos.getZ());
        int cx = Math.max(2, Math.min(13, (int) Math.floor(uv[0] * 16))), cy = Math.max(2, Math.min(13, (int) Math.floor(uv[1] * 16)));
        long[] mask = Splat.mask(seed, cx, cy, amount);
        List<int[]> runs = new ArrayList<>();
        Splat.runs(mask, runs);
        if (runs.isEmpty()) return;
        while (STAINS.size() >= CAP) STAINS.pollFirst();
        int light = LevelRenderer.getLightColor(level, pos.relative(face));
        STAINS.addLast(new Stain(pos.immutable(), face, runs, rgb, level.getGameTime(), light, 0.002f + (made++ % 7) * 0.0007f));
    }

    /** A face's own pixel axes: u and v in 0..1 of where a point on it lies. */
    static double[] uv(Direction face, double x, double y, double z) {
        return switch (face.getAxis()) {
            case Y -> new double[]{x, z};
            case Z -> new double[]{x, 1 - y};
            default -> new double[]{z, 1 - y};
        };
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || STAINS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long now = level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RelicRenderTypes.GLASSY);
        int drawn = 0;
        boolean check = now % 20 == 0;
        for (Iterator<Stain> it = STAINS.iterator(); it.hasNext(); ) {
            Stain s = it.next();
            long age = now - s.born;
            if (age > LIFE || age < 0 || (check && level.getBlockState(s.pos).isAir())) {
                it.remove();
                continue;
            }
            if (drawn >= FRAME_BUDGET) continue;
            double dx = s.pos.getX() + 0.5 - cam.x, dy = s.pos.getY() + 0.5 - cam.y, dz = s.pos.getZ() + 0.5 - cam.z;
            if (dx * dx + dy * dy + dz * dz > RANGE * RANGE) continue;
            drawn++;
            float dry = Math.min(1, age / (float) DRY);
            float k = 1 - 0.45f * dry;
            float r = ((s.rgb >> 16) & 255) / 255f * k, g = ((s.rgb >> 8) & 255) / 255f * k, b = (s.rgb & 255) / 255f * k;
            float a = 0.92f * Math.min(1, (LIFE - age) / (float) FADE);
            draw(vc, pose, s, (float) -cam.x, (float) -cam.y, (float) -cam.z, r, g, b, a);
        }
        buffers.endBatch(RelicRenderTypes.GLASSY);
    }

    private static void draw(VertexConsumer vc, PoseStack.Pose pose, Stain s, float ox, float oy, float oz, float r, float g, float b, float a) {
        Direction f = s.face;
        float px = s.pos.getX() + ox, py = s.pos.getY() + oy, pz = s.pos.getZ() + oz;
        float nx = f.getStepX(), ny = f.getStepY(), nz = f.getStepZ();
        // The face's plane, lifted a hair off it.
        float plane = (f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0) + (f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? s.lift : -s.lift);
        for (int[] run : s.runs) {
            float v0 = run[0] / 16f, v1 = (run[0] + 1) / 16f, u0 = run[1] / 16f, u1 = run[2] / 16f;
            float[][] c = new float[4][];
            float[][] uvs = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
            for (int i = 0; i < 4; i++) c[i] = point(f, plane, uvs[i][0], uvs[i][1]);
            // Wound to face outward.
            float ax = c[1][0] - c[0][0], ay = c[1][1] - c[0][1], az = c[1][2] - c[0][2];
            float bx = c[2][0] - c[0][0], by = c[2][1] - c[0][1], bz = c[2][2] - c[0][2];
            float cross = (ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz;
            int[] order = cross >= 0 ? new int[]{0, 1, 2, 3} : new int[]{3, 2, 1, 0};
            for (int i : order) {
                vc.vertex(pose.pose(), px + c[i][0], py + c[i][1], pz + c[i][2]).color(r, g, b, a).uv(0.5f, 0.5f)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(s.light).normal(pose.normal(), nx, ny, nz).endVertex();
            }
        }
    }

    /** A point on the face at (u, v), in the block's own coordinates. */
    private static float[] point(Direction f, float plane, float u, float v) {
        return switch (f.getAxis()) {
            case Y -> new float[]{u, plane, v};
            case Z -> new float[]{u, 1 - v, plane};
            default -> new float[]{plane, 1 - v, u};
        };
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STAINS.clear();
    }
}
