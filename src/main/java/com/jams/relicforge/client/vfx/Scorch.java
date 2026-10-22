package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ScorchShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Lasting burn marks (rf133). A fire hit leaves a ragged soot blotch with embers smouldering in it,
 * wisps of smoke curling off them until they go out; a lightning strike burns a branching Lichtenberg
 * figure into the ground that flashes white hot and cools to soot. Both stay about twenty seconds,
 * hug the real ground (each patch of the mark sits on its own block's top, never floating over a
 * step), and fade. Layouts in {@link ScorchShape}. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Scorch {
    private Scorch() {}

    private static final int MAX_MARKS = 48;
    private static final double CELL = 0.25;
    private static final int SOOT = 0x0F0B09;
    private static final int LIGHTNING_SOOT = 0x1A1210;
    private static final int EMBER = 0xFF6A1A;
    private static final List<Mark> MARKS = new ArrayList<>();

    /** A soot blotch {@code radius} across centred on {@code ground}, embers and all. */
    public static void fire(ClientLevel level, Vec3 ground, double radius) {
        add(level, ground, Math.max(0.4, radius), false, EMBER);
    }

    /** A Lichtenberg burn {@code radius} across, glowing {@code hot} (0xRRGGBB) as it cools. */
    public static void lightning(ClientLevel level, Vec3 ground, double radius, int hot) {
        add(level, ground, Math.max(0.8, radius), true, hot);
    }

    private static void add(ClientLevel level, Vec3 ground, double radius, boolean lightning, int hot) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (cam.distanceToSqr(ground) > Rubble.RANGE * Rubble.RANGE) return;
        long now = level.getGameTime();
        // A hit landing on a fresh mark of the same kind renews it rather than stacking another on top.
        for (Mark m : MARKS) {
            if (m.lightning == lightning && m.centre.distanceToSqr(ground) < m.radius * m.radius * 0.25 && radius <= m.radius * 1.25) {
                m.born = Math.max(m.born, now - 4);
                return;
            }
        }
        if (MARKS.size() >= MAX_MARKS) MARKS.remove(0);
        MARKS.add(new Mark(level, ground, radius, lightning, hot, now, Fx.RANDOM.nextLong(), MARKS.size()));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) MARKS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            MARKS.clear();
            return;
        }
        if (mc.isPaused() || MARKS.isEmpty()) return;
        long now = mc.level.getGameTime();
        Iterator<Mark> it = MARKS.iterator();
        while (it.hasNext()) {
            Mark m = it.next();
            long age = now - m.born;
            if (age >= ScorchShape.LIFE_TICKS || age < -200) {
                it.remove();
                continue;
            }
            // Smoke curls off the embers while they still glow.
            if (m.embers.isEmpty()) continue;
            ScorchShape.Ember e = m.embers.get(Fx.RANDOM.nextInt(m.embers.size()));
            double glow = ScorchShape.emberGlow(e, age);
            if (glow > 0.2 && Fx.RANDOM.nextFloat() < 0.25f * glow) {
                double y = m.topAt(e.x(), e.z());
                if (!Double.isNaN(y)) {
                    mc.level.addParticle(Fx.RANDOM.nextInt(4) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                            m.centre.x + e.x(), y + 0.05, m.centre.z + e.z(), Fx.jitter(0.004), 0.02, Fx.jitter(0.004));
                }
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || MARKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer soot = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Mark m : MARKS) m.soot(soot, pose, cam, now);
        buffers.endBatch(RelicRenderTypes.GLASSY);
        RenderType glowType = RelicRenderTypes.additive(RelicRenderTypes.GLOW);
        VertexConsumer glow = buffers.getBuffer(glowType);
        for (Mark m : MARKS) m.glow(glow, pose.pose(), cam, camera, now);
        buffers.endBatch(glowType);
    }

    /** The top of the ground at (x, z) near {@code yRef}, or NaN if there's none close or it's under water. */
    static double groundTop(ClientLevel level, double x, double yRef, double z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), start = Mth.floor(yRef + 1.5);
        for (int y = start; y >= start - 3; y--) {
            pos.set(bx, y, bz);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                double top = y + shape.max(Direction.Axis.Y);
                if (top > yRef + 1.6) return Double.NaN;
                pos.set(bx, Mth.floor(top + 0.01), bz);
                return level.getFluidState(pos).isEmpty() ? top : Double.NaN;
            }
        }
        return Double.NaN;
    }

    // --- one mark ------------------------------------------------------------------------------

    private static final class Mark {
        final Vec3 centre;
        final double radius;
        final boolean lightning;
        final int hot;
        final long seed;
        /** Lifted a hair per mark so overlapping marks don't flicker through each other. */
        final double lift;
        final int cells;
        final double[] tops;
        final int[] lights;
        final List<ScorchShape.Burn> burns;
        final List<ScorchShape.Ember> embers;
        long born;

        Mark(ClientLevel level, Vec3 centre, double radius, boolean lightning, int hot, long born, long seed, int index) {
            this.centre = centre;
            this.radius = radius;
            this.lightning = lightning;
            this.hot = hot;
            this.born = born;
            this.seed = seed;
            this.lift = 0.012 + (index % 6) * 0.0015;
            Random r = new Random(seed);
            this.burns = lightning ? ScorchShape.lichtenberg(r, radius) : List.of();
            this.embers = lightning ? List.of() : ScorchShape.embers(r, radius);
            // Lightning arms reach past the soot of a fire blotch, so its grid covers the full radius.
            this.cells = (int) Math.ceil(radius * 1.15 / CELL);
            int side = cells * 2;
            this.tops = new double[side * side];
            this.lights = new int[side * side];
            for (int i = 0; i < side; i++) {
                for (int k = 0; k < side; k++) {
                    double x = centre.x + (i - cells + 0.5) * CELL, z = centre.z + (k - cells + 0.5) * CELL;
                    double top = groundTop(level, x, centre.y, z);
                    tops[i * side + k] = top;
                    lights[i * side + k] = Double.isNaN(top) ? 0 : LevelRenderer.getLightColor(level, BlockPos.containing(x, top + 0.1, z));
                }
            }
        }

        private int index(double dx, double dz) {
            int i = (int) Math.floor(dx / CELL) + cells, k = (int) Math.floor(dz / CELL) + cells;
            int side = cells * 2;
            return i < 0 || k < 0 || i >= side || k >= side ? -1 : i * side + k;
        }

        double topAt(double dx, double dz) {
            int i = index(dx, dz);
            return i < 0 ? Double.NaN : tops[i];
        }

        void soot(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float now) {
            double presence = ScorchShape.presence(now - born);
            if (presence <= 0) return;
            if (lightning) {
                float r = ((LIGHTNING_SOOT >> 16) & 0xFF) / 255f, g = ((LIGHTNING_SOOT >> 8) & 0xFF) / 255f, b = (LIGHTNING_SOOT & 0xFF) / 255f;
                for (ScorchShape.Burn s : burns) {
                    double mx = (s.x0() + s.x1()) / 2, mz = (s.z0() + s.z1()) / 2;
                    int i = index(mx, mz);
                    if (i < 0 || Double.isNaN(tops[i])) continue;
                    strip(vc, pose, cam, s, tops[i] + lift, s.width() * 1.2, r, g, b, (float) (0.7 * presence), lights[i]);
                }
                // A small blackened pit where the bolt struck.
                blotch(vc, pose, cam, radius * 0.22, 0.85 * presence, SOOT);
                return;
            }
            blotch(vc, pose, cam, radius, 0.9 * presence, SOOT);
        }

        /** The soot blotch, cell by cell on each cell's own block top, alpha smooth across corners. */
        private void blotch(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, double size, double alpha, int rgb) {
            float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
            int side = cells * 2;
            for (int i = 0; i < side; i++) {
                for (int k = 0; k < side; k++) {
                    double top = tops[i * side + k];
                    if (Double.isNaN(top)) continue;
                    double x0 = (i - cells) * CELL, z0 = (k - cells) * CELL, x1 = x0 + CELL, z1 = z0 + CELL;
                    float a00 = (float) (alpha * ScorchShape.blotch(x0, z0, size, seed)), a10 = (float) (alpha * ScorchShape.blotch(x1, z0, size, seed));
                    float a11 = (float) (alpha * ScorchShape.blotch(x1, z1, size, seed)), a01 = (float) (alpha * ScorchShape.blotch(x0, z1, size, seed));
                    if (a00 + a10 + a11 + a01 < 0.02f) continue;
                    double y = top + lift - cam.y;
                    int light = lights[i * side + k];
                    double cx = centre.x - cam.x, cz = centre.z - cam.z;
                    Crystals.vertex(vc, pose, cx + x0, y, cz + z0, r, g, b, a00, light, Crystals.UP);
                    Crystals.vertex(vc, pose, cx + x0, y, cz + z1, r, g, b, a01, light, Crystals.UP);
                    Crystals.vertex(vc, pose, cx + x1, y, cz + z1, r, g, b, a11, light, Crystals.UP);
                    Crystals.vertex(vc, pose, cx + x1, y, cz + z0, r, g, b, a10, light, Crystals.UP);
                }
            }
        }

        private void strip(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, ScorchShape.Burn s, double y, double width,
                           float r, float g, float b, float a, int light) {
            double dx = s.x1() - s.x0(), dz = s.z1() - s.z0();
            double len = Math.hypot(dx, dz);
            if (len < 1e-5) return;
            double sx = -dz / len * width / 2, sz = dx / len * width / 2;
            // Overlap a little along the run so the joints between pieces don't show gaps.
            double ex = dx / len * width * 0.35, ez = dz / len * width * 0.35;
            double ox = centre.x - cam.x, oz = centre.z - cam.z, yy = y - cam.y;
            Crystals.vertex(vc, pose, ox + s.x0() - ex - sx, yy, oz + s.z0() - ez - sz, r, g, b, a, light, Crystals.UP);
            Crystals.vertex(vc, pose, ox + s.x0() - ex + sx, yy, oz + s.z0() - ez + sz, r, g, b, a, light, Crystals.UP);
            Crystals.vertex(vc, pose, ox + s.x1() + ex + sx, yy, oz + s.z1() + ez + sz, r, g, b, a, light, Crystals.UP);
            Crystals.vertex(vc, pose, ox + s.x1() + ex - sx, yy, oz + s.z1() + ez - sz, r, g, b, a, light, Crystals.UP);
        }

        /** The hot part: a cooling Lichtenberg figure, or the embers' glow, full bright and additive. */
        void glow(VertexConsumer vc, Matrix4f m, Vec3 cam, Camera camera, float now) {
            double age = now - born;
            if (lightning) {
                double heat = ScorchShape.heat(age);
                if (heat <= 0.01) return;
                // White hot first, then the relic's own colour, dimming.
                int rgb = com.jams.relicforge.core.visual.ColorMath.mix(hot, 0xFFFFFF, (float) (heat * heat * 0.8));
                for (ScorchShape.Burn s : burns) {
                    int i = index((s.x0() + s.x1()) / 2, (s.z0() + s.z1()) / 2);
                    if (i < 0 || Double.isNaN(tops[i])) continue;
                    double y = tops[i] + lift + 0.004;
                    glowStrip(vc, m, cam, s, y, s.width() * 1.4, rgb, (float) (0.95 * heat));
                    glowStrip(vc, m, cam, s, y, s.width() * 4.0, hot, (float) (0.35 * heat));
                }
                return;
            }
            Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
            for (ScorchShape.Ember e : embers) {
                double g = ScorchShape.emberGlow(e, age);
                if (g <= 0.02) continue;
                double top = topAt(e.x(), e.z());
                if (Double.isNaN(top)) continue;
                double x = centre.x + e.x() - cam.x, y = top + 0.03 - cam.y, z = centre.z + e.z() - cam.z;
                float s = (float) e.size();
                // A hot speck on the ground and a soft halo standing over it.
                quad(vc, m, x - s, y, z - s, x - s, y, z + s, x + s, y, z + s, x + s, y, z - s, 0xFFB050, (float) g);
                float h = s * 3.5f;
                float lx = left.x() * h, ly = left.y() * h, lz = left.z() * h, ux = up.x() * h, uy = up.y() * h, uz = up.z() * h;
                double cy = y + s;
                quad(vc, m, x + lx - ux, cy + ly - uy, z + lz - uz, x - lx - ux, cy - ly - uy, z - lz - uz,
                        x - lx + ux, cy - ly + uy, z - lz + uz, x + lx + ux, cy + ly + uy, z + lz + uz, hot, (float) (0.45 * g));
            }
        }

        private void glowStrip(VertexConsumer vc, Matrix4f m, Vec3 cam, ScorchShape.Burn s, double y, double width, int rgb, float a) {
            double dx = s.x1() - s.x0(), dz = s.z1() - s.z0();
            double len = Math.hypot(dx, dz);
            if (len < 1e-5) return;
            double sx = -dz / len * width / 2, sz = dx / len * width / 2;
            double ex = dx / len * width * 0.3, ez = dz / len * width * 0.3;
            double ox = centre.x - cam.x, oz = centre.z - cam.z, yy = y - cam.y;
            quad(vc, m, ox + s.x0() - ex - sx, yy, oz + s.z0() - ez - sz, ox + s.x0() - ex + sx, yy, oz + s.z0() - ez + sz,
                    ox + s.x1() + ex + sx, yy, oz + s.z1() + ez + sz, ox + s.x1() + ex - sx, yy, oz + s.z1() + ez - sz, rgb, a);
        }

        private static void quad(VertexConsumer vc, Matrix4f m, double x0, double y0, double z0, double x1, double y1, double z1,
                                 double x2, double y2, double z2, double x3, double y3, double z3, int rgb, float alpha) {
            int a = Mth.clamp((int) (alpha * 255), 0, 255), r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            vc.vertex(m, (float) x0, (float) y0, (float) z0).color(r, g, b, a).uv(0, 0).uv2(LightTexture.FULL_BRIGHT).endVertex();
            vc.vertex(m, (float) x1, (float) y1, (float) z1).color(r, g, b, a).uv(0, 1).uv2(LightTexture.FULL_BRIGHT).endVertex();
            vc.vertex(m, (float) x2, (float) y2, (float) z2).color(r, g, b, a).uv(1, 1).uv2(LightTexture.FULL_BRIGHT).endVertex();
            vc.vertex(m, (float) x3, (float) y3, (float) z3).color(r, g, b, a).uv(1, 0).uv2(LightTexture.FULL_BRIGHT).endVertex();
        }
    }
}
