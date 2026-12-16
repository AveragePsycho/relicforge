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
    /** Testbench swap view: crowd figures drawn flat blue. */
    private static boolean tint;

    static {
        // A Bloomed made from a crowd figure takes its place: the figure goes as the body's first tick comes.
        com.jams.relicforge.entity.BloomedFacsimile.clientClaim = id -> {
            Ghost g = GHOSTS.remove(id);
            if (g == null) return Double.NaN;
            ClientLevel level = Minecraft.getInstance().level;
            float now = level == null ? g.t0 : level.getGameTime() + Minecraft.getInstance().getFrameTime();
            float yaw = lerpAngle(ease(g, now), g.pyaw, g.yaw);
            return Math.toDegrees(yaw) - 90.0;   // crowd facing is atan2(z, x); an entity's yaw faces (-sin, cos)
        };
    }

    private static final class Ghost {
        double px, py, pz, x, y, z, stride;
        float pyaw, yaw;
        long t0, seenAt;
        int dur = 4;
        long seed;
        byte state, act;
        int stage = 1;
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
        tint = msg.tint();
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
                g.yaw = s.yaw[k]; // the server's facing is already turned smoothly (capped a tick)
            }
            if (s.hasSeed[k] && (g.lod == null || g.seed != s.seed[k])) {
                g.seed = s.seed[k];
                g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed);
                g.stage = com.jams.relicforge.core.infected.BloomKind.of(g.seed).stage();
            }
            g.state = s.state[k];
            g.act = s.act[k];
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
            double moving = Math.min(1, Math.hypot(g.x - g.px, g.z - g.pz) / g.dur * 12);
            body(pose, vc, g, g.lod != null ? g.lod : (g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed)), stride, moving, t, light);
            pose.popPose();
        }
        buffers.endBatch(RenderType.entityCutoutNoCull(WHITE));
    }

    /**
     * The far body, in pixels (16 = a block), facing +z: legs, torso stooped as its plan stoops, arms, head, each drawn
     * as its BloomLod boxes (clothes, skin, hair, a bag, the biggest growths). (Its parts face -z: boxes are turned half
     * round.) Idle life (I5 A), all from the seed and the activity the server sends, nothing extra on the wire: weight
     * shifts and sway while standing, a jerk of the head or an arm now and then, a slumped lean with hanging arms, day
     * sleepers' drooped heads and slow sway, and a limp for some Rooted and Fruiting bodies.
     */
    private static void body(PoseStack pose, VertexConsumer vc, Ghost g, com.jams.relicforge.core.infected.BloomLod lod,
                             double stride, double moving, float t, int light) {
        long seed = g.seed;
        int ph = (int) (seed & 63);
        boolean chase = g.state == com.jams.relicforge.core.horde.Horde.CHASE;
        boolean sleeper = g.state == com.jams.relicforge.core.horde.Horde.REST;
        boolean lean = !chase && g.act == com.jams.relicforge.core.horde.IdleLife.LEAN && moving < 0.3;
        boolean limp = g.stage >= 2 && (seed >>> 8 & 3) == 0;
        float swing = (float) Math.sin(stride * 1.6) * 0.6f * (float) Math.max(moving, 0.15);
        // Standing life: slow sway, weight shifting side to side, bigger and slower for sleepers.
        float still = (float) (1 - moving);
        float sway = (float) Math.sin(t * (sleeper ? 0.035 : 0.07) + ph) * (sleeper ? 0.12f : 0.06f);
        float shift = (float) Math.sin(t * 0.021 + ph * 0.37) * 0.07f * still;
        // Twitches: one window in a few, a short jerk (head) or a flick (arm).
        long win = ((long) t + ph * 7) / 37;
        long h = com.jams.relicforge.core.horde.IdleLife.mix(seed ^ win * 0x9E3779B97F4A7C15L);
        float jerkT = (float) (((t + ph * 7) % 37) / 37.0);
        float jerk = (h & 7) == 0 && !chase ? (float) Math.sin(Math.min(1, jerkT * 5) * Math.PI) : 0;
        int jerkArm = (h >>> 3 & 7) == 1 && !chase ? (int) (h >>> 6 & 1) : -1;
        float limpDip = limp ? (float) Math.max(0, Math.sin(stride * 1.6)) * 0.08f * (float) moving : 0;
        pose.pushPose();
        pose.translate(0, -limpDip * 1.5f / 16f, 0);
        pose.mulPose(Axis.ZP.rotation(shift + (limp ? limpDip : 0)));
        // Legs (hip at y 12), swinging opposite; a limping body drags its right leg.
        limb(pose, vc, lod, -2, 12, 0, swing, light);
        limb(pose, vc, lod, 2, 12, 0, limp ? -swing * 0.35f : -swing, light);
        // Torso, stooped; leaning bodies and sleepers slump further.
        float slump = lean ? 0.45f : sleeper ? 0.3f * still : 0;
        pose.pushPose();
        pose.translate(0, 12 / 16f, 0);
        pose.mulPose(Axis.XP.rotation((float) Math.toRadians(lod.lean()) + sway + slump));
        boxes(pose, vc, lod, 0, light);
        // Arms: out in front on a hunt, lower when walking idle, hanging when still or slumped.
        float raise = chase ? 1f : lean || sleeper ? 0.05f : 0.15f + 0.45f * (float) moving;
        for (int side = 0; side < 2; side++) {
            float bob = side == 0 ? swing : -swing;
            float flick = jerkArm == side ? jerk * 0.9f : 0;
            pose.pushPose();
            pose.translate((side == 0 ? 6 : -6) / 16f, 10 / 16f, 0);
            pose.mulPose(Axis.XP.rotation((float) (-(Math.PI / 2 - 0.15) * raise + bob * 0.25 - flick - slump * 0.6 + sway * 0.5)));
            boxes(pose, vc, lod, 2 + side, light);
            pose.popPose();
        }
        // Head, lolling: looking ahead again unless asleep or slumped; a jerk snaps it aside.
        float droop = sleeper ? 0.55f * still : lean ? 0.35f : 0;
        pose.translate(0, 12 / 16f, 0);
        pose.mulPose(Axis.XP.rotation((float) -Math.toRadians(lod.lean() * 0.6) - slump * 0.6f + droop));
        float jerkTurn = jerkArm < 0 ? jerk * ((h >>> 9 & 1) == 0 ? 0.5f : -0.5f) : 0;
        pose.mulPose(Axis.YP.rotation(jerkTurn));
        pose.mulPose(Axis.ZP.rotation(sway * 2 + jerk * 0.25f * (jerkArm < 0 ? 1 : 0)));
        boxes(pose, vc, lod, 1, light);
        pose.popPose();
        pose.popPose();
    }

    /** The boxes on one part (host 3, the right arm, is the left arm's mirrored: only its depth turns round). */
    private static void boxes(PoseStack pose, VertexConsumer vc, com.jams.relicforge.core.infected.BloomLod lod, int host, int light) {
        for (float[] b : lod.boxes()) {
            if ((int) b[0] != host) continue;
            float x0 = host == 3 ? b[1] : -b[4], x1 = host == 3 ? b[4] : -b[1];
            box(pose, vc, x0, b[2], -b[6], x1, b[5], -b[3], (int) b[7], light);
        }
    }

    private static void limb(PoseStack pose, VertexConsumer vc, com.jams.relicforge.core.infected.BloomLod lod,
                             float px, float py, float pz, float pitch, int light) {
        pose.pushPose();
        pose.translate(px / 16f, py / 16f, pz / 16f);
        pose.mulPose(Axis.XP.rotation(pitch));
        boxes(pose, vc, lod, 4, light);
        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, float ax, float ay, float az, float bx, float by, float bz, int rgb, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float x0 = ax / 16, y0 = ay / 16, z0 = az / 16, x1 = bx / 16, y1 = by / 16, z1 = bz / 16;
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        if (tint) { r = 0.3f; g = 0.5f; b = 1f; }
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
