package com.jams.relicforge.client.horde;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.network.HordePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The flow-tier horde on the client (outbreak brief B): agents from {@link HordePacket} snapshots, eased between
 * updates (near ones come every 4 ticks, far every 10), drawn as stand-in bodies (a few flat boxes, arms out, legs
 * swinging with the ground covered) in each Bloomed's own colours, stoop and growths (core.infected.BloomLod, from the
 * seed the full body is built from). Drawn in the level's own entity pass
 * buffers ({@code ShaderPacks.levelBuffers}) so shader packs light them like any mob.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class HordeClient {
    private HordeClient() {}

    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final Int2ObjectOpenHashMap<Ghost> GHOSTS = new Int2ObjectOpenHashMap<>();

    private static final class Ghost {
        double px, py, pz, x, y, z, stride;
        float pyaw, yaw;
        long t0, seenAt;
        int dur = 4;
        long seed;
        com.jams.relicforge.core.infected.BloomLod lod;
    }

    public static int count() {
        return GHOSTS.size();
    }

    public static void receive(HordePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        float pt = Minecraft.getInstance().getFrameTime();
        for (int id : msg.gone()) GHOSTS.remove(id);
        HordeWire.Snapshot s = HordeWire.read(msg.snapshot());
        Vec3 me = Minecraft.getInstance().player == null ? Vec3.ZERO : Minecraft.getInstance().player.position();
        for (int k = 0; k < s.n; k++) {
            Ghost g = GHOSTS.get(s.id[k]);
            if (g == null) {
                g = new Ghost();
                g.px = g.x = s.x[k]; g.py = g.y = s.y[k]; g.pz = g.z = s.z[k];
                g.pyaw = g.yaw = s.yaw[k];
                GHOSTS.put(s.id[k], g);
            } else {
                // Start the next ease from wherever it is drawn now.
                float f = ease(g, now + pt);
                g.px = Mth.lerp(f, g.px, g.x); g.py = Mth.lerp(f, g.py, g.y); g.pz = Mth.lerp(f, g.pz, g.z);
                g.pyaw = lerpAngle(f, g.pyaw, g.yaw);
                g.stride += Math.hypot(s.x[k] - g.px, s.z[k] - g.pz);
                g.x = s.x[k]; g.y = s.y[k]; g.z = s.z[k];
                if (Math.hypot(s.x[k] - g.px, s.z[k] - g.pz) > 0.02) g.yaw = s.yaw[k];
            }
            if (s.hasSeed[k] && (g.lod == null || g.seed != s.seed[k])) {
                g.seed = s.seed[k];
                g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed);
            }
            g.t0 = now;
            g.seenAt = now;
            g.dur = Math.hypot(s.x[k] - me.x, s.z[k] - me.z) < HordeWire.NEAR ? HordeWire.NEAR_EVERY : HordeWire.FAR_EVERY;
        }
    }

    private static float ease(Ghost g, float now) {
        return Mth.clamp((now - g.t0) / g.dur, 0, 1);
    }

    private static float lerpAngle(float f, float a, float b) {
        float d = (float) Mth.wrapDegrees(Math.toDegrees(b - a));
        return a + (float) Math.toRadians(d) * f;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) GHOSTS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long now = level.getGameTime();
        float t = now + event.getPartialTick();
        GHOSTS.values().removeIf(g -> now - g.seenAt > 60); // the server stopped talking about it
        Camera cam = event.getCamera();
        Vec3 c = cam.getPosition();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        PoseStack pose = event.getPoseStack();
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        for (Ghost g : GHOSTS.values()) {
            float f = ease(g, t);
            double x = Mth.lerp(f, g.px, g.x), y = Mth.lerp(f, g.py, g.y), z = Mth.lerp(f, g.pz, g.z);
            double dx = x - c.x, dy = y - c.y, dz = z - c.z;
            if (dx * dx + dz * dz > 112 * 112) continue;
            if (!event.getFrustum().isVisible(new net.minecraft.world.phys.AABB(x - 0.4, y, z - 0.4, x + 0.4, y + 2, z + 0.4))) continue;
            float yaw = lerpAngle(f, g.pyaw, g.yaw);
            double stride = g.stride + Math.hypot(g.x - g.px, g.z - g.pz) * f;
            int light = LevelRenderer.getLightColor(level, bp.set(Mth.floor(x), Mth.floor(y + 1), Mth.floor(z)));
            pose.pushPose();
            pose.translate(dx, dy, dz);
            pose.mulPose(Axis.YP.rotation((float) (Math.PI / 2 - yaw)));
            body(pose, vc, g.seed, g.lod != null ? g.lod : (g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed)), stride, t, light);
            pose.popPose();
        }
        buffers.endBatch(RenderType.entityCutoutNoCull(WHITE));
    }

    /**
     * The far body, in pixels (16 = a block), facing +z: legs, torso stooped as its plan stoops, arms held forward, head,
     * and a flat box for each growth on whichever of those it grows on. (Its parts face -z: boxes are turned half round.)
     */
    private static void body(PoseStack pose, VertexConsumer vc, long seed, com.jams.relicforge.core.infected.BloomLod lod,
                             double stride, float t, int light) {
        float swing = (float) Math.sin(stride * 1.6) * 0.6f;
        float sway = (float) Math.sin(t * 0.07 + (seed & 31)) * 0.06f;
        // Legs (hip at y 12), swinging opposite.
        limb(pose, vc, -2, 12, 0, swing, -2, -12, -2, 2, 0, 2, lod.low(), light);
        limb(pose, vc, 2, 12, 0, -swing, -2, -12, -2, 2, 0, 2, lod.low(), light);
        // Torso, stooped.
        pose.pushPose();
        pose.translate(0, 12 / 16f, 0);
        pose.mulPose(Axis.XP.rotation((float) Math.toRadians(lod.lean()) + sway));
        box(pose, vc, -4, 0, -2, 4, 12, 2, lod.top(), light);
        growths(pose, vc, lod, 0, light);
        // Arms out in front, bobbing with the stride (the parts' left arm is drawn at +x here).
        for (int side = 0; side < 2; side++) {
            float bob = side == 0 ? swing : -swing;
            pose.pushPose();
            pose.translate((side == 0 ? 6 : -6) / 16f, 10 / 16f, 0);
            pose.mulPose(Axis.XP.rotation((float) (-Math.PI / 2 + 0.15 + bob * 0.25)));
            box(pose, vc, -2, -10, -2, 2, 2, 2, lod.skin(), light);
            growths(pose, vc, lod, 2 + side, light);
            pose.popPose();
        }
        // Head, lolling, looking ahead again.
        pose.translate(0, 12 / 16f, 0);
        pose.mulPose(Axis.XP.rotation((float) -Math.toRadians(lod.lean() * 0.6)));
        pose.mulPose(Axis.ZP.rotation(sway * 2));
        box(pose, vc, -4, 0, -4, 4, 8, 4, lod.skin(), light);
        growths(pose, vc, lod, 1, light);
        pose.popPose();
    }

    /** The growth boxes on one part (host 3, the right arm, is the left arm's mirrored: only its depth turns round). */
    private static void growths(PoseStack pose, VertexConsumer vc, com.jams.relicforge.core.infected.BloomLod lod, int host, int light) {
        for (float[] b : lod.boxes()) {
            if ((int) b[0] != host) continue;
            float x0 = host == 3 ? b[1] : -b[4], x1 = host == 3 ? b[4] : -b[1];
            box(pose, vc, x0, b[2], -b[6], x1, b[5], -b[3], (int) b[7], light);
        }
    }

    private static void limb(PoseStack pose, VertexConsumer vc, float px, float py, float pz, float pitch,
                             float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int light) {
        pose.pushPose();
        pose.translate(px / 16f, py / 16f, pz / 16f);
        pose.mulPose(Axis.XP.rotation(pitch));
        box(pose, vc, x0, y0, z0, x1, y1, z1, rgb, light);
        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, float ax, float ay, float az, float bx, float by, float bz, int rgb, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float x0 = ax / 16, y0 = ay / 16, z0 = az / 16, x1 = bx / 16, y1 = by / 16, z1 = bz / 16;
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        quad(vc, m, n, -1, 0, 0, r * 0.8f, g * 0.8f, b * 0.8f, light, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(vc, m, n, 1, 0, 0, r * 0.8f, g * 0.8f, b * 0.8f, light, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        quad(vc, m, n, 0, -1, 0, r * 0.6f, g * 0.6f, b * 0.6f, light, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, m, n, 0, 1, 0, r, g, b, light, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(vc, m, n, 0, 0, -1, r * 0.9f, g * 0.9f, b * 0.9f, light, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        quad(vc, m, n, 0, 0, 1, r * 0.9f, g * 0.9f, b * 0.9f, light, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float nx, float ny, float nz, float r, float g, float b,
                             int light, float... p) {
        // One-call vertices (client.FastVertex): the chained writes cost ~4x as much per vertex.
        com.jams.relicforge.client.FastVertex.normal(n, nx, ny, nz);
        float tx = com.jams.relicforge.client.FastVertex.nx(), ty = com.jams.relicforge.client.FastVertex.ny(), tz = com.jams.relicforge.client.FastVertex.nz();
        for (int i = 0; i < 4; i++)
            com.jams.relicforge.client.FastVertex.put(vc, m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2], r, g, b, 1f, 0.5f, 0.5f,
                    OverlayTexture.NO_OVERLAY, light, tx, ty, tz);
    }
}
