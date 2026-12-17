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
            if (g == null) return null;
            ClientLevel level = Minecraft.getInstance().level;
            float now = level == null ? 0 : level.getGameTime() + Minecraft.getInstance().getFrameTime();
            pose(g, now);
            float yaw = (float) HordeClient.P_YAW;
            // L6: hand the body the figure's stride and arms as drawn this frame, so it carries on from them.
            double stride = HordeClient.P_STRIDE;
            double moving = HordeClient.P_MOVING;
            return new com.jams.relicforge.entity.BloomedFacsimile.Handoff(
                    (float) (Math.toDegrees(yaw) - 90.0),   // crowd facing is atan2(z, x); an entity's yaw faces (-sin, cos)
                    (float) ((stride * HordeClient.STRIDE) % (Math.PI * 2)), raise(g, moving), (float) moving);
        };
    }

    /** Leg swing per block walked (sin(stride * STRIDE)). */
    private static final double STRIDE = 1.6;
    /** Mid detail (T2, L3): figures past MID_OUT draw as their five plain parts, back to full inside MID_IN. */
    private static final double MID_IN = 44, MID_OUT = 52;
    /** Fades (L4): a figure that goes fades out over FADE_OUT ticks (FADE_IN is kept for figures given a bornAt). */
    private static final float FADE_IN = 10, FADE_OUT = 8;
    /** Figures that left (killed, folded, out of range), fading out where they were last drawn. */
    private static final java.util.ArrayList<Ghost> FADING = new java.util.ArrayList<>();

    // ---------------------------------------------------------------- motion between updates

    /**
     * Server ticks ahead of the client clock (the least lag seen, drifting down slowly so a run of late packets is
     * forgiven): sample times are server ticks, drawn at the client's time plus this, less each figure's delay.
     */
    private static double clockOff = Double.NaN;
    /** Samples a figure keeps. */
    private static final int HIST = 5;
    // What pose() found: position, facing (atan2(z, x)), distance walked, 0..1 how fast.
    private static double P_X, P_Y, P_Z, P_YAW, P_STRIDE, P_MOVING;

    /**
     * Where a figure is drawn at client time t: its path through the server's samples, played back a little behind
     * (one update interval and a tick), so it walks at the pace it really went at, round the corners it really took,
     * instead of easing from wherever it was drawn toward the newest point (which hurried, paused and cut corners
     * whenever updates came unevenly). Facing follows the way it walks once it is moving.
     */
    private static void pose(Ghost g, float t) {
        int n = g.hn;
        if (g.delay < g.delayWant) g.delay = Math.min(g.delayWant, g.delay + 0.05f);
        else if (g.delay > g.delayWant) g.delay = Math.max(g.delayWant, g.delay - 0.05f);
        double r = t + (Double.isNaN(clockOff) ? 0 : clockOff) - g.delay;
        int k = n - 1;
        while (k > 0 && g.ht[k] > r) k--;
        if (k >= n - 1 || n == 1) {
            k = n - 1;
            P_X = g.hx[k]; P_Y = g.hy[k]; P_Z = g.hz[k]; P_STRIDE = g.hs[k];
            P_YAW = g.hyaw[k];
            P_MOVING = 0;
            if (n > 1) moveYaw(g, k - 1, k, 0);
            return;
        }
        double span = Math.max(1e-3, g.ht[k + 1] - g.ht[k]);
        double f = Math.max(0, Math.min(1, (r - g.ht[k]) / span));
        P_X = g.hx[k] + (g.hx[k + 1] - g.hx[k]) * f;
        P_Y = g.hy[k] + (g.hy[k + 1] - g.hy[k]) * f;
        P_Z = g.hz[k] + (g.hz[k + 1] - g.hz[k]) * f;
        P_STRIDE = g.hs[k] + (g.hs[k + 1] - g.hs[k]) * f;
        P_YAW = lerpAngle((float) f, g.hyaw[k], g.hyaw[k + 1]);
        double speed = (g.hs[k + 1] - g.hs[k]) / span;
        P_MOVING = Math.min(1, speed * 12);
        moveYaw(g, k, k + 1, speed);
    }

    /** Turns the drawn facing to the way samples a -> b go, more the faster it goes (sideways sliding otherwise). */
    private static void moveYaw(Ghost g, int a, int b, double speed) {
        double dx = g.hx[b] - g.hx[a], dz = g.hz[b] - g.hz[a];
        if (dx * dx + dz * dz < 1e-4) return;
        float w = (float) Math.max(0, Math.min(1, (speed - 0.02) / 0.05));
        if (w > 0) P_YAW = lerpAngle(w, (float) P_YAW, (float) Math.atan2(dz, dx));
    }

    /** Adds a server sample (tick st) to a figure's path. */
    private static void sample(Ghost g, int st, float x, float y, float z, float yaw) {
        if (g.hn > 0 && st <= g.ht[g.hn - 1]) {
            // A resend of the same tick (or out of order): replace the newest.
            if (st < g.ht[g.hn - 1]) return;
            g.hn--;
        }
        double walked = g.hn == 0 ? 0 : g.hs[g.hn - 1] + Math.hypot(x - g.hx[g.hn - 1], z - g.hz[g.hn - 1]);
        if (g.hn > 0) {
            double gap = st - g.ht[g.hn - 1];
            if (gap > 0 && gap < 40) g.delayWant = (float) Math.min(12, gap + 1.5);
            if (Math.hypot(x - g.hx[g.hn - 1], z - g.hz[g.hn - 1]) > 8) g.hn = 0;   // a jump (a fold and back): no slide across
        }
        if (g.hn == HIST) {
            System.arraycopy(g.ht, 1, g.ht, 0, HIST - 1); System.arraycopy(g.hx, 1, g.hx, 0, HIST - 1);
            System.arraycopy(g.hy, 1, g.hy, 0, HIST - 1); System.arraycopy(g.hz, 1, g.hz, 0, HIST - 1);
            System.arraycopy(g.hyaw, 1, g.hyaw, 0, HIST - 1); System.arraycopy(g.hs, 1, g.hs, 0, HIST - 1);
            g.hn--;
        }
        int i = g.hn++;
        g.ht[i] = st; g.hx[i] = x; g.hy[i] = y; g.hz[i] = z; g.hyaw[i] = yaw; g.hs[i] = walked;
    }

    /** The arms' lift, 0 hanging to 1 straight out (as body() draws it). */
    private static float raise(Ghost g, double moving) {
        boolean chase = g.state == com.jams.relicforge.core.horde.Horde.CHASE;
        boolean sleeper = g.state == com.jams.relicforge.core.horde.Horde.REST;
        boolean lean = !chase && g.act == com.jams.relicforge.core.horde.IdleLife.LEAN && moving < 0.3;
        return chase ? 1f : lean || sleeper ? 0.05f : 0.15f + 0.45f * (float) moving;
    }

    private static final class Ghost {
        long seenAt;
        /** Lost parts last seen (W5, AgentEvents.LOST_* bits). */
        byte lost;
        /** Server samples: tick, position, facing, distance walked; how many; playback delay (ticks) and its aim. */
        final double[] ht = new double[HIST], hx = new double[HIST], hy = new double[HIST], hz = new double[HIST], hs = new double[HIST];
        final float[] hyaw = new float[HIST];
        int hn;
        float delay = 5, delayWant = 5;
        int dur = 4;
        long seed;
        byte state, act;
        int stage = 1;
        com.jams.relicforge.core.infected.BloomLod lod, mid;
        /** Drawn at mid detail; when it appeared (fades in if far), when it went (fading out). */
        boolean far;
        float bornAt = -1000, goneAt = Float.NaN;
    }

    /** The five plain parts of a body (T2): each host's boxes merged into one, in that part's first colour. */
    private static com.jams.relicforge.core.infected.BloomLod mid(com.jams.relicforge.core.infected.BloomLod lod) {
        float[][] out = new float[5][];
        for (float[] b : lod.boxes()) {
            int host = (int) b[0];
            if (host < 0 || host > 4) continue;
            // Only the figure's own boxes (growths and wear stick out past it and would bloat the part).
            if (out[host] == null) out[host] = b.clone();
        }
        // Torso: chest and hips together (the second torso box is the hips).
        float[][] boxes = lod.boxes();
        if (boxes.length > 1 && (int) boxes[1][0] == 0 && out[0] != null) {
            out[0][2] = Math.min(out[0][2], boxes[1][2]);
        }
        java.util.ArrayList<float[]> list = new java.util.ArrayList<>();
        for (float[] b : out) if (b != null) list.add(b);
        return new com.jams.relicforge.core.infected.BloomLod(list.toArray(new float[0][]), lod.lean());
    }

    public static int count() {
        return GHOSTS.size();
    }

    public static void receive(HordePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        float pt = Minecraft.getInstance().getFrameTime();
        for (int id : msg.gone()) {
            Ghost g = GHOSTS.remove(id);
            if (g != null && g.lod != null) { g.goneAt = now + pt; FADING.add(g); }
        }
        tint = msg.tint();
        HordeWire.Snapshot s = HordeWire.read(msg.snapshot());
        double off = s.tick - (now + pt);
        clockOff = Double.isNaN(clockOff) || Math.abs(off - clockOff) > 60 ? off : Math.max(off, clockOff - 0.02);
        Vec3 me = Minecraft.getInstance().player == null ? Vec3.ZERO : Minecraft.getInstance().player.position();
        for (int k = 0; k < s.n; k++) {
            Ghost g = GHOSTS.get(s.id[k]);
            if (g == null) {
                g = new Ghost();
                // No fade in: new bodies appear out of sight, or on the spot of the far figure they take over from.
                GHOSTS.put(s.id[k], g);
                boolean near = Math.hypot(s.x[k] - me.x, s.z[k] - me.z) < HordeWire.NEAR;
                g.delay = g.delayWant = (near ? HordeWire.NEAR_EVERY : HordeWire.FAR_EVERY) + 1.5f;
            }
            sample(g, s.tick, s.x[k], s.y[k], s.z[k], s.yaw[k]);   // the server's facing is already turned smoothly
            if (s.hasSeed[k] && (g.lod == null || g.seed != s.seed[k])) {
                g.seed = s.seed[k];
                g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed);
                g.mid = mid(g.lod);
                g.stage = com.jams.relicforge.core.infected.BloomKind.of(g.seed).stage();
            }
            g.state = s.state[k];
            g.act = s.act[k];
            if (s.lost[k] != g.lost) {   // W5: its lost parts changed (or a late viewer's first sight of a wounded body)
                g.lost = s.lost[k];
                com.jams.relicforge.core.horde.AgentEvents.CLIENT.add(s.id[k], com.jams.relicforge.core.horde.AgentEvents.LOST, g.lost & 0xFF, s.tick);
            }
            g.seenAt = now;
        }
    }

    private static float lerpAngle(float f, float a, float b) {
        float d = (float) Mth.wrapDegrees(Math.toDegrees(b - a));
        return a + (float) Math.toRadians(d) * f;
    }

    /**
     * A melee swing that hits no entity: the nearest crowd figure on the crosshair within reach (and before any block)
     * is struck on the server (HordeStrikePacket), which hurts it and makes it a full Bloomed.
     */
    @SubscribeEvent
    public static void attack(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY) return;
        Vec3 eye = mc.player.getEyePosition(mc.getFrameTime()), look = mc.player.getViewVector(mc.getFrameTime());
        double reach = mc.gameMode.getPickRange();
        if (mc.hitResult != null && mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK)
            reach = Math.min(reach, mc.hitResult.getLocation().distanceTo(eye));
        Vec3 end = eye.add(look.scale(reach));
        float t = mc.level.getGameTime() + mc.getFrameTime();
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (var e : GHOSTS.int2ObjectEntrySet()) {
            Ghost g = e.getValue();
            pose(g, t);
            double x = P_X, y = P_Y, z = P_Z;
            if ((x - eye.x) * (x - eye.x) + (z - eye.z) * (z - eye.z) > (reach + 1) * (reach + 1)) continue;
            var hit = new net.minecraft.world.phys.AABB(x - 0.4, y, z - 0.4, x + 0.4, y + 1.9, z + 0.4).clip(eye, end);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(eye);
            if (d < bestD) { bestD = d; best = e.getIntKey(); }
        }
        if (best != 0) com.jams.relicforge.network.ModNetwork.CHANNEL.sendToServer(new com.jams.relicforge.network.HordeStrikePacket(best));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) { GHOSTS.clear(); FADING.clear(); }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GHOSTS.isEmpty() && FADING.isEmpty()) return;
        // The horde benchmark (W0) times this as horde.render.crowd.
        com.jams.relicforge.core.perf.PerfProbe.CLIENT.begin(com.jams.relicforge.core.perf.BenchSections.RENDER_CROWD);
        try {
            renderCrowd(event);
        } finally {
            com.jams.relicforge.core.perf.PerfProbe.CLIENT.end(com.jams.relicforge.core.perf.BenchSections.RENDER_CROWD);
        }
    }

    private static void renderCrowd(RenderLevelStageEvent event) {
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
        java.util.ArrayList<Ghost> faint = new java.util.ArrayList<>();
        for (Ghost g : GHOSTS.values()) {
            if (t - g.bornAt < FADE_IN) { faint.add(g); continue; }
            draw(event, level, pose, vc, bp, g, c, t, 1f);
        }
        buffers.endBatch(RenderType.entityCutoutNoCull(WHITE));
        FADING.removeIf(g -> t - g.goneAt > FADE_OUT || t < g.goneAt - 1);
        if (!faint.isEmpty() || !FADING.isEmpty()) {
            RenderType see = RenderType.entityTranslucent(WHITE);
            VertexConsumer tv = buffers.getBuffer(see);
            for (Ghost g : faint) draw(event, level, pose, tv, bp, g, c, t, Mth.clamp((t - g.bornAt) / FADE_IN, 0.05f, 1f));
            for (Ghost g : FADING) draw(event, level, pose, tv, bp, g, c, g.goneAt, Mth.clamp(1 - (t - g.goneAt) / FADE_OUT, 0f, 1f));
            buffers.endBatch(see);
        }
        alpha = 1f;
    }

    /** Alpha of the figure being drawn (fades). */
    private static float alpha = 1f;

    /** One figure at time t (a fading one is held where it went), full or mid detail by its distance. */
    private static void draw(RenderLevelStageEvent event, ClientLevel level, PoseStack pose, VertexConsumer vc, BlockPos.MutableBlockPos bp,
                             Ghost g, Vec3 c, float t, float a) {
        pose(g, t);
        double x = P_X, y = P_Y, z = P_Z, stride = P_STRIDE, moving = P_MOVING;
        float yaw = (float) P_YAW;
        double dx = x - c.x, dy = y - c.y, dz = z - c.z, d2 = dx * dx + dz * dz;
        if (d2 > 128 * 128) return;
        if (!event.getFrustum().isVisible(new net.minecraft.world.phys.AABB(x - 0.4, y, z - 0.4, x + 0.4, y + 2, z + 0.4))) return;
        if (g.lod == null) { g.lod = com.jams.relicforge.core.infected.BloomLod.of(g.seed); g.mid = mid(g.lod); }
        // T2 with a margin (L3, L4): no flicker between details for a figure walking along the line.
        if (g.far ? d2 < MID_IN * MID_IN : d2 > MID_OUT * MID_OUT) g.far = !g.far;
        int light = LevelRenderer.getLightColor(level, bp.set(Mth.floor(x), Mth.floor(y + 1), Mth.floor(z)));
        com.jams.relicforge.core.perf.PerfProbe.CLIENT.add(com.jams.relicforge.core.perf.BenchSections.COUNT_CROWD, 1);
        alpha = a;
        pose.pushPose();
        pose.translate(dx, dy, dz);
        pose.mulPose(Axis.YP.rotation((float) (Math.PI / 2 - yaw)));
        body(pose, vc, g, g.far ? g.mid : g.lod, stride, moving, t, light);
        pose.popPose();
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
        float swing = (float) Math.sin(stride * STRIDE) * 0.6f * (float) Math.max(moving, 0.15);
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
        float limpDip = limp ? (float) Math.max(0, Math.sin(stride * STRIDE)) * 0.08f * (float) moving : 0;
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
        float raise = raise(g, moving);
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
            com.jams.relicforge.client.FastVertex.put(vc, m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2], r, g, b, alpha, 0.5f, 0.5f,
                    OverlayTexture.NO_OVERLAY, light, tx, ty, tz);
    }
}
