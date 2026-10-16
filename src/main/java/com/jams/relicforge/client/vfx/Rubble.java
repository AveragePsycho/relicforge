package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.GroundMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.extensions.common.IClientBlockExtensions;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Physical rubble (rf73): small lit chunks of real blocks that fly, tumble, bounce off the world,
 * come to rest and sink back into the ground. Each chunk wears a patch of its block's texture, takes
 * the light where it is, and casts a soft contact shadow while airborne. Client only; the server
 * never knows. Bodies collide with block shapes like an entity does ({@link Entity#collideBoundingBox}),
 * because vanilla particles stop dead on the first wall they touch.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Rubble {
    private Rubble() {}

    /** Most chunks alive at once; the oldest give way. */
    static final int MAX_BODIES = 300;
    /** Chunks aren't thrown farther than this from the camera; the sprites cover distant hits. */
    static final double RANGE = 64;
    private static final ResourceLocation SHADOW = new ResourceLocation("textures/misc/shadow.png");
    private static final RenderType SHADOW_TYPE = RenderType.entityShadow(SHADOW);
    private static final List<Body> BODIES = new ArrayList<>();

    /**
     * Throws one chunk of {@code state} from {@code pos} at {@code velocity} (blocks per tick).
     * {@code size} is its edge in blocks; it rests for {@code restTicks} before sinking away.
     */
    public static void throwChunk(ClientLevel level, BlockState state, BlockPos from, Vec3 pos, Vec3 velocity, float size, int restTicks) {
        if (state.getRenderShape() != RenderShape.MODEL) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(pos) > RANGE * RANGE) return;
        TextureAtlasSprite sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
        int tint = 0xFFFFFF;
        if (IClientBlockExtensions.of(state).areBreakingParticlesTinted(state, level, from)) {
            int c = mc.getBlockColors().getColor(state, level, from, 0);
            if (c != -1) tint = c;
        }
        add(new Body(pos, velocity, size, sprite, tint, -1, restTicks));
    }

    /**
     * Throws one ice shard (rf76): a glassy tetrahedron of {@code rgb} that bounces like a chunk, then
     * melts away (shrinks) instead of sinking.
     */
    public static void throwShard(Vec3 pos, Vec3 velocity, float size, int rgb) {
        add(new Body(pos, velocity, size, null, 0xFFFFFF, rgb, 10 + Fx.RANDOM.nextInt(16)));
    }

    private static void add(Body b) {
        if (BODIES.size() >= MAX_BODIES) BODIES.remove(0);
        BODIES.add(b);
    }

    /**
     * Throws every chunk within {@code radius} of {@code centre} outward (rf125, a singularity collapsing):
     * resting ones too, which wake and tumble again. {@code strength} is the push at the centre, blocks a tick.
     */
    public static void blast(Vec3 centre, double radius, double strength) {
        for (Body b : BODIES) {
            Vec3 off = b.pos.subtract(centre);
            double d = off.length();
            if (d > radius) continue;
            Vec3 out = d < 1e-3 ? Fx.randomDir() : off.scale(1 / d);
            double push = strength * (1 - 0.6 * d / radius);
            b.vel = b.vel.add(out.scale(push)).add(0, push * 0.3, 0);
            b.resting = false;
            b.restAge = 0;
            b.spin = Math.max(b.spin, 0.4f);
        }
    }

    /** The block under {@code at} (or {@code fallback} if it has no model), and where it is. */
    public static BlockPos groundBlock(ClientLevel level, Vec3 at) {
        BlockPos.MutableBlockPos p = BlockPos.containing(at.x, at.y + 0.5, at.z).mutable();
        for (int i = 0; i < 4; i++) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && s.getRenderShape() == RenderShape.MODEL && !s.getCollisionShape(level, p).isEmpty()) return p.immutable();
            p.move(Direction.DOWN);
        }
        return null;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) BODIES.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            BODIES.clear();
            return;
        }
        if (mc.isPaused() || BODIES.isEmpty()) return;
        BODIES.removeIf(b -> !b.tick(mc.level));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BODIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose last = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer blocks = buffers.getBuffer(Sheets.cutoutBlockSheet());
        boolean glassy = false;
        for (Body b : BODIES) {
            if (b.sprite != null) b.render(mc.level, blocks, last.pose(), last.normal(), cam, pt);
            else glassy = true;
        }
        buffers.endBatch(Sheets.cutoutBlockSheet());
        if (glassy) {
            VertexConsumer shards = buffers.getBuffer(RelicRenderTypes.GLASSY);
            for (Body b : BODIES) if (b.sprite == null) b.renderShard(mc.level, shards, last, cam, pt);
            buffers.endBatch(RelicRenderTypes.GLASSY);
        }
        VertexConsumer shadows = buffers.getBuffer(SHADOW_TYPE);
        for (Body b : BODIES) b.shadow(shadows, last.pose(), cam, pt);
        buffers.endBatch(SHADOW_TYPE);
    }

    // --- one chunk ---------------------------------------------------------------------------

    /** Cube corners per face, outward normal first; the same layout as a block model's faces. */
    private static final float[][] FACES = {
            {0, 1, 0, -1, 1, -1, 1, 1, -1, 1, 1, 1, -1, 1, 1},
            {0, -1, 0, -1, -1, 1, 1, -1, 1, 1, -1, -1, -1, -1, -1},
            {0, 0, -1, -1, 1, -1, 1, 1, -1, 1, -1, -1, -1, -1, -1},
            {0, 0, 1, 1, 1, 1, -1, 1, 1, -1, -1, 1, 1, -1, 1},
            {-1, 0, 0, -1, 1, 1, -1, 1, -1, -1, -1, -1, -1, -1, 1},
            {1, 0, 0, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1, -1, -1},
    };
    private static final int SINK_TICKS = 20;

    private static final class Body {
        Vec3 pos, prevPos, vel;
        final Quaternionf rot = new Quaternionf(), prevRot = new Quaternionf();
        final Vector3f spinAxis;
        float spin;
        final float size;
        final TextureAtlasSprite sprite;
        final float u0, v0, uvSpan;
        final int tint;
        /** An ice shard's colour, or -1 for a chunk of block. */
        final int glassRgb;
        final int restTicks;
        boolean resting;
        int restAge, age;
        double floorY = Double.NaN;

        Body(Vec3 pos, Vec3 vel, float size, TextureAtlasSprite sprite, int tint, int glassRgb, int restTicks) {
            this.glassRgb = glassRgb;
            this.pos = this.prevPos = pos;
            this.vel = vel;
            this.size = size;
            this.sprite = sprite;
            this.tint = tint;
            this.restTicks = restTicks;
            var r = Fx.RANDOM;
            rot.rotateXYZ(r.nextFloat() * 6.3f, r.nextFloat() * 6.3f, r.nextFloat() * 6.3f);
            prevRot.set(rot);
            spinAxis = new Vector3f(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f).normalize();
            spin = (glassRgb >= 0 ? 0.4f : 0.25f) + r.nextFloat() * 0.4f;
            // A patch of the texture as big as the chunk, somewhere on the face.
            uvSpan = Mth.clamp(size * 16, 2, 16);
            u0 = r.nextFloat() * (16 - uvSpan);
            v0 = r.nextFloat() * (16 - uvSpan);
        }

        /** False once it has sunk away. */
        boolean tick(ClientLevel level) {
            age++;
            prevPos = pos;
            prevRot.set(rot);
            if (resting) {
                restAge++;
                // Chunks sink back into the ground; shards melt where they lie.
                if (restAge > restTicks && glassRgb < 0) pos = pos.add(0, -size / SINK_TICKS, 0);
                return restAge <= restTicks + SINK_TICKS && age < 1200;
            }
            // rf124: inside an inversion, chunks fall the other way; rf125: a singularity drags them into orbit.
            Vec3 turned = InversionFx.gravity(level, pos);
            if (turned != null) return tumble(level, turned.scale(GroundMotion.GRAVITY));
            Vec3 drawn = SingularityFx.pull(level, pos);
            if (drawn != null) return tumble(level, drawn);
            vel = vel.add(0, -GroundMotion.GRAVITY, 0).scale(GroundMotion.AIR_DRAG);
            double h = size * 0.4;
            AABB box = new AABB(pos.x - h, pos.y - h, pos.z - h, pos.x + h, pos.y + h, pos.z + h);
            Vec3 moved = Entity.collideBoundingBox(null, vel, box, level, List.of());
            pos = pos.add(moved);
            double vx = vel.x, vy = vel.y, vz = vel.z;
            if (moved.x != vel.x) vx = GroundMotion.rebound(vel.x);
            if (moved.z != vel.z) vz = GroundMotion.rebound(vel.z);
            boolean landed = moved.y != vel.y && vel.y < 0;
            if (moved.y != vel.y && vel.y > 0) vy = 0;
            if (landed) {
                vy = GroundMotion.bounce(vel.y);
                vx *= GroundMotion.FRICTION;
                vz *= GroundMotion.FRICTION;
                spin *= GroundMotion.SPIN_KEEP;
                if (vy == 0 && vx * vx + vz * vz < GroundMotion.SLIDE_STOP * GroundMotion.SLIDE_STOP * 4) {
                    resting = true;
                    vel = Vec3.ZERO;
                    return true;
                }
            }
            vel = new Vec3(vx, vy, vz);
            if (spin > 0.01f) rot.premul(new Quaternionf().rotateAxis(spin, spinAxis));
            if (age % 4 == 1) floorY = floorBelow(level);
            // Fell out of the world, or flew off: let it go.
            return age < 400 && pos.y > level.getMinBuildHeight() - 8;
        }

        /**
         * A tick under some other pull ({@code accel}, blocks a tick per tick): it falls that way, bounces off
         * whatever it meets and never comes to rest, so when the pull goes it drops back down like everything else.
         */
        private boolean tumble(ClientLevel level, Vec3 accel) {
            vel = vel.add(accel).scale(GroundMotion.AIR_DRAG);
            double h = size * 0.4;
            AABB box = new AABB(pos.x - h, pos.y - h, pos.z - h, pos.x + h, pos.y + h, pos.z + h);
            Vec3 moved = Entity.collideBoundingBox(null, vel, box, level, List.of());
            pos = pos.add(moved);
            double vx = moved.x != vel.x ? GroundMotion.rebound(vel.x) : vel.x;
            double vy = moved.y != vel.y ? GroundMotion.rebound(vel.y) : vel.y;
            double vz = moved.z != vel.z ? GroundMotion.rebound(vel.z) : vel.z;
            if (!moved.equals(vel)) spin *= GroundMotion.SPIN_KEEP;
            vel = new Vec3(vx, vy, vz);
            if (spin > 0.01f) rot.premul(new Quaternionf().rotateAxis(spin, spinAxis));
            floorY = Double.NaN; // no contact shadow on a wall or a ceiling
            return age < 400;
        }

        private double floorBelow(ClientLevel level) {
            BlockPos.MutableBlockPos p = BlockPos.containing(pos).mutable();
            for (int i = 0; i < 5; i++) {
                BlockState s = level.getBlockState(p);
                VoxelShape shape = s.getCollisionShape(level, p);
                if (!shape.isEmpty() && s.isCollisionShapeFullBlock(level, p)) return p.getY() + shape.max(Direction.Axis.Y);
                p.move(Direction.DOWN);
            }
            return Double.NaN;
        }

        void render(ClientLevel level, VertexConsumer vc, Matrix4f pose, Matrix3f normalMat, Vec3 cam, float pt) {
            Vec3 at = prevPos.lerp(pos, pt);
            Quaternionf q = new Quaternionf(prevRot).slerp(rot, pt);
            float half = size / 2;
            if (resting && restAge > restTicks) half *= 1 - Mth.clamp((restAge - restTicks + pt) / SINK_TICKS, 0, 1) * 0.4f;
            BlockPos lightPos = BlockPos.containing(at.x, at.y + 0.3, at.z);
            int light = LevelRenderer.getLightColor(level, lightPos);
            // Vanilla's terrain particles darken to 60% the same way, so chunks sit with the block dust.
            int r = (int) (((tint >> 16) & 0xFF) * 0.85f), g = (int) (((tint >> 8) & 0xFF) * 0.85f), b = (int) ((tint & 0xFF) * 0.85f);
            float uA = sprite.getU(u0), uB = sprite.getU(u0 + uvSpan), vA = sprite.getV(v0), vB = sprite.getV(v0 + uvSpan);
            float[] us = {uA, uB, uB, uA}, vs = {vA, vA, vB, vB};
            Vector3f n = new Vector3f(), p = new Vector3f();
            float ox = (float) (at.x - cam.x), oy = (float) (at.y - cam.y), oz = (float) (at.z - cam.z);
            for (float[] f : FACES) {
                q.transform(n.set(f[0], f[1], f[2]));
                for (int k = 0; k < 4; k++) {
                    q.transform(p.set(f[3 + k * 3], f[4 + k * 3], f[5 + k * 3]).mul(half));
                    vc.vertex(pose, ox + p.x, oy + p.y, oz + p.z).color(r, g, b, 255).uv(us[k], vs[k])
                            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normalMat, n.x, n.y, n.z).endVertex();
                }
            }
        }

        /** A shard: a glassy tetrahedron, shrinking as it melts. */
        void renderShard(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float pt) {
            Vec3 at = prevPos.lerp(pos, pt);
            Quaternionf q = new Quaternionf(prevRot).slerp(rot, pt);
            float s = size * 0.6f;
            if (resting && restAge > restTicks) s *= 1 - Mth.clamp((restAge - restTicks + pt) / SINK_TICKS, 0, 1);
            if (s < 0.005f) return;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(at.x, at.y + 0.3, at.z));
            Vec3[] v = new Vec3[4];
            float[][] corners = {{1, 1.6f, 1}, {-1, -1, 1}, {-1, 1, -1}, {1, -1, -1}};
            Vector3f p = new Vector3f();
            for (int i = 0; i < 4; i++) {
                q.transform(p.set(corners[i][0], corners[i][1], corners[i][2]).mul(s));
                v[i] = at.add(p.x, p.y, p.z);
            }
            Crystals.facet(vc, pose, cam, light, glassRgb, 0.8f, v[0], v[1], v[2]);
            Crystals.facet(vc, pose, cam, light, glassRgb, 0.8f, v[0], v[3], v[1]);
            Crystals.facet(vc, pose, cam, light, glassRgb, 0.8f, v[0], v[2], v[3]);
            Crystals.facet(vc, pose, cam, light, glassRgb, 0.8f, v[1], v[3], v[2]);
        }

        /** A soft dark disc on the floor below, fading and spreading with height. */
        void shadow(VertexConsumer vc, Matrix4f pose, Vec3 cam, float pt) {
            if (resting || Double.isNaN(floorY)) return;
            Vec3 at = prevPos.lerp(pos, pt);
            double height = at.y - size / 2 - floorY;
            if (height < 0 || height > 4) return;
            float alpha = 0.55f * (1 - (float) height / 4);
            float r = size * (0.6f + 0.12f * (float) height);
            float x0 = (float) (at.x - r - cam.x), x1 = (float) (at.x + r - cam.x);
            float z0 = (float) (at.z - r - cam.z), z1 = (float) (at.z + r - cam.z);
            float y = (float) (floorY + 0.015 - cam.y);
            shadowVertex(vc, pose, x0, y, z0, alpha, 0, 0);
            shadowVertex(vc, pose, x0, y, z1, alpha, 0, 1);
            shadowVertex(vc, pose, x1, y, z1, alpha, 1, 1);
            shadowVertex(vc, pose, x1, y, z0, alpha, 1, 0);
        }

        private static void shadowVertex(VertexConsumer vc, Matrix4f pose, float x, float y, float z, float alpha, float u, float v) {
            vc.vertex(pose, x, y, z).color(1f, 1f, 1f, alpha).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(0xF000F0).normal(0, 1, 0).endVertex();
        }
    }
}
