package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.BoneShape;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * Necrotic bone spurs (rf133): curved horns of real bone (the bone block's own texture, rotting toward
 * the relic's colour at the root) punch up out of the ground where a necrotic power lands, clods of the
 * turf thrown off them, stand over a stain of rot, then crack and sink back, shedding bone chunks. An
 * area's edge grows a ribcage curling in over it instead. Lit like an entity. Shapes in {@link BoneShape}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BoneSpurs {
    private BoneSpurs() {}

    private static final int MAX_FIELDS = 32;
    private static final BlockState BONE = Blocks.BONE_BLOCK.defaultBlockState();
    private static final List<Field> FIELDS = new ArrayList<>();

    /** A burst of horns about {@code size} tall at {@code ground}, starting after {@code delay} ticks. */
    public static void cluster(ClientLevel level, Vec3 ground, double size, int delay, int hold, int rot) {
        add(level, ground, BoneShape.cluster(new Random(RANDOM.nextLong()), size), delay, hold, rot);
    }

    /** A ribcage round an edge {@code radius} out from {@code ground}. */
    public static void ribcage(ClientLevel level, Vec3 ground, double radius, double size, int delay, int hold, int rot) {
        add(level, ground, BoneShape.ribcage(new Random(RANDOM.nextLong()), radius, size), delay, hold, rot);
    }

    private static void add(ClientLevel level, Vec3 centre, List<BoneShape.Spur> spurs, int delay, int hold, int rot) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (cam.distanceToSqr(centre) > Rubble.RANGE * Rubble.RANGE) return;
        if (FIELDS.size() >= MAX_FIELDS) FIELDS.remove(0);
        FIELDS.add(new Field(level, centre, spurs, level.getGameTime() + delay, hold, rot));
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
            if (age == 0) f.burst(level);
            if (age == BoneShape.GROW_TICKS + f.hold) {
                ClientSounds.play(level, f.centre.x, f.centre.y + 0.5, f.centre.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 0.9f, 0.6f);
            }
            if (age > BoneShape.GROW_TICKS + f.hold) f.shed(level, age);
            if (age > BoneShape.lifetime(f.hold) + 30) it.remove();
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || FIELDS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        // The rot stains first, then the bone.
        VertexConsumer stain = buffers.getBuffer(RelicRenderTypes.GLASSY);
        for (Field f : FIELDS) f.stains(stain, pose, cam, now);
        buffers.endBatch(RelicRenderTypes.GLASSY);
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(BONE);
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (Field f : FIELDS) f.render(vc, pose, cam, sprite, now);
        buffers.endBatch(Sheets.cutoutBlockSheet());
    }

    // --- one burst --------------------------------------------------------------------------------

    private static final class Field {
        final Vec3 centre;
        final List<BoneShape.Spur> spurs;
        final double[] footY;
        final int[] lights;
        final BlockState[] ground;
        final BlockPos[] groundPos;
        final long born;
        final int hold;
        final int rot;

        Field(ClientLevel level, Vec3 centre, List<BoneShape.Spur> spurs, long born, int hold, int rot) {
            this.centre = centre;
            this.born = born;
            this.hold = hold;
            this.rot = rot;
            List<BoneShape.Spur> kept = new ArrayList<>();
            List<double[]> tops = new ArrayList<>();
            for (BoneShape.Spur s : spurs) {
                double top = Scorch.groundTop(level, centre.x + s.ox(), centre.y, centre.z + s.oz());
                if (Double.isNaN(top)) continue;
                kept.add(s);
                tops.add(new double[]{top});
            }
            this.spurs = kept;
            int n = kept.size();
            this.footY = new double[n];
            this.lights = new int[n];
            this.ground = new BlockState[n];
            this.groundPos = new BlockPos[n];
            for (int i = 0; i < n; i++) {
                BoneShape.Spur s = kept.get(i);
                footY[i] = tops.get(i)[0];
                BlockPos above = BlockPos.containing(centre.x + s.ox(), footY[i] + 0.1, centre.z + s.oz());
                lights[i] = LevelRenderer.getLightColor(level, above);
                groundPos[i] = above.below();
                ground[i] = level.getBlockState(groundPos[i]);
            }
        }

        Vec3 foot(int i) {
            BoneShape.Spur s = spurs.get(i);
            return new Vec3(centre.x + s.ox(), footY[i], centre.z + s.oz());
        }

        /** Out of the ground: clods of the turf thrown off every root, and a dry crack. */
        void burst(ClientLevel level) {
            for (int i = 0; i < spurs.size(); i++) {
                Vec3 at = foot(i);
                if (ground[i].isAir()) continue;
                for (int k = 0; k < 2; k++) {
                    double q = RANDOM.nextDouble() * Math.PI * 2;
                    Vec3 out = new Vec3(Math.cos(q), 0, Math.sin(q));
                    Rubble.throwChunk(level, ground[i], groundPos[i], at.add(out.scale(0.15)).add(0, 0.1, 0),
                            out.scale(0.05 + RANDOM.nextDouble() * 0.05).add(0, 0.16 + RANDOM.nextDouble() * 0.1, 0),
                            0.08f + RANDOM.nextFloat() * 0.1f, 30 + RANDOM.nextInt(30));
                }
            }
            ClientSounds.play(level, centre.x, centre.y + 0.5, centre.z, SoundEvents.BONE_BLOCK_PLACE, SoundSource.PLAYERS, 1.0f, 0.55f);
            ClientSounds.play(level, centre.x, centre.y + 0.5, centre.z, SoundEvents.SKELETON_STEP, SoundSource.PLAYERS, 0.8f, 0.5f);
        }

        /** Sinking: bone breaks off the spurs as they go down. */
        void shed(ClientLevel level, long age) {
            if (age > BoneShape.lifetime(hold)) return;
            double risen = BoneShape.risen(age, hold);
            for (int i = 0; i < spurs.size(); i++) {
                if (RANDOM.nextFloat() > 0.35f) continue;
                BoneShape.Spur s = spurs.get(i);
                double t = RANDOM.nextDouble() * 0.8;
                double[] p = BoneShape.spine(s, t);
                double sunk = (1 - risen) * (s.height() + 0.15);
                Vec3 at = foot(i).add(p[0], p[1] - sunk, p[2]);
                if (at.y < footY[i] + 0.05) continue;
                Rubble.throwChunk(level, BONE, BlockPos.containing(at), at,
                        new Vec3(Fx.jitter(0.06), 0.04 + RANDOM.nextDouble() * 0.08, Fx.jitter(0.06)),
                        (float) Math.max(0.06, s.radius() * (0.6 + RANDOM.nextDouble() * 0.6)), 20 + RANDOM.nextInt(30));
            }
        }

        void stains(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float now) {
            float age = now - born;
            if (age < 0) return;
            float end = BoneShape.lifetime(hold);
            float alpha = 0.5f * Math.min(1, age / 4f) * Math.max(0, Math.min(1, (end + 30 - age) / 30f));
            if (alpha < 0.01f) return;
            int rgb = ColorMath.mix(rot, 0x1C2410, 0.7f);
            float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
            for (int i = 0; i < spurs.size(); i++) {
                Vec3 c = foot(i).add(0, 0.011, 0);
                double rad = spurs.get(i).radius() * 3.2;
                int segs = 9;
                for (int k = 0; k < segs; k++) {
                    double a0 = k * Math.PI * 2 / segs, a1 = (k + 1) * Math.PI * 2 / segs;
                    double r0 = rad * (0.85 + 0.2 * Math.sin(a0 * 3 + i)), r1 = rad * (0.85 + 0.2 * Math.sin(a1 * 3 + i));
                    Vec3 p0 = c.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), p1 = c.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1);
                    Crystals.vertex(vc, pose, c.x - cam.x, c.y - cam.y, c.z - cam.z, r, g, b, alpha, lights[i], Crystals.UP);
                    Crystals.vertex(vc, pose, p0.x - cam.x, p0.y - cam.y, p0.z - cam.z, r, g, b, 0, lights[i], Crystals.UP);
                    Crystals.vertex(vc, pose, p1.x - cam.x, p1.y - cam.y, p1.z - cam.z, r, g, b, 0, lights[i], Crystals.UP);
                    Crystals.vertex(vc, pose, p1.x - cam.x, p1.y - cam.y, p1.z - cam.z, r, g, b, 0, lights[i], Crystals.UP);
                }
            }
        }

        void render(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, TextureAtlasSprite sprite, float now) {
            float age = now - born;
            if (age <= 0) return;
            double risen = BoneShape.risen(age, hold);
            if (risen <= 0.005) return;
            for (int i = 0; i < spurs.size(); i++) spur(vc, pose, cam, sprite, i, risen);
        }

        /**
         * One horn: rings round its bent spine, sunk by how far it still has to rise (the ground hides the
         * rest), the bone's colour rotting to the relic's toward the root.
         */
        private void spur(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, TextureAtlasSprite sprite, int idx, double risen) {
            BoneShape.Spur s = spurs.get(idx);
            Vec3 foot = foot(idx).add(0, -(1 - risen) * (s.height() + 0.15) - 0.08, 0);
            int n = BoneShape.SEGMENTS, sides = BoneShape.SIDES;
            Vec3[][] rings = new Vec3[n + 1][sides];
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n;
                double[] a = BoneShape.spine(s, Math.max(0, t - 0.05)), b = BoneShape.spine(s, Math.min(1, t + 0.05));
                Vec3 tangent = new Vec3(b[0] - a[0], b[1] - a[1], b[2] - a[2]).normalize();
                Vec3 u = tangent.cross(new Vec3(0.3, 0.1, 1)).normalize(), v = tangent.cross(u);
                double[] p = BoneShape.spine(s, t);
                double rad = BoneShape.thickness(s, t);
                for (int j = 0; j < sides; j++) {
                    double q = j * Math.PI * 2 / sides + s.twist();
                    rings[k][j] = foot.add(p[0], p[1], p[2]).add(u.scale(Math.cos(q) * rad)).add(v.scale(Math.sin(q) * rad));
                }
            }
            int rotten = ColorMath.mix(rot, 0x7A8060, 0.55f);
            Matrix4f m = pose.pose();
            Matrix3f nm = pose.normal();
            for (int k = 0; k < n; k++) {
                int c0 = ColorMath.mix(rotten, 0xFFFFFF, (float) Math.pow(k / (double) n, 0.7));
                int c1 = ColorMath.mix(rotten, 0xFFFFFF, (float) Math.pow((k + 1) / (double) n, 0.7));
                float v0 = sprite.getV(16.0 * k / n), v1 = sprite.getV(16.0 * (k + 1) / n);
                for (int j = 0; j < sides; j++) {
                    int jn = (j + 1) % sides;
                    Vec3 a = rings[k][j], b = rings[k][jn], c = rings[k + 1][jn], d = rings[k + 1][j];
                    Vec3 normal = c.subtract(a).cross(d.subtract(b));
                    double len = normal.length();
                    if (len < 1e-9) normal = new Vec3(0, 1, 0);
                    else normal = normal.scale(1 / len);
                    // Outward for this winding? Flip if it points at the spine.
                    Vec3 mid = a.add(c).scale(0.5);
                    Vec3 axis = rings[k][0].add(rings[k][sides / 2]).scale(0.5);
                    if (normal.dot(mid.subtract(axis)) < 0) normal = normal.scale(-1);
                    float u0 = sprite.getU(16.0 * j / sides), u1 = sprite.getU(16.0 * (j + 1) / sides);
                    vertex(vc, m, nm, cam, a, u0, v0, c0, lights[idx], normal);
                    vertex(vc, m, nm, cam, b, u1, v0, c0, lights[idx], normal);
                    vertex(vc, m, nm, cam, c, u1, v1, c1, lights[idx], normal);
                    vertex(vc, m, nm, cam, d, u0, v1, c1, lights[idx], normal);
                    // And the other way round, so the outside shows whichever way the rings ran.
                    vertex(vc, m, nm, cam, d, u0, v1, c1, lights[idx], normal);
                    vertex(vc, m, nm, cam, c, u1, v1, c1, lights[idx], normal);
                    vertex(vc, m, nm, cam, b, u1, v0, c0, lights[idx], normal);
                    vertex(vc, m, nm, cam, a, u0, v0, c0, lights[idx], normal);
                }
            }
        }

        private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 cam, Vec3 p, float u, float v, int rgb, int light, Vec3 n) {
            vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
                    .color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255).uv(u, v)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, (float) n.x, (float) n.y, (float) n.z).endVertex();
        }
    }
}
