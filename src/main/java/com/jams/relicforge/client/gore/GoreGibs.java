package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Severed limbs (design step 4, gibs): when a vanilla humanoid's arm, leg or head comes off, that limb itself (its
 * own model part and skin) flies off, tumbles, lands and lies there with its raw end showing, then sinks away. Client
 * only, at most {@link #CAP} at once (oldest go first), only within {@link #RANGE} blocks of the camera.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class GoreGibs {
    private GoreGibs() {}

    static final int CAP = 24, LIFE = 400, SINK = 60;
    static final double RANGE = 40;
    private static final RandomSource RANDOM = RandomSource.create();

    private static final class Gib {
        final ModelPart part, extra;
        final ResourceLocation texture;
        final double[][] box;
        final boolean jointAtMax;
        final GoreFluid fluid;
        Vec3 pos, vel;
        final Quaternionf rot = new Quaternionf(), spin;
        Quaternionf prevRot = new Quaternionf();
        Vec3 prevPos;
        int age;
        boolean landed;

        Gib(ModelPart part, ModelPart extra, ResourceLocation texture, double[][] box, boolean jointAtMax, GoreFluid fluid, Vec3 pos, Vec3 vel, Quaternionf start, Quaternionf spin) {
            this.part = part;
            this.extra = extra;
            this.texture = texture;
            this.box = box;
            this.jointAtMax = jointAtMax;
            this.fluid = fluid;
            this.pos = this.prevPos = pos;
            this.vel = vel;
            this.rot.set(start);
            this.prevRot.set(start);
            this.spin = spin;
        }
    }

    private static final ArrayDeque<Gib> GIBS = new ArrayDeque<>();

    /** Limb {@code limb} of {@code e} just came off at {@code at}, thrown along {@code dir}. */
    static void spawn(LivingEntity e, BodyPlan.Limb limb, Vec3 at, Vec3 dir, GoreFluid fluid) {
        if (ClientGore.distance(e) > RANGE) return;
        EntityRenderer<? super LivingEntity> r = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e);
        if (!(r instanceof LivingEntityRenderer<?, ?> lr)) return;
        ModelPart part, extra = null;
        double[][] box;
        boolean head = limb.role() == BodyPlan.Role.HEAD, jointAtMax;
        com.jams.relicforge.gore.Limbs limbs = com.jams.relicforge.gore.Limbs.get(e);
        if (lr.getModel() instanceof HumanoidModel<?> m && limbs != null && limbs.plan() != null && limbs.plan().id().startsWith("humanoid")) {
            part = GoreLayer.part(m, limb);
            box = GoreLayer.bounds(part);
            if (head) extra = m.hat;
            jointAtMax = head;
        } else {
            // Any other model: its matched part, if it hangs along its length from its joint (legs, mostly).
            com.jams.relicforge.client.blight.ModelAnatomy ma = com.jams.relicforge.client.blight.ModelAnatomy.of(lr.getModel());
            int[] match = limbs == null || limbs.plan() == null ? null : GoreBodies.match(ma, limbs.plan());
            int idx = limbs == null || match == null ? -1 : limbs.plan().limbs().indexOf(limb);
            if (idx < 0 || match[idx] < 0) return;
            double[] mb = ma.anatomy.mainBox(match[idx]);
            if (mb == null || GoreBodies.longAxis(mb) != 1) return;
            part = ma.parts.get(match[idx]);
            box = new double[][]{{mb[0], mb[1], mb[2]}, {mb[3], mb[4], mb[5]}};
            jointAtMax = Math.abs(mb[4]) < Math.abs(mb[1]);
        }
        if (part == null || box == null) return;
        while (GIBS.size() >= CAP) GIBS.pollFirst();
        Vec3 vel = dir.scale(0.18 + RANDOM.nextDouble() * 0.12).add((RANDOM.nextDouble() - 0.5) * 0.1, 0.22 + RANDOM.nextDouble() * 0.12,
                (RANDOM.nextDouble() - 0.5) * 0.1);
        Quaternionf start = new Quaternionf().rotationY((float) Math.toRadians(-e.yBodyRot + 180));
        Quaternionf spin = new Quaternionf().rotationXYZ((RANDOM.nextFloat() - 0.5f) * 0.6f, (RANDOM.nextFloat() - 0.5f) * 0.3f, (RANDOM.nextFloat() - 0.5f) * 0.6f);
        GIBS.addLast(new Gib(part, extra, lr.getTextureLocation(cast(e)), box, jointAtMax, fluid, at, vel, start, spin));
    }

    @SuppressWarnings("unchecked")
    private static <T extends LivingEntity> T cast(LivingEntity e) {
        return (T) e;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || GIBS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || Minecraft.getInstance().isPaused()) return;
        for (Iterator<Gib> it = GIBS.iterator(); it.hasNext(); ) {
            Gib g = it.next();
            g.prevPos = g.pos;
            g.prevRot.set(g.rot);
            if (++g.age > LIFE) {
                it.remove();
                continue;
            }
            if (g.landed) {
                if (g.age > LIFE - SINK) g.pos = g.pos.add(0, -0.006, 0);
                continue;
            }
            g.vel = g.vel.add(0, -0.04, 0).scale(0.98);
            Vec3 next = g.pos.add(g.vel);
            double top = solidTop(level, next);
            if (!Double.isNaN(top) && next.y < top + 0.08) {
                if (g.vel.y < -0.12) {
                    // Bounces once or twice, then lies still, flat on the ground.
                    g.vel = new Vec3(g.vel.x * 0.5, -g.vel.y * 0.3, g.vel.z * 0.5);
                    next = new Vec3(next.x, top + 0.08, next.z);
                    if (g.fluid != GoreFluid.NONE && g.fluid != GoreFluid.DUST) {
                        GoreStains.add(level, BlockPos.containing(next.x, top - 0.01, next.z), Direction.UP, new Vec3(next.x, top, next.z),
                                0.5, g.fluid.rgb(), RANDOM.nextLong());
                    }
                } else {
                    g.landed = true;
                    next = new Vec3(next.x, top + 0.08, next.z);
                    // Settle flat: keep only its turn about the vertical, lying along the ground.
                    float yaw = (float) Math.atan2(2 * (g.rot.w * g.rot.y + g.rot.x * g.rot.z), 1 - 2 * (g.rot.y * g.rot.y + g.rot.z * g.rot.z));
                    g.rot.rotationY(yaw).rotateX((float) Math.PI / 2);
                }
            } else {
                g.rot.mul(g.spin);
            }
            if (!level.getBlockState(BlockPos.containing(next)).getCollisionShape(level, BlockPos.containing(next)).isEmpty() && g.vel.y >= -0.12) {
                g.vel = new Vec3(-g.vel.x * 0.3, g.vel.y, -g.vel.z * 0.3);
                next = g.pos;
            }
            g.pos = next;
        }
    }

    /** The top of the solid block under (or at) a point, NaN if none within a block. */
    static double solidTop(ClientLevel level, Vec3 p) {
        BlockPos pos = BlockPos.containing(p.x, p.y, p.z);
        for (int i = 0; i < 2; i++) {
            BlockState s = level.getBlockState(pos);
            VoxelShape shape = s.getCollisionShape(level, pos);
            if (!shape.isEmpty()) return pos.getY() + shape.max(Direction.Axis.Y);
            pos = pos.below();
        }
        return Double.NaN;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GIBS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        java.util.Set<RenderType> used = new java.util.LinkedHashSet<>();
        for (Gib g : GIBS) {
            Vec3 p = g.prevPos.lerp(g.pos, partial);
            if (p.distanceToSqr(cam) > RANGE * RANGE) continue;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(p.x, p.y + 0.2, p.z));
            pose.pushPose();
            pose.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            pose.mulPose(new Quaternionf(g.prevRot).slerp(g.rot, partial));
            pose.scale(-1, -1, 1);
            double[] lo = g.box[0], hi = g.box[1];
            pose.translate(-(lo[0] + hi[0]) / 32, -(lo[1] + hi[1]) / 32, -(lo[2] + hi[2]) / 32);
            RenderType skin = RenderType.entityCutoutNoCull(g.texture);
            used.add(skin);
            draw(g.part, pose, buffers.getBuffer(skin), light);
            if (g.extra != null) draw(g.extra, pose, buffers.getBuffer(skin), light);
            // The raw end where it came off, and its bone.
            used.add(RAW);
            VertexConsumer raw = buffers.getBuffer(RAW);
            double end = g.jointAtMax ? hi[1] : lo[1];
            int flesh = GoreDraw.flesh(g.fluid);
            // (Kept WoundMarks.STUMP_LIFT off the skin on every side: closer, they flickered through it at a distance.)
            double lift = com.jams.relicforge.core.gore.WoundMarks.STUMP_LIFT;
            double[] a = {lo[0] + lift, 0, lo[2] + lift}, b = {hi[0] - lift, 0, hi[2] - lift};
            if (!g.jointAtMax) {
                a[1] = end - lift;
                b[1] = end + 0.5;
            } else {
                a[1] = end - 0.5;
                b[1] = end + lift;
            }
            GoreDraw.box(pose, raw, a, b, flesh, -1, flesh, false, light, OverlayTexture.NO_OVERLAY);
            double cx = (lo[0] + hi[0]) / 2, cz = (lo[2] + hi[2]) / 2, w = Math.max(0.35, (hi[0] - lo[0]) * 0.2);
            double[] c0 = {cx - w, g.jointAtMax ? end - 0.3 : end - 0.7, cz - w}, c1 = {cx + w, g.jointAtMax ? end + 0.7 : end + 0.3, cz + w};
            // (The bone's buried end mustn't lie on the flesh's: both are inside, but cutout draws back faces too.)
            if (g.jointAtMax) c0[1] = end - 0.3 - lift;
            else c1[1] = end + 0.3 + lift;
            GoreDraw.box(pose, raw, c0, c1, 0xE6DFC8, -1, 0xE6DFC8, false, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        for (RenderType t : used) buffers.endBatch(t);
    }

    private static final RenderType RAW = RenderType.entityCutoutNoCull(new ResourceLocation("minecraft", "textures/misc/white.png"));

    /** Draws a shared model part at rest, putting its pose back after. */
    private static void draw(ModelPart p, PoseStack pose, VertexConsumer vc, int light) {
        float x = p.x, y = p.y, z = p.z, xr = p.xRot, yr = p.yRot, zr = p.zRot, xs = p.xScale, ys = p.yScale, zs = p.zScale;
        boolean visible = p.visible, skip = p.skipDraw;
        try {
            p.x = p.y = p.z = 0;
            p.xRot = p.yRot = p.zRot = 0;
            p.xScale = p.yScale = p.zScale = 1;
            p.visible = true;
            p.skipDraw = false;
            p.render(pose, vc, light, OverlayTexture.NO_OVERLAY);
        } finally {
            p.x = x;
            p.y = y;
            p.z = z;
            p.xRot = xr;
            p.yRot = yr;
            p.zRot = zr;
            p.xScale = xs;
            p.yScale = ys;
            p.zScale = zs;
            p.visible = visible;
            p.skipDraw = skip;
        }
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        GIBS.clear();
    }
}
