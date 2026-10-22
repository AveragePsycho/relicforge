package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.TabletShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;

/**
 * Psychic rune tablets (rf133): slabs of deepslate tile carved with a glyph glowing in the relic's
 * colour wrench up out of the ground where a psychic power lands, turf flung off them, hang in the air
 * circling the spot as if held by a mind, then drop and break into chunks with a last flare of the
 * glyph. An area's edge raises a standing circle of them facing in. Shapes in {@link TabletShape}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class RuneTablets {
    private RuneTablets() {}

    private static final int MAX_FIELDS = 24;
    private static final BlockState STONE = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final List<Field> FIELDS = new ArrayList<>();

    /** A few tablets about {@code size} tall drifting round {@code ground} for {@code life} ticks. */
    public static void cluster(ClientLevel level, Vec3 ground, double size, int life, int glyph) {
        add(level, ground, TabletShape.cluster(new Random(RANDOM.nextLong()), size), life, glyph);
    }

    /** A standing circle of tablets round an edge {@code radius} out from {@code ground}. */
    public static void circle(ClientLevel level, Vec3 ground, double radius, double size, int life, int glyph) {
        add(level, ground, TabletShape.circle(new Random(RANDOM.nextLong()), radius, size), life, glyph);
    }

    private static void add(ClientLevel level, Vec3 ground, List<TabletShape.Tablet> tablets, int life, int glyph) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (cam.distanceToSqr(ground) > Rubble.RANGE * Rubble.RANGE) return;
        if (FIELDS.size() >= MAX_FIELDS) FIELDS.remove(0);
        Field f = new Field(ground, tablets, level.getGameTime(), Math.max(TabletShape.RISE_TICKS + TabletShape.DROP_TICKS + 4, life), glyph);
        FIELDS.add(f);
        f.wrench(level);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) FIELDS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            FIELDS.clear();
            return;
        }
        if (mc.isPaused() || FIELDS.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Field> it = FIELDS.iterator();
        while (it.hasNext()) {
            Field f = it.next();
            long age = now - f.born;
            if (age >= f.life) {
                f.shatter(level);
                it.remove();
            } else if (age < -200) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || FIELDS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float now = level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        TextureAtlasSprite face = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(STONE);
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (Field f : FIELDS) f.stone(vc, pose, cam, face, level, now);
        buffers.endBatch(Sheets.cutoutBlockSheet());
        RenderType glowType = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
        VertexConsumer glow = buffers.getBuffer(glowType);
        for (Field f : FIELDS) f.glyphs(glow, pose.pose(), cam, now);
        buffers.endBatch(glowType);
    }

    /** A tablet's frame at one moment: centre, sideways, up and out of its face. */
    private record Frame(Vec3 centre, Vec3 side, Vec3 up, Vec3 out, double glow) {}

    // --- one field ----------------------------------------------------------------------------------

    private static final class Field {
        final Vec3 centre;
        final List<TabletShape.Tablet> tablets;
        final long born;
        final int life;
        final int glyph;

        Field(Vec3 centre, List<TabletShape.Tablet> tablets, long born, int life, int glyph) {
            this.centre = centre;
            this.tablets = tablets;
            this.born = born;
            this.life = life;
            this.glyph = glyph;
        }

        Frame frame(TabletShape.Tablet t, double age) {
            double[] p = TabletShape.pose(t, age, life);
            Vec3 c = centre.add(p[0], p[1], p[2]);
            Vec3 toward = new Vec3(-Math.cos(p[3]), 0, -Math.sin(p[3]));
            double cy = Math.cos(t.yaw()), sy = Math.sin(t.yaw());
            Vec3 fwd = new Vec3(toward.x * cy - toward.z * sy, 0, toward.x * sy + toward.z * cy);
            Vec3 side = new Vec3(0, 1, 0).cross(fwd).normalize();
            // Lean back about the sideways axis.
            Vec3 up = new Vec3(0, Math.cos(t.tilt()), 0).add(fwd.scale(-Math.sin(t.tilt())));
            Vec3 out = side.cross(up).normalize();
            return new Frame(c, side, up, out, p[4]);
        }

        /** Up out of the ground: turf thrown off where each tablet breaks the surface, a grinding thud and a hum. */
        void wrench(ClientLevel level) {
            for (TabletShape.Tablet t : tablets) {
                Frame f = frame(t, TabletShape.RISE_TICKS);
                Vec3 at = new Vec3(f.centre.x, centre.y, f.centre.z);
                BlockPos g = Rubble.groundBlock(level, at.add(0, 1, 0));
                if (g == null) continue;
                BlockState state = level.getBlockState(g);
                for (int k = 0; k < 3; k++) {
                    double q = RANDOM.nextDouble() * Math.PI * 2;
                    Vec3 o = new Vec3(Math.cos(q), 0, Math.sin(q));
                    Rubble.throwChunk(level, state, g, new Vec3(at.x, g.getY() + 1.1, at.z).add(o.scale(0.2)),
                            o.scale(0.04 + RANDOM.nextDouble() * 0.05).add(0, 0.15 + RANDOM.nextDouble() * 0.12, 0),
                            0.08f + RANDOM.nextFloat() * 0.1f, 30 + RANDOM.nextInt(30));
                }
            }
            ClientSounds.play(level, centre.x, centre.y + 0.5, centre.z, SoundEvents.DEEPSLATE_TILES_PLACE, SoundSource.PLAYERS, 1.1f, 0.5f);
            ClientSounds.play(level, centre.x, centre.y + 1, centre.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7f, 0.7f);
        }

        /** The drop lands: each tablet breaks into chunks and its glyph flares out. */
        void shatter(ClientLevel level) {
            for (TabletShape.Tablet t : tablets) {
                Frame f = frame(t, life);
                int n = 4 + RANDOM.nextInt(3);
                for (int k = 0; k < n; k++) {
                    Vec3 at = f.centre.add(f.side.scale(Fx.jitter(t.width() * 0.4))).add(f.up.scale(Fx.jitter(t.height() * 0.4)));
                    Rubble.throwChunk(level, STONE, BlockPos.containing(at), at,
                            new Vec3(Fx.jitter(0.08), 0.06 + RANDOM.nextDouble() * 0.1, Fx.jitter(0.08)),
                            (float) Math.max(0.07, t.thick() * (0.8 + RANDOM.nextDouble() * 0.8)), 25 + RANDOM.nextInt(35));
                }
                WorldFx.flash(f.centre, (float) t.height() * 0.7f, glyph, 6);
            }
            ClientSounds.play(level, centre.x, centre.y + 0.5, centre.z, SoundEvents.DEEPSLATE_TILES_BREAK, SoundSource.PLAYERS, 1.2f, 0.7f);
        }

        void stone(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, TextureAtlasSprite face, ClientLevel level, float now) {
            double age = now - born;
            if (age < 0 || age >= life) return;
            Matrix4f m = pose.pose();
            Matrix3f nm = pose.normal();
            for (TabletShape.Tablet t : tablets) {
                Frame f = frame(t, age);
                if (f.centre.y + t.height() * 0.6 < centre.y - 0.1) continue;
                int light = LevelRenderer.getLightColor(level, BlockPos.containing(f.centre));
                Vec3 sx = f.side.scale(t.width() / 2), sy = f.up.scale(t.height() / 2), sz = f.out.scale(t.thick() / 2);
                Vec3 c = f.centre;
                // Faces: front and back carry the whole tile texture; the thin edges take a strip of it.
                box(vc, m, nm, cam, c, sx, sy, sz, face, light);
            }
        }

        private static void box(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 cam, Vec3 c, Vec3 sx, Vec3 sy, Vec3 sz,
                                TextureAtlasSprite t, int light) {
            Vec3[] axes = {sz, sz.scale(-1), sx, sx.scale(-1), sy, sy.scale(-1)};
            Vec3[][] spans = {{sx, sy}, {sx.scale(-1), sy}, {sz.scale(-1), sy}, {sz, sy}, {sx, sz.scale(-1)}, {sx, sz}};
            for (int i = 0; i < 6; i++) {
                Vec3 n = axes[i], a = spans[i][0], b = spans[i][1];
                Vec3 fc = c.add(n);
                boolean big = i < 2;
                float u0 = t.getU(big ? 0 : 6), u1 = t.getU(big ? 16 : 10), v0 = t.getV(0), v1 = t.getV(big ? 16 : 16);
                Vec3 normal = n.normalize();
                Vec3 p0 = fc.subtract(a).subtract(b), p1 = fc.add(a).subtract(b), p2 = fc.add(a).add(b), p3 = fc.subtract(a).add(b);
                vertex(vc, m, nm, cam, p0, u0, v1, light, normal);
                vertex(vc, m, nm, cam, p1, u1, v1, light, normal);
                vertex(vc, m, nm, cam, p2, u1, v0, light, normal);
                vertex(vc, m, nm, cam, p3, u0, v0, light, normal);
                vertex(vc, m, nm, cam, p3, u0, v0, light, normal);
                vertex(vc, m, nm, cam, p2, u1, v0, light, normal);
                vertex(vc, m, nm, cam, p1, u1, v1, light, normal);
                vertex(vc, m, nm, cam, p0, u0, v1, light, normal);
            }
        }

        private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 cam, Vec3 p, float u, float v, int light, Vec3 n) {
            vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).color(255, 255, 255, 255).uv(u, v)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, (float) n.x, (float) n.y, (float) n.z).endVertex();
        }

        /** The carved glyph on both faces, full bright: a hot core line and a soft wider glow. */
        void glyphs(VertexConsumer vc, Matrix4f m, Vec3 cam, float now) {
            double age = now - born;
            if (age < 0 || age >= life) return;
            int core = com.jams.relicforge.core.visual.ColorMath.mix(glyph, 0xFFFFFF, 0.45f);
            for (TabletShape.Tablet t : tablets) {
                Frame f = frame(t, age);
                float g = (float) Mth.clamp(f.glow, 0, 1.5);
                if (g < 0.02f) continue;
                for (int faceSide = -1; faceSide <= 1; faceSide += 2) {
                    Vec3 off = f.out.scale((t.thick() / 2 + 0.006) * faceSide);
                    Vec3 sx = f.side.scale(t.width() / 2 * 0.75 * faceSide), sy = f.up.scale(t.height() / 2 * 0.75);
                    List<double[]> pts = t.glyph();
                    for (int k = 1; k < pts.size(); k++) {
                        double[] a = pts.get(k - 1), b = pts.get(k);
                        if (Double.isNaN(a[0]) || Double.isNaN(b[0])) continue;
                        Vec3 pa = f.centre.add(off).add(sx.scale(a[0])).add(sy.scale(a[1]));
                        Vec3 pb = f.centre.add(off).add(sx.scale(b[0])).add(sy.scale(b[1]));
                        line(vc, m, cam, pa, pb, f.out, t.width() * 0.05, core, Math.min(1, g));
                        line(vc, m, cam, pa, pb, f.out.scale(1.0), t.width() * 0.16, glyph, 0.3f * Math.min(1, g));
                    }
                }
            }
        }

        private static void line(VertexConsumer vc, Matrix4f m, Vec3 cam, Vec3 a, Vec3 b, Vec3 normal, double width, int rgb, float alpha) {
            Vec3 d = b.subtract(a);
            if (d.lengthSqr() < 1e-8) return;
            Vec3 s = d.cross(normal).normalize().scale(width / 2);
            Vec3 e = d.normalize().scale(width / 2);
            Vec3 p0 = a.subtract(e).subtract(s), p1 = a.subtract(e).add(s), p2 = b.add(e).add(s), p3 = b.add(e).subtract(s);
            int al = Mth.clamp((int) (alpha * 255), 0, 255), r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, bl = rgb & 0xFF;
            for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
                vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).color(r, g, bl, al)
                        .uv(0.5f, 0.5f).uv2(LightTexture.FULL_BRIGHT).endVertex();
            }
        }
    }
}
