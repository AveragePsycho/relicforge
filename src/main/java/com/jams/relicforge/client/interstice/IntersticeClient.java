package com.jams.relicforge.client.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * The Interstice on the client (Nether/End expansion 4.1). The Strands near you are real blocks and stand still (they
 * keep no state); what moves is drawn here, from the same layout the server laid (it sends the web's seed on arrival):
 *
 * <ul>
 *   <li>the far web: the Strands past your render distance, drawn behind the world as long swaying bands that fade into
 *       the dark, so the web reads all the way out;</li>
 *   <li>the sway: standing out on a Strand, far from a knot or its Seam, the view rolls slowly with it;</li>
 *   <li>ripples: faint bands of the room's light running along nearby bundles (a client dial, faint by default);</li>
 *   <li>the thrum: a low loop from the nearest bundle.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class IntersticeClient {
    private IntersticeClient() {}

    private static volatile StrandWeb web;

    /** Far web: how many cells round you it reaches, how long a drawn piece is, how far its sway swings at most. */
    static final int FAR_CELLS = 3, PIECE = 48;
    static final double FAR_SWAY = 6, FAR_FADE = 3500;
    /** Sway: full roll this far from an anchor, and at most this much. */
    static final double SWAY_FULL = 250, SWAY_DEG = 1.5;
    /** Ripples: how near a bundle must be, the gap between bands, their speed (blocks/s) and thickness. */
    static final int RIPPLE_REACH = 64, RIPPLE_GAP = 96;
    static final double RIPPLE_SPEED = 7, RIPPLE_LEN = 1.6;
    /** The thrum's reach. */
    static final double THRUM_REACH = 40;

    public static void receive(long webSeed, boolean on) {
        web = on ? StrandWeb.ofWebSeed(webSeed) : null;
    }

    private static StrandWeb here() {
        Minecraft mc = Minecraft.getInstance();
        StrandWeb w = web;
        if (w == null || mc.level == null || mc.player == null || mc.level.dimension() != Level.END) return null;
        return w;
    }

    private static double seconds(float partial) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : (mc.level.getGameTime() + partial) / 20.0;
    }

    // ---- the far web ---------------------------------------------------------------------------------------------

    private record Piece(double ax, double ay, double az, double bx, double by, double bz, double half, int rgb, double dist) {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) far(event);
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) ripples(event);
    }

    private static void far(RenderLevelStageEvent event) {
        StrandWeb w = here();
        if (w == null) return;
        Minecraft mc = Minecraft.getInstance();
        Camera cam = event.getCamera();
        Vec3 c = cam.getPosition();
        double near = mc.options.getEffectiveRenderDistance() * 16 - 24;
        double far = Math.max(near + 32, mc.gameRenderer.getDepthFar() * 0.9);
        double t = seconds(event.getPartialTick());
        List<Piece> pieces = new ArrayList<>();
        for (StrandWeb.Strand s : w.strandsAround(StrandWeb.cellOf((int) c.x), StrandWeb.cellOf((int) c.z), FAR_CELLS)) {
            int n = Math.max(2, (int) Math.ceil(s.length() / PIECE));
            double[] prev = null;
            for (int k = 0; k <= n; k++) {
                double f = k / (double) n;
                double[] p = s.point(f);
                // The sway: nothing at the knots, most at the middle; slow, each Strand out of step with the next.
                double amp = FAR_SWAY * Math.sin(Math.PI * f), ph = t * 0.35 + (s.id & 1023) * 0.37 + f * 2.2;
                double side = amp * Math.sin(ph), up = amp * 0.6 * Math.sin(ph * 0.71 + 1.3);
                if (s.alongZ) p[0] += side;
                else p[2] += side;
                p[1] += up;
                if (prev != null) {
                    double mx = (prev[0] + p[0]) / 2 - c.x, my = (prev[1] + p[1]) / 2 - c.y, mz = (prev[2] + p[2]) / 2 - c.z;
                    double d = Math.sqrt(mx * mx + my * my + mz * mz);
                    if (d > near) pieces.add(new Piece(prev[0], prev[1], prev[2], p[0], p[1], p[2], s.width / 2.0, s.room.fibre, d));
                }
                prev = p;
            }
        }
        for (int i = -FAR_CELLS; i <= FAR_CELLS; i++) {
            for (int j = -FAR_CELLS; j <= FAR_CELLS; j++) {
                StrandWeb.Node node = w.node(StrandWeb.cellOf((int) c.x) + i, StrandWeb.cellOf((int) c.z) + j);
                if (node.knot()) continue;
                List<StrandWeb.Strand> tied = w.at(node.i(), node.j());
                if (tied.isEmpty()) continue;
                double dx = node.x() - c.x, dy = node.y() - c.y, dz = node.z() - c.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > near) pieces.add(new Piece(node.x(), node.y(), node.z(), node.x(), node.y(), node.z(), StrandWeb.knotRadius(5) + 0.5, tied.get(0).room.binding, d));
            }
        }
        if (pieces.isEmpty()) return;
        pieces.sort((a, b) -> Double.compare(b.dist, a.dist));
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.SKY_WASH;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        for (Piece p : pieces) {
            double fade = Math.max(0, 1 - (p.dist - near) / FAR_FADE);
            if (fade <= 0.02) continue;
            float a = (float) (0.85 * fade);
            int rgb = darken(p.rgb, 0.35 + 0.4 * fade);
            if (p.ax == p.bx && p.ay == p.by && p.az == p.bz) knot(vc, pose, c, p, far, rgb, a);
            else band(vc, pose, c, p, far, rgb, a);
        }
        buffers.endBatch(type);
    }

    /** A band facing the camera from a to b, its half width {@code half}. */
    private static void band(VertexConsumer vc, Matrix4f pose, Vec3 c, Piece p, double far, int rgb, float a) {
        double ax = p.ax - c.x, ay = p.ay - c.y, az = p.az - c.z, bx = p.bx - c.x, by = p.by - c.y, bz = p.bz - c.z;
        double tx = bx - ax, ty = by - ay, tz = bz - az;
        double mx = (ax + bx) / 2, my = (ay + by) / 2, mz = (az + bz) / 2;
        // side = along x toward-camera, unit, times half
        double sx = ty * mz - tz * my, sy = tz * mx - tx * mz, sz = tx * my - ty * mx;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-6) return;
        // Keep a far band at least a little wide on screen, so the web doesn't break into dashes.
        double half = Math.max(p.half, p.dist * 0.0018);
        sx *= half / sl;
        sy *= half / sl;
        sz *= half / sl;
        vertex(vc, pose, ax - sx, ay - sy, az - sz, far, rgb, a);
        vertex(vc, pose, ax + sx, ay + sy, az + sz, far, rgb, a);
        vertex(vc, pose, bx + sx, by + sy, bz + sz, far, rgb, a);
        vertex(vc, pose, bx - sx, by - sy, bz - sz, far, rgb, a);
    }

    /** A knot: a square facing the camera, square to the world's up. */
    private static void knot(VertexConsumer vc, Matrix4f pose, Vec3 c, Piece p, double far, int rgb, float a) {
        double x = p.ax - c.x, y = p.ay - c.y, z = p.az - c.z, h = Math.sqrt(x * x + z * z);
        if (h < 1e-6) return;
        double r = Math.max(p.half, p.dist * 0.003), rx = -z / h * r, rz = x / h * r;
        vertex(vc, pose, x - rx, y - r, z - rz, far, rgb, a);
        vertex(vc, pose, x + rx, y - r, z + rz, far, rgb, a);
        vertex(vc, pose, x + rx, y + r, z + rz, far, rgb, a);
        vertex(vc, pose, x - rx, y + r, z - rz, far, rgb, a);
    }

    /** A camera-relative vertex, pulled in along its line of sight to inside the far plane (it lands on the same pixel). */
    private static void vertex(VertexConsumer vc, Matrix4f pose, double x, double y, double z, double far, int rgb, float a) {
        double d = Math.sqrt(x * x + y * y + z * z);
        if (d > far) {
            double k = far / d;
            x *= k;
            y *= k;
            z *= k;
        }
        vc.vertex(pose, (float) x, (float) y, (float) z).color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, a).endVertex();
    }

    static int darken(int rgb, double k) {
        int r = (int) ((rgb >> 16 & 255) * k), g = (int) ((rgb >> 8 & 255) * k), b = (int) ((rgb & 255) * k);
        return r << 16 | g << 8 | b;
    }

    // ---- ripples -------------------------------------------------------------------------------------------------

    private static void ripples(RenderLevelStageEvent event) {
        StrandWeb w = here();
        double dial = ClientConfig.intersticeRipples();
        if (w == null || dial <= 0) return;
        Vec3 c = event.getCamera().getPosition();
        int px = (int) Math.floor(c.x), pz = (int) Math.floor(c.z);
        List<StrandWeb.Strand> near = w.strandsIn(px - RIPPLE_REACH, pz - RIPPLE_REACH, px + RIPPLE_REACH, pz + RIPPLE_REACH, 0);
        if (near.isEmpty()) return;
        double t = seconds(event.getPartialTick());
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.HOLD_WINDOW;
        VertexConsumer vc = buffers.getBuffer(type);
        Matrix4f pose = event.getPoseStack().last().pose();
        for (StrandWeb.Strand s : near) {
            int pu = s.alongZ ? pz : px;
            int ua = Math.max(s.uFrom(), pu - RIPPLE_REACH), ub = Math.min(s.uTo(), pu + RIPPLE_REACH);
            if (ua > ub) continue;
            // Bands run from the low-u knot outward, out of step from Strand to Strand.
            double off = (t * RIPPLE_SPEED + (s.id & 255) * 3.1) % RIPPLE_GAP;
            for (double u = Math.floor((ua - off) / RIPPLE_GAP) * RIPPLE_GAP + off; u <= ub; u += RIPPLE_GAP) {
                if (u < ua) continue;
                int[] cr = s.corner((int) Math.floor(u));
                double v0 = cr[0] - 0.08, v1 = cr[0] + s.width + 0.08, y0 = cr[1] - 0.08, y1 = cr[1] + s.width + 0.08;
                double du = Math.abs(u - pu);
                float a = (float) (dial * 0.45 * Math.max(0, 1 - du / RIPPLE_REACH));
                if (a <= 0.01) continue;
                ring(vc, pose, c, s.alongZ, u, u + RIPPLE_LEN, v0, v1, y0, y1, s.room, a);
            }
        }
        buffers.endBatch(type);
    }

    /** The four sides of a band round the bundle, from u0 to u1 along it. */
    private static void ring(VertexConsumer vc, Matrix4f pose, Vec3 c, boolean alongZ, double u0, double u1, double v0, double v1,
                             double y0, double y1, Room room, float a) {
        int rgb = room.glow;
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        double[][] sides = {{v0, y0, v1, y0}, {v1, y0, v1, y1}, {v1, y1, v0, y1}, {v0, y1, v0, y0}};
        for (double[] sd : sides) {
            put(vc, pose, c, alongZ, u0, sd[0], sd[1], r, g, b, a);
            put(vc, pose, c, alongZ, u1, sd[0], sd[1], r, g, b, a);
            put(vc, pose, c, alongZ, u1, sd[2], sd[3], r, g, b, a);
            put(vc, pose, c, alongZ, u0, sd[2], sd[3], r, g, b, a);
        }
    }

    private static void put(VertexConsumer vc, Matrix4f pose, Vec3 c, boolean alongZ, double u, double v, double y,
                            float r, float g, float b, float a) {
        double x = alongZ ? v : u, z = alongZ ? u : v;
        vc.vertex(pose, (float) (x - c.x), (float) (y - c.y), (float) (z - c.z)).color(r, g, b, a).endVertex();
    }

    // ---- the sway ------------------------------------------------------------------------------------------------

    private static StrandWeb.Strand standingOn;
    private static double swayTarget, sway;

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (sway < 1e-3) return;
        double t = seconds((float) event.getPartialTick());
        event.setRoll((float) (event.getRoll() + sway * SWAY_DEG * Math.sin(t * 0.55)));
        event.setPitch((float) (event.getPitch() + sway * SWAY_DEG * 0.25 * Math.sin(t * 0.37 + 0.8)));
    }

    // ---- per tick: what you stand on, the thrum ------------------------------------------------------------------

    private static Thrum thrum;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        StrandWeb w = here();
        if (w == null || mc.isPaused()) {
            if (w == null) {
                standingOn = null;
                swayTarget = 0;
                sway = 0;
            }
            return;
        }
        Player p = mc.player;
        if (mc.level.getGameTime() % 5 == 0) {
            int x = p.getBlockX(), y = p.getBlockY() - 1, z = p.getBlockZ();
            standingOn = p.onGround() ? w.under(x, y, z) : null;
            swayTarget = standingOn == null || !ClientConfig.intersticeSway() ? 0
                    : Math.min(1, StrandWeb.fromAnchor(standingOn, x, z) / SWAY_FULL);
        }
        // Ease in and out, so stepping on or off never jolts.
        sway += (swayTarget - sway) * 0.03;
        if (thrum == null || thrum.isStopped()) {
            if (mc.level.getGameTime() % 20 == 0 && nearest(w, p.position()) != null) {
                thrum = new Thrum();
                mc.getSoundManager().play(thrum);
            }
        }
    }

    /** The nearest point on a bundle's middle within the thrum's reach, or null. */
    static Vec3 nearest(StrandWeb w, Vec3 at) {
        int r = (int) THRUM_REACH, px = (int) Math.floor(at.x), pz = (int) Math.floor(at.z);
        Vec3 best = null;
        double bestD = THRUM_REACH * THRUM_REACH;
        for (StrandWeb.Strand s : w.strandsIn(px - r, pz - r, px + r, pz + r, 0)) {
            int u = Math.max(s.uFrom(), Math.min(s.uTo(), s.alongZ ? pz : px));
            int[] cr = s.corner(u);
            double mid = cr[0] + s.width / 2.0, y = cr[1] + s.width / 2.0;
            Vec3 q = s.alongZ ? new Vec3(mid, y, u + 0.5) : new Vec3(u + 0.5, y, mid);
            double d = q.distanceToSqr(at);
            if (d < bestD) {
                bestD = d;
                best = q;
            }
        }
        return best;
    }

    /** The Strands' low hum, sitting on the nearest bundle as you move along it. */
    static final class Thrum extends AbstractTickableSoundInstance {
        Thrum() {
            super(IntersticeRegistry.THRUM.get(), SoundSource.AMBIENT, RandomSource.create());
            looping = true;
            delay = 0;
            volume = 0.01f;
            relative = false;
            attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            StrandWeb w = here();
            Vec3 q = w == null ? null : nearest(w, mc.player.position());
            if (q == null) {
                volume -= 0.02f;
                if (volume <= 0) stop();
                return;
            }
            x = q.x;
            y = q.y;
            z = q.z;
            // Fades by distance ourselves (attenuation off), so it can be heard across a span but never loud.
            double d = Math.sqrt(q.distanceToSqr(mc.player.position()));
            float want = (float) (0.55 * Math.max(0, 1 - d / THRUM_REACH));
            volume += (want - volume) * 0.1f;
            pitch = 0.9f + 0.05f * (float) Math.sin(mc.level.getGameTime() / 90.0);
        }
    }
}
