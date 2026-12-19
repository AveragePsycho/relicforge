package com.jams.relicforge.client.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.crowd.CrowdRenderer;
import com.jams.relicforge.client.facsimile.FacsimileRenderer;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.bake.ClipSet;
import com.jams.relicforge.core.bake.Pose;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdBodies;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.Governor;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.core.gore.GoreSetting;
import com.jams.relicforge.core.gore.LimbState;
import com.jams.relicforge.core.gore.WoundFamily;
import com.jams.relicforge.core.horde.AgentEvents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Gore on the crowd (horde playtest round 2, R5): the crowd's Bloomed are sim agents drawn from baked bodies, not
 * entities, so none of the entity gore runs for them. This takes the crowd's own events for ANY drawn body, whatever
 * its tier: a HIT sprays spores and stains where it landed (its weapon's family deciding wet or dry, a Broken limb
 * more), a LOST limb flies off as a piece of the body's own baked mesh (tumbling, landing, lying a while) with the
 * spray of a limb coming off, and a death leaves the body lying (CrowdFrame's corpses, capped by the gore setting).
 *
 * <p>Cost: effects only within {@link #SPRAY_R} (stains within GoreStains.RANGE) and at most {@link #PER_TICK} a tick;
 * at most {@link #GIBS} limbs in the air or lying, each drawn from its mid meshes through a pooled pose (no allocation
 * per frame). Bodies with nothing happening cost nothing here.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class CrowdGore implements CrowdFrame.Gore {
    static final CrowdGore INSTANCE = new CrowdGore();

    static final double SPRAY_R = 40;
    static final int PER_TICK = 24;
    static final int GIBS = 24;
    /** A limb lies this long (ticks), then sinks away over the last {@link #SINK}. */
    static final int GIB_LIFE = 400, SINK = 40;
    static final int CORPSES = 64;
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(FacsimileRenderer.TEXTURE);

    private long tickNo;
    private int effectsThisTick;

    private CrowdGore() {
        for (int i = 0; i < GIBS; i++) gibs[i] = new Gib();
    }

    // ------------------------------------------------------------------------------------------------- events

    // Events come in during the crowd's frame (horde.render.crowd); they are only written down here, into fixed
    // arrays (no allocation), and sprayed, sounded and thrown at the client tick, outside the frame's budget.
    static final int QUEUE = 64;
    private final byte[] qType = new byte[QUEUE];
    private final int[] qArg = new int[QUEUE], qLost = new int[QUEUE];
    /** A LOST event's body as it stood when it lost the part (crowd wounds: gibs fly from the posed body), and its length. */
    private final float[] qPose = new float[QUEUE * POSE];
    private final int[] qPoseN = new int[QUEUE];
    static final int POSE = 24 * 12;
    private final double[] qX = new double[QUEUE], qY = new double[QUEUE], qZ = new double[QUEUE], qDist = new double[QUEUE];
    private final float[] qYaw = new float[QUEUE];
    private final BakedBody[] qBody = new BakedBody[QUEUE];
    private int qN;

    @Override
    public void event(CrowdBodies b, int s, int agentId, byte type, int arg, float t) {
        if (type != AgentEvents.HIT && type != AgentEvents.LOST) return;
        if (ClientGore.setting() == GoreSetting.OFF) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        net.minecraft.client.Camera camera = mc.gameRenderer.getMainCamera();
        double dx = b.px[s] - camera.getPosition().x, dy = b.py[s] - camera.getPosition().y, dz = b.pz[s] - camera.getPosition().z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist > SPRAY_R) return;
        if (mc.level.getGameTime() != tickNo) {
            tickNo = mc.level.getGameTime();
            effectsThisTick = 0;
        }
        if (type == AgentEvents.HIT && ++effectsThisTick > PER_TICK) return;
        if (qN == QUEUE) return;
        int q = qN++;
        qType[q] = type;
        qArg[q] = arg;
        qLost[q] = b.lost[s];   // (what it showed before this event: the frame sets the new mask after)
        qX[q] = b.px[s]; qY[q] = b.py[s]; qZ[q] = b.pz[s];
        qYaw[q] = b.pyaw[s];
        qBody[q] = b.body[s];
        qDist[q] = dist;
        qPoseN[q] = 0;
        BakedBody pb = b.body[s];
        if (type == AgentEvents.LOST && pb != null && pb.parts * 12 <= POSE && CrowdRenderer.FRAME.poseNow(s, poseTmp)) {
            System.arraycopy(poseTmp, 0, qPose, q * POSE, pb.parts * 12);
            qPoseN[q] = pb.parts * 12;
        }
    }

    private final float[] poseTmp = new float[POSE];
    /** The queue entry whose pose the gibs being thrown use (-1: the rest pose). */
    private int poseQ = -1;

    /** The client tick: what the frame wrote down is sprayed, sounded and thrown. */
    private void drain(ClientLevel level, net.minecraft.world.entity.Entity source) {
        GoreSetting setting = ClientGore.setting();
        for (int q = 0; q < qN; q++) {
            BakedBody body = qBody[q];
            qBody[q] = null;
            poseQ = qPoseN[q] > 0 ? q : -1;
            if (setting != GoreSetting.OFF) spray(level, source, setting, qType[q], qArg[q], qLost[q], qX[q], qY[q], qZ[q], qYaw[q], body, qDist[q]);
        }
        qN = 0;
    }

    private void spray(ClientLevel level, net.minecraft.world.entity.Entity source, GoreSetting setting, byte type, int arg, int lostBefore,
                       double bx, double by, double bz, float yaw, BakedBody body, double dist) {
        double fx = Math.cos(yaw), fz = Math.sin(yaw), lx = fz, lz = -fx;   // its front, and its left
        double k = body != null ? body.scale / 16.0 : 1 / 16.0;
        if (type == AgentEvents.HIT) {
            // The point in world pixels (x to its left, y up, z to its front).
            double px = AgentEvents.hitX(arg) / 16.0, py = AgentEvents.hitY(arg) / 16.0, pz = AgentEvents.hitZ(arg) / 16.0;
            Vec3 at = new Vec3(bx + lx * px + fx * pz, by + py, bz + lz * px + fz * pz);
            // Away from where it was struck: outward through the point, from the body's middle.
            double ox = lx * px + fx * pz, oz = lz * px + fz * pz, ol = Math.sqrt(ox * ox + oz * oz);
            Vec3 dir = ol > 1e-3 ? new Vec3(ox / ol, 0, oz / ol) : new Vec3(fx, 0, fz);
            WoundFamily fam = family(AgentEvents.hitFamily(arg));
            if (!fam.wounds()) return;
            int stage = AgentEvents.hitBroken(arg) ? LimbState.BROKEN : LimbState.HURT;
            ClientGore.sound(level, at, stage, fam, GoreFluid.SPORE);
            ClientGore.effects(level, source, at, dir, stage, fam, GoreFluid.SPORE, dist, k);
            return;
        }
        // LOST: the parts that went since the body last showed them.
        int gone = arg & ~lostBefore & (AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R | AgentEvents.LOST_LEG_L | AgentEvents.LOST_LEG_R
                | AgentEvents.LOST_HEAD | AgentEvents.LOST_HALF);
        if (gone == 0 || body == null) return;
        if ((gone & AgentEvents.LOST_HALF) != 0) gone &= ~(AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R | AgentEvents.LOST_HEAD);
        for (int bit = 1; bit <= AgentEvents.LOST_HALF; bit <<= 1) {
            if ((gone & bit) == 0) continue;
            // Where the part joins, roughly (body pixels: right +X, up +Y): arms at the shoulders, legs at the hips.
            double sx = 0, sy;
            if (bit == AgentEvents.LOST_HEAD) sy = 26;
            else if (bit == AgentEvents.LOST_HALF) sy = 12;
            else if (bit == AgentEvents.LOST_ARM_L || bit == AgentEvents.LOST_ARM_R) { sx = bit == AgentEvents.LOST_ARM_L ? -6 : 6; sy = 21; }
            else { sx = bit == AgentEvents.LOST_LEG_L ? -2 : 2; sy = 8; }
            // (Body right is the facing's -left.)
            double wx = bx - lx * sx * k, wz = bz - lz * sx * k;
            Vec3 at = new Vec3(wx, by + sy * k, wz);
            double ol = Math.abs(sx) < 1e-3 ? 0 : Math.signum(sx);
            Vec3 dir = ol == 0 ? new Vec3(fx, 0, fz) : new Vec3(-lx * ol, 0, -lz * ol);
            ClientGore.sound(level, at, LimbState.GONE, WoundFamily.CUT, GoreFluid.SPORE);
            ClientGore.effects(level, source, at, dir, LimbState.GONE, WoundFamily.CUT, GoreFluid.SPORE, dist, k);
            if (!body.standIn && setting == GoreSetting.FULL) spawnGib(body, bit, bx, by, bz, yaw, dir, level);
        }
    }

    private static WoundFamily family(int ordinal) {
        WoundFamily[] all = WoundFamily.values();
        return ordinal > 0 && ordinal < all.length ? all[ordinal] : WoundFamily.CUT;
    }

    // ------------------------------------------------------------------------------------------------- gibs

    /** A limb in flight or lying: the body's own mid meshes, its parts at rest, turned and moved as one piece. */
    private static final class Gib {
        boolean live;
        BakedBody body;
        int limb;
        double x, y, z;
        float yaw;
        /** Rest pose of the whole body (parts x 12), and the drawn copy. */
        float[] rest = new float[32 * 12], drawn = new float[32 * 12];
        /** The piece's pivot (its root part's joint), body pixels. */
        float cx, cy, cz;
        /** Offset from where it started, and velocity, body pixels (per tick); last tick's offset for smoothing. */
        float ox, oy, oz, vx, vy, vz, pox, poy, poz;
        /** Tumble: unit axis, angle and spin (radians per tick); last tick's angle. */
        float ax, ay, az, angle, spin, pangle;
        int age;
        boolean landed;
        int light;
    }

    private final Gib[] gibs = new Gib[GIBS];

    private void spawnGib(BakedBody body, int limb, double x, double y, double z, float yaw, Vec3 dir, ClientLevel level) {
        if (body.mid == null) return;
        Gib g = null;
        for (Gib c : gibs) if (!c.live) { g = c; break; }
        if (g == null) {
            // Full: the oldest goes.
            for (Gib c : gibs) if (g == null || c.age > g.age) g = c;
        }
        int len = body.parts * 12;
        if (g.rest.length < len) { g.rest = new float[len]; g.drawn = new float[len]; }
        if (poseQ >= 0 && qPoseN[poseQ] == len) System.arraycopy(qPose, poseQ * POSE, g.rest, 0, len);
        else Pose.compute(body, body.clips, ClipSet.IDLE_STAND, 0, g.rest);
        // The pivot: the root part of the piece (one whose parent is not in it).
        int root = -1;
        for (int p = 0; p < body.parts; p++) {
            if (!BodyEmitter.lostRole(body.role[p], limb)) continue;
            int pp = body.parent[p];
            if (pp < 0 || !BodyEmitter.lostRole(body.role[pp], limb)) { root = p; break; }
        }
        if (root < 0) return;
        g.live = true;
        g.body = body;
        g.limb = limb;
        g.x = x; g.y = y; g.z = z;
        g.yaw = yaw;
        g.cx = g.rest[root * 12 + 3];
        g.cy = g.rest[root * 12 + 7];
        g.cz = g.rest[root * 12 + 11];
        // Thrown out the way the spray goes (world dir to body pixels: the inverse of BodyEmitter's turn), and up.
        float th = (float) (Math.PI * 1.5 - yaw), c = (float) Math.cos(th), sn = (float) Math.sin(th);
        float bx = (float) (c * dir.x - sn * dir.z), bz = (float) (sn * dir.x + c * dir.z);
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        float speed = 1.2f + r.nextFloat() * 0.8f;
        g.vx = bx * speed;
        g.vz = bz * speed;
        g.vy = 1.6f + r.nextFloat() * 1.0f;
        g.ox = g.oy = g.oz = g.pox = g.poy = g.poz = 0;
        float ax = r.nextFloat() - 0.5f, ay = r.nextFloat() - 0.5f, az = r.nextFloat() - 0.5f, al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (al < 1e-3) { ax = 1; al = 1; }
        g.ax = ax / al; g.ay = ay / al; g.az = az / al;
        g.angle = g.pangle = 0;
        g.spin = 0.25f + r.nextFloat() * 0.25f;
        g.age = 0;
        g.landed = false;
        g.light = LevelRenderer.getLightColor(level, BlockPos.containing(x, y + 0.5, z));
    }

    /** One tick of the limbs: gravity, the ground under them (blocks), a bounce, then lying still and sinking. */
    private void tickGibs(ClientLevel level) {
        for (Gib g : gibs) {
            if (!g.live) continue;
            if (++g.age > GIB_LIFE) { g.live = false; g.body = null; continue; }
            g.pox = g.ox; g.poy = g.oy; g.poz = g.oz;
            g.pangle = g.angle;
            float k = g.body.scale / 16f;
            if (!g.landed) {
                g.vy -= 0.9f;   // ~0.08 blocks/tick^2 at a 1.4 scale body
                g.ox += g.vx; g.oy += g.vy; g.oz += g.vz;
                g.angle += g.spin;
                // Where it is in the world, and the ground under it.
                float th = (float) (Math.PI * 1.5 - g.yaw), c = (float) Math.cos(th), sn = (float) Math.sin(th);
                float px = g.cx + g.ox, pz = g.cz + g.oz;
                double wx = g.x + (c * px + sn * pz) * k, wz = g.z + (-sn * px + c * pz) * k;
                double wy = g.y + (g.cy + g.oy) * k;
                double ground = ground(level, wx, wy, wz);
                double lowest = (ground - g.y) / k - g.cy + 1.5;   // (its joint a pixel or two off the ground)
                if (g.oy <= lowest) {
                    g.oy = (float) lowest;
                    if (g.vy < -2f) {
                        g.vy = -g.vy * 0.25f;
                        g.vx *= 0.5f; g.vz *= 0.5f;
                        g.spin *= 0.5f;
                    } else {
                        g.landed = true;
                        g.vx = g.vy = g.vz = 0;
                        g.spin = 0;
                        g.pox = g.ox; g.poy = g.oy; g.poz = g.oz; g.pangle = g.angle;
                        g.light = LevelRenderer.getLightColor(level, BlockPos.containing(wx, ground + 0.2, wz));
                    }
                }
            } else if (g.age > GIB_LIFE - SINK) {
                g.oy -= 0.15f;
                g.poy = g.oy + 0.15f;
            }
        }
    }

    /** The top of what stands under a point, within 4 blocks down (collision shapes, so slabs and steps count). */
    private static double ground(ClientLevel level, double x, double y, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = (int) Math.floor(y);
        for (int by = top; by >= top - 4; by--) {
            m.set(bx, by, bz);
            var st = level.getBlockState(m);
            if (st.isAir()) continue;
            var shape = st.getCollisionShape(level, m);
            if (shape.isEmpty()) continue;
            double h = by + shape.max(net.minecraft.core.Direction.Axis.Y);
            if (h <= y + 0.5) return h;
        }
        return top - 4;
    }

    // ------------------------------------------------------------------------------------------------- draw

    private final BodyEmitter emitter = new BodyEmitter();
    private final float[] m34 = new float[12], n33 = new float[9];
    private VertexConsumer vc;
    private final BodyEmitter.VertexSink sink = (x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz) ->
            vc.vertex(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);

    private void draw(RenderLevelStageEvent event) {
        boolean any = false;
        for (Gib g : gibs) if (g.live) { any = true; break; }
        if (!any) return;
        PoseStack.Pose last = event.getPoseStack().last();
        Matrix4f m = last.pose();
        m34[0] = m.m00(); m34[1] = m.m10(); m34[2] = m.m20(); m34[3] = m.m30();
        m34[4] = m.m01(); m34[5] = m.m11(); m34[6] = m.m21(); m34[7] = m.m31();
        m34[8] = m.m02(); m34[9] = m.m12(); m34[10] = m.m22(); m34[11] = m.m32();
        Matrix3f n = last.normal();
        n33[0] = n.m00(); n33[1] = n.m10(); n33[2] = n.m20();
        n33[3] = n.m01(); n33[4] = n.m11(); n33[5] = n.m21();
        n33[6] = n.m02(); n33[7] = n.m12(); n33[8] = n.m22();
        emitter.view(m34, n33);
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        vc = buffers.getBuffer(SOLID);
        Vec3 cam = event.getCamera().getPosition();
        float pt = event.getPartialTick();
        for (Gib g : gibs) {
            if (!g.live) continue;
            pose(g, pt);
            double x = g.x - cam.x, z = g.z - cam.z;
            // (Nearer than 6 blocks both sides are drawn, as the crowd does: the squashed parts' quads are then empty, not culled.)
            emitter.body(sink, g.body, Governor.MID, g.drawn, x, g.y - cam.y, z, g.yaw, g.light,
                    OverlayTexture.NO_OVERLAY, 1f, 0, x * x + z * z > 36, false);
        }
        buffers.endBatch(SOLID);
        vc = null;
    }

    /**
     * The piece's parts turned about its pivot and moved by its offset; every other part squashed to nothing (its
     * quads face nowhere and are culled before they are written).
     */
    private static void pose(Gib g, float pt) {
        BakedBody body = g.body;
        float ox = g.pox + (g.ox - g.pox) * pt, oy = g.poy + (g.oy - g.poy) * pt, oz = g.poz + (g.oz - g.poz) * pt;
        float a = g.pangle + (g.angle - g.pangle) * pt;
        float c = (float) Math.cos(a), s = (float) Math.sin(a), t = 1 - c, x = g.ax, y = g.ay, z = g.az;
        float r00 = t * x * x + c, r01 = t * x * y - s * z, r02 = t * x * z + s * y;
        float r10 = t * x * y + s * z, r11 = t * y * y + c, r12 = t * y * z - s * x;
        float r20 = t * x * z - s * y, r21 = t * y * z + s * x, r22 = t * z * z + c;
        float[] in = g.rest, out = g.drawn;
        for (int p = 0; p < body.parts; p++) {
            int o = p * 12;
            if (!inPiece(body, p, g.limb)) {
                for (int k = 0; k < 12; k++) out[o + k] = 0;
                continue;
            }
            for (int row = 0; row < 3; row++) {
                float ra = row == 0 ? r00 : row == 1 ? r10 : r20, rb = row == 0 ? r01 : row == 1 ? r11 : r21, rc = row == 0 ? r02 : row == 1 ? r12 : r22;
                for (int col = 0; col < 3; col++) out[o + row * 4 + col] = ra * in[o + col] + rb * in[o + 4 + col] + rc * in[o + 8 + col];
            }
            float tx = in[o + 3] - g.cx, ty = in[o + 7] - g.cy, tz = in[o + 11] - g.cz;
            out[o + 3] = r00 * tx + r01 * ty + r02 * tz + g.cx + ox;
            out[o + 7] = r10 * tx + r11 * ty + r12 * tz + g.cy + oy;
            out[o + 11] = r20 * tx + r21 * ty + r22 * tz + g.cz + oz;
        }
    }

    /** Whether a part is the lost limb or hangs from it. */
    private static boolean inPiece(BakedBody body, int p, int limb) {
        for (int q = p; q >= 0; q = body.parent[q]) if (BodyEmitter.lostRole(body.role[q], limb)) return true;
        return false;
    }

    // ------------------------------------------------------------------------------------------------- hooks

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        CrowdFrame frame = CrowdRenderer.FRAME;
        if (frame.gore != INSTANCE) frame.gore = INSTANCE;
        GoreSetting setting = ClientGore.setting();
        frame.corpseCap = setting == GoreSetting.OFF ? 0 : setting == GoreSetting.REDUCED ? CORPSES / 4 : CORPSES;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) { INSTANCE.qN = 0; return; }
        if (Minecraft.getInstance().player != null) INSTANCE.drain(level, Minecraft.getInstance().player);
        if (!Minecraft.getInstance().isPaused()) INSTANCE.tickGibs(level);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        INSTANCE.draw(e);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        for (Gib g : INSTANCE.gibs) { g.live = false; g.body = null; }
        for (int q = 0; q < QUEUE; q++) INSTANCE.qBody[q] = null;
        INSTANCE.qN = 0;
    }
}
