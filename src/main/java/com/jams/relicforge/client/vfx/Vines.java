package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.VineShape;
import com.jams.relicforge.core.visual.VineShape.Strand;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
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
import java.util.List;

/**
 * The verdant element's vines as real geometry (rf96, {@link VineShape}): woody stems with leaves that
 * burst out of the turf (throwing chunks of it), twist up whatever they root, hold, then wither, shedding
 * leaves, and sink back. A strike on the ground throws up a ring of arching tendrils. Stems are tapered
 * four-sided tubes textured with moss, leaves are azalea leaf cards, all drawn with entity lighting.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Vines {
    private Vines() {}

    private static final RandomSource RANDOM = RandomSource.create();
    private static final int MAX = 64;
    private static final ResourceLocation STEM = new ResourceLocation("block/moss_block");
    private static final ResourceLocation BARK = new ResourceLocation("block/mangrove_log");
    private static final ResourceLocation LEAF = new ResourceLocation("block/azalea_leaves");

    private record Growth(Fx f, Vec3 at, List<Strand> strands, long start, int hold, boolean[] shed) {}

    private static final List<Growth> ACTIVE = new ArrayList<>();

    /** Vines rooting something {@code width} wide and {@code height} tall at {@code feet} for {@code hold} ticks. */
    static void wrap(Fx f, Vec3 feet, double width, double height, int hold) {
        burst(f, feet, 0.6 + width * 0.5, 3);
        sound(f.level, feet, SoundEvents.ROOTED_DIRT_BREAK, 0.9f, 0.8f);
        sound(f.level, feet, SoundEvents.AZALEA_LEAVES_PLACE, 0.8f, 0.7f);
        if (!ClientConfig.physicalVfx()) {
            leaves(f, feet.add(0, height * 0.3, 0), 6);
            return;
        }
        add(new Growth(f, feet, VineShape.wrap(f.seed ^ (long) (feet.x * 31 + feet.z * 17), width, height),
                f.level.getGameTime(), hold, new boolean[1]));
    }

    /** Tendrils arching out of the ground round a strike. */
    static void sprout(Fx f, Vec3 at, double radius) {
        Vec3 ground = f.onGround(at);
        burst(f, ground, radius * 0.6, 5);
        if (ClientConfig.physicalVfx()) Heave.start(f.level, ground, (float) (radius * 0.8), 0.25f);
        sound(f.level, ground, SoundEvents.ROOTED_DIRT_BREAK, 1.0f, 0.7f);
        sound(f.level, ground, SoundEvents.BIG_DRIPLEAF_TILT_DOWN, 0.6f, 0.8f);
        if (!ClientConfig.physicalVfx()) {
            leaves(f, ground.add(0, 0.5, 0), 10);
            return;
        }
        add(new Growth(f, ground, VineShape.sprout(f.seed ^ (long) (at.x * 13 + at.z * 29), radius),
                f.level.getGameTime(), 24, new boolean[1]));
    }

    private static void add(Growth g) {
        if (ACTIVE.size() >= MAX) ACTIVE.remove(0);
        ACTIVE.add(g);
    }

    /** Turf thrown up where vines break through. */
    private static void burst(Fx f, Vec3 at, double spread, int chunks) {
        BlockPos below = BlockPos.containing(at.x, at.y - 0.5, at.z);
        BlockState ground = f.level.getBlockState(below);
        if (ground.isAir() || !ClientConfig.physicalVfx()) return;
        for (int i = 0; i < chunks; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 from = at.add(Math.cos(ang) * spread * 0.6, 0.1, Math.sin(ang) * spread * 0.6);
            Rubble.throwChunk(f.level, ground, below, from,
                    new Vec3(Math.cos(ang) * 0.1, 0.2 + RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.1),
                    0.09f + RANDOM.nextFloat() * 0.1f, 40 + RANDOM.nextInt(40));
        }
    }

    private static void leaves(Fx f, Vec3 at, int n) {
        for (int i = 0; i < n; i++) {
            f.body(ElementLookHolder.LEAF, 0.8f, 30).setMotion(jitter(0.05), 0.02 + RANDOM.nextDouble() * 0.04, jitter(0.05))
                    .spawn(f.level, at.x + jitter(0.4), at.y + jitter(0.3), at.z + jitter(0.4));
        }
    }

    // --- tick: withering sheds leaves -----------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            ACTIVE.clear();
            return;
        }
        long now = level.getGameTime();
        ACTIVE.removeIf(g -> {
            long age = now - g.start();
            if (!g.shed()[0] && age >= Math.max(VineShape.GROW_TICKS, g.hold())) {
                g.shed()[0] = true;
                // Letting go: the leaves fall, the stems creak and sink.
                for (Strand s : g.strands()) {
                    for (int k : s.leaves()) {
                        double[] p = s.points().get(k);
                        g.f().body(ElementLookHolder.LEAF, 0.7f, 34).setMotion(jitter(0.03), 0.01, jitter(0.03))
                                .spawn(level, g.at().x + p[0], g.at().y + p[1], g.at().z + p[2]);
                    }
                }
                sound(level, g.at(), SoundEvents.AZALEA_LEAVES_BREAK, 0.7f, 0.9f);
            }
            return age > VineShape.lifetime(g.hold());
        });
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    // --- render ----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        double now = level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack stack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        RenderType type = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
        VertexConsumer vc = buffers.getBuffer(type);
        var atlas = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite stem = atlas.apply(STEM), bark = atlas.apply(BARK), leaf = atlas.apply(LEAF);
        for (Growth g : ACTIVE) {
            double age = now - g.start();
            double reach = VineShape.reach(age, g.hold());
            if (reach <= 0) continue;
            // Withering: the vine thins and darkens as it sinks back.
            double wither = age > Math.max(VineShape.GROW_TICKS, g.hold()) ? reach : 1;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(g.at().add(0, 0.5, 0)));
            stack.pushPose();
            stack.translate(g.at().x - cam.x, g.at().y - cam.y, g.at().z - cam.z);
            Matrix4f pose = stack.last().pose();
            Matrix3f normal = stack.last().normal();
            float shade = (float) (0.55 + 0.45 * wither);
            int i = 0;
            for (Strand s : g.strands()) {
                drawStrand(vc, pose, normal, s, reach, wither, i++ % 2 == 0 ? stem : bark, leaf, shade, light);
            }
            stack.popPose();
        }
        buffers.endBatch(type);
    }

    private static void drawStrand(VertexConsumer vc, Matrix4f pose, Matrix3f normal, Strand s, double reach, double wither,
                                   TextureAtlasSprite stem, TextureAtlasSprite leaf, float shade, int light) {
        List<double[]> pts = s.points();
        int segs = pts.size() - 1;
        double shown = reach * segs;
        int full = (int) Math.floor(shown);
        double[] prevA = null;
        double[][] prevRing = null;
        for (int k = 0; k <= Math.min(segs, full + 1); k++) {
            double[] p = pts.get(k);
            if (k == full + 1) {
                // The growing tip, part way along its last segment.
                double frac = shown - full;
                double[] q = pts.get(full);
                p = new double[]{q[0] + (p[0] - q[0]) * frac, q[1] + (p[1] - q[1]) * frac, q[2] + (p[2] - q[2]) * frac};
            }
            double[] d = k < segs ? sub(pts.get(k + 1), pts.get(k)) : sub(pts.get(k), pts.get(k - 1));
            double t = k / (double) segs;
            double radius = s.thickness() * VineShape.taper(t) * (0.4 + 0.6 * wither);
            double[][] ring = ring(p, d, radius);
            if (prevRing != null) {
                float v0 = (float) ((k - 1) % 4) * 4, v1 = v0 + 4;
                for (int side = 0; side < 4; side++) {
                    int n = (side + 1) % 4;
                    float u0 = side * 4, u1 = u0 + 4;
                    double[] nrm = sub(mid(prevRing[side], prevRing[n]), prevA);
                    quad(vc, pose, normal, prevRing[side], prevRing[n], ring[n], ring[side],
                            stem.getU(u0), stem.getU(u1), stem.getV(v0), stem.getV(v1), nrm, shade, light);
                }
            }
            prevRing = ring;
            prevA = p;
            if (k <= full && s.leaves().contains(k)) drawLeaf(vc, pose, normal, p, d, k, leaf, shade, light, 0.3 * wither);
        }
    }

    private static void drawLeaf(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] at, double[] along, int k,
                                 TextureAtlasSprite sprite, float shade, int light, double size) {
        if (size < 0.03) return;
        double[] dir = norm(along);
        double[] side = norm(cross(dir, new double[]{0, 1, 0}));
        if (Double.isNaN(side[0])) side = new double[]{1, 0, 0};
        if (k % 2 == 1) side = new double[]{-side[0], -side[1], -side[2]};
        // A leaf on a short stalk, angled out and up from the stem.
        double[] base = add(at, scale(side, 0.05));
        double[] out = norm(add(side, new double[]{0, 0.6, 0}));
        double[] w = scale(dir, size * 0.5);
        double[] a = add(base, w), b = sub(base, w);
        double[] c = add(b, scale(out, size)), e = add(a, scale(out, size));
        quad(vc, pose, normal, a, b, c, e, sprite.getU(0), sprite.getU(16), sprite.getV(16), sprite.getV(0),
                cross(dir, out), shade, light);
    }

    private static double[][] ring(double[] p, double[] d, double r) {
        double[] dir = norm(d);
        double[] ref = Math.abs(dir[1]) > 0.9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
        double[] u = norm(cross(dir, ref)), v = cross(dir, u);
        double[][] out = new double[4][];
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4;
            out[i] = add(p, add(scale(u, Math.cos(a) * r), scale(v, Math.sin(a) * r)));
        }
        return out;
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] a, double[] b, double[] c, double[] d,
                             float u0, float u1, float v0, float v1, double[] n, float shade, int light) {
        double[] nn = norm(n);
        if (Double.isNaN(nn[0])) nn = new double[]{0, 1, 0};
        vertex(vc, pose, normal, a, u0, v1, nn, shade, light);
        vertex(vc, pose, normal, b, u1, v1, nn, shade, light);
        vertex(vc, pose, normal, c, u1, v0, nn, shade, light);
        vertex(vc, pose, normal, d, u0, v0, nn, shade, light);
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, Matrix3f normal, double[] p, float u, float v, double[] n,
                               float shade, int light) {
        vc.vertex(pose, (float) p[0], (float) p[1], (float) p[2]).color(shade, shade, shade, 1f).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normal, (float) n[0], (float) n[1], (float) n[2]).endVertex();
    }

    // --- small vector helpers --------------------------------------------------------------------------

    private static double[] add(double[] a, double[] b) { return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]}; }
    private static double[] sub(double[] a, double[] b) { return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
    private static double[] scale(double[] a, double s) { return new double[]{a[0] * s, a[1] * s, a[2] * s}; }
    private static double[] mid(double[] a, double[] b) { return scale(add(a, b), 0.5); }
    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    private static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9 ? new double[]{Double.NaN, 0, 0} : scale(a, 1 / l);
    }

    private static void sound(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.9f + RANDOM.nextFloat() * 0.2f), false);
    }

    private static double jitter(double r) {
        return (RANDOM.nextDouble() * 2 - 1) * r;
    }

    /** The leaf look, for falling leaves whatever the relic's other elements. */
    private static final class ElementLookHolder {
        static final ElementLook LEAF = ElementLook.of("verdant");
    }
}
