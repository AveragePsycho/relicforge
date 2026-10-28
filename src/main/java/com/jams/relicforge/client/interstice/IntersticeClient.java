package com.jams.relicforge.client.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.client.ShaderPacks;
import com.jams.relicforge.client.sky.SkyShaders;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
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
 *   <li>the thrum: a low loop from the nearest bundle;</li>
 *   <li>traffic (step 5): each trip anyone makes between the rooms runs as a pulse along one of that room's Strands,
 *       bright for a trip taken, dark for a Facsimile's drag. The server says only the room; the Strand is picked here.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class IntersticeClient {
    private IntersticeClient() {}

    private static volatile StrandWeb web;

    /** Far web: how many cells round you it reaches, how long a drawn piece is, how far its sway swings at most. */
    public static final int FAR_CELLS = 3;
    static final int PIECE = 48;
    static final double FAR_SWAY = 6, FAR_FADE = 3500;
    /** Sway: full roll this far from an anchor, and at most this much. */
    static final double SWAY_FULL = 250, SWAY_DEG = 1.5;
    /** Ripples: how near a bundle must be, the gap between bands, their speed (blocks/s) and thickness. */
    static final int RIPPLE_REACH = 64, RIPPLE_GAP = 96;
    static final double RIPPLE_SPEED = 7, RIPPLE_LEN = 1.6;
    /** The thrum's reach. */
    static final double THRUM_REACH = 40;

    /** Traffic: how fast a pulse runs (blocks/s), the shortest and longest it takes, its length, and the most at once. */
    static final double PULSE_SPEED = 110, PULSE_MIN = 5, PULSE_MAX = 16;
    public static final double PULSE_LEN = 4;
    static final int PULSES = 24;

    /** How far the Blight's plating has crept along the web (step 6): plated stretches of the far web draw in the Annex's colours. */
    private static volatile double front;

    public static void receive(long webSeed, boolean on, double plating) {
        web = on ? StrandWeb.ofWebSeed(webSeed) : null;
        front = plating;
        PULSES_NOW.clear();
    }

    // ---- traffic -------------------------------------------------------------------------------------------------

    /** A pulse running along {@code strand} from one knot to the other, from {@code start} (seconds) for {@code span}. */
    public record Pulse(StrandWeb.Strand strand, double start, double span, boolean back, boolean dark) {
        /** How far along (0..1 from the low-u knot), or a value outside it once it's done. */
        public double at(double t) {
            double f = (t - start) / span;
            return back ? 1 - f : f;
        }

        public boolean done(double t) {
            return t - start > span;
        }

        public int rgb() {
            return dark ? 0x050308 : strand.room.glow;
        }
    }

    private static final List<Pulse> PULSES_NOW = new ArrayList<>();

    /** A trip into or out of {@code room}: a pulse on one of its Strands round you, if it has one in sight. */
    public static void pulse(Room room, boolean dark, long salt, boolean thrash) {
        // The Annex's road is plated end to end: its traffic always runs dark.
        if (room == Room.ANNEX) dark = true;
        StrandWeb w = here();
        if (w == null) return;
        Vec3 c = Minecraft.getInstance().player.position();
        List<StrandWeb.Strand> mine = new ArrayList<>();
        for (StrandWeb.Strand s : w.strandsAround(StrandWeb.cellOf((int) c.x), StrandWeb.cellOf((int) c.z), FAR_CELLS)) {
            if (s.room == room) mine.add(s);
        }
        if (mine.isEmpty()) return;
        RandomSource rng = RandomSource.create(salt);
        StrandWeb.Strand s = mine.get(rng.nextInt(mine.size()));
        double span = Math.max(PULSE_MIN, Math.min(PULSE_MAX, s.length() / PULSE_SPEED));
        if (PULSES_NOW.size() >= PULSES) PULSES_NOW.remove(0);
        // The Peel's run backwards: from the room's end in towards the web. A thrashing Strand sways hard a while.
        boolean back = thrash ? s.alongZ ? s.a.z() <= s.b.z() : s.a.x() <= s.b.x() : rng.nextBoolean();
        PULSES_NOW.add(new Pulse(s, seconds(0), span, back, dark));
        if (thrash) thrashUntil = seconds(0) + THRASH_SECONDS;
        // Design 5.6: a whoosh as it passes, if it runs near you; the thrum swells with it.
        whoosh(s);
    }

    /** How long a Peel pulse sets the overworld's Strands thrashing, and how much harder they sway. */
    static final double THRASH_SECONDS = 6, THRASH_SWAY = 5;
    private static double thrashUntil = -1;

    /** When the last pulse near you started (seconds), for the thrum's swell. */
    private static double swellAt = -100;

    private static void whoosh(StrandWeb.Strand s) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 at = mc.player.position();
        double best = Double.MAX_VALUE;
        double[] near = null;
        for (int k = 0; k <= 8; k++) {
            double[] q = s.point(k / 8.0);
            double d = (q[0] - at.x) * (q[0] - at.x) + (q[2] - at.z) * (q[2] - at.z);
            if (d < best) {
                best = d;
                near = q;
            }
        }
        if (near == null || best > THRUM_REACH * THRUM_REACH * 4) return;
        swellAt = seconds(0);
        float vol = (float) (ClientConfig.intersticeHum() * 0.8 * Math.max(0.15, 1 - Math.sqrt(best) / (THRUM_REACH * 2)));
        if (vol > 0.01f) mc.getSoundManager().play(new net.minecraft.client.resources.sounds.SimpleSoundInstance(IntersticeRegistry.PULSE.get(),
                SoundSource.AMBIENT, vol, 0.85f + mc.level.random.nextFloat() * 0.3f, RandomSource.create(), near[0], near[1], near[2]));
    }

    /** A point {@code f} of the way along {@code s}, swayed as the far web sways it. */
    private static double[] swayed(StrandWeb.Strand s, double f, double t) {
        double[] p = s.point(f);
        // The sway: nothing at the knots, most at the middle; slow, each Strand out of step with the next.
        boolean thrash = s.room == Room.OVERWORLD && t < thrashUntil;
        double amp = FAR_SWAY * Math.sin(Math.PI * f) * (thrash ? THRASH_SWAY : 1), ph = t * (thrash ? 1.6 : 0.35) + (s.id & 1023) * 0.37 + f * 2.2;
        double side = amp * Math.sin(ph), up = amp * 0.6 * Math.sin(ph * 0.71 + 1.3);
        if (s.alongZ) p[0] += side;
        else p[2] += side;
        p[1] += up;
        return p;
    }

    /** The web while you're in the End (null elsewhere), for the far web's Distant Horizons boxes. */
    public static StrandWeb webHere() {
        return here();
    }

    /** How far the Blight's plating has crept along the web (see {@link #receive}). */
    public static double platingFront() {
        return front;
    }

    private static StrandWeb here() {
        Minecraft mc = Minecraft.getInstance();
        StrandWeb w = web;
        if (w == null || mc.level == null || mc.player == null || mc.level.dimension() != Level.END) return null;
        return w;
    }

    /** The pulses running now (a copy), for the far web's Distant Horizons boxes. */
    public static List<Pulse> pulsesNow() {
        return new ArrayList<>(PULSES_NOW);
    }

    public static double seconds(float partial) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : (mc.level.getGameTime() + partial) / 20.0;
    }

    // ---- the far web ---------------------------------------------------------------------------------------------

    private record Piece(double ax, double ay, double az, double bx, double by, double bz, double half, int rgb, double dist) {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        // Under a shader pack (Complementary is the pack's own) the sky pass is the pack's: it redraws our bands as its
        // sky and throws their colours away, so the far web goes over its finished picture instead, where nothing else
        // was drawn (rf598, as the Annex's sky does).
        boolean overlay = ShaderPacks.inUse() && SkyShaders.canOverlay();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY && !overlay) {
            far(event.getCamera(), event.getPoseStack(), event.getPartialTick(), false);
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && overlay && here() != null) {
            SkyShaders.overlay(event, (stack, camera, partial) -> far(camera, stack, partial, true));
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            ripples(event);
        }
    }

    private static void far(Camera cam, PoseStack stack, float partial, boolean overlay) {
        StrandWeb w = here();
        if (w == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 c = cam.getPosition();
        double near = mc.options.getEffectiveRenderDistance() * 16 - 24;
        double far = Math.max(near + 32, mc.gameRenderer.getDepthFar() * 0.9);
        double t = seconds(partial);
        List<Piece> pieces = new ArrayList<>();
        // With Distant Horizons the far web is real boxes in its far terrain (DistantHorizonsStrands), pulses too: drawn
        // here behind the world, its far terrain would cover them, as Nullscape's tall islands do all round.
        boolean dh = com.jams.relicforge.compat.DistantHorizonsStrands.drawing();
        java.util.Map<Long, com.jams.relicforge.core.interstice.Plating.Reach> reaches = dh ? java.util.Map.of() : com.jams.relicforge.core.interstice.Plating.reaches(w);
        for (StrandWeb.Strand s : dh ? List.<StrandWeb.Strand>of() : w.strandsAround(StrandWeb.cellOf((int) c.x), StrandWeb.cellOf((int) c.z), FAR_CELLS)) {
            int n = Math.max(2, (int) Math.ceil(s.length() / PIECE));
            com.jams.relicforge.core.interstice.Plating.Reach reach = reaches.get(s.id);
            double plated = reach == null ? 0 : com.jams.relicforge.core.interstice.Plating.fraction(reach.hop(), front);
            double[] prev = null;
            for (int k = 0; k <= n; k++) {
                double f = k / (double) n;
                double[] p = swayed(s, f, t);
                if (prev != null) {
                    double mx = (prev[0] + p[0]) / 2 - c.x, my = (prev[1] + p[1]) / 2 - c.y, mz = (prev[2] + p[2]) / 2 - c.z;
                    double d = Math.sqrt(mx * mx + my * my + mz * mz);
                    // Plated from its end nearer the Annex's road: those pieces in the Annex's own ribbed grey.
                    double fm = (k - 0.5) / n, from = reach == null || reach.fromLow() ? fm : 1 - fm;
                    int rgb = from < plated ? Room.ANNEX.binding : s.room.fibre;
                    if (d > near) pieces.add(new Piece(prev[0], prev[1], prev[2], p[0], p[1], p[2], s.width / 2.0, rgb, d));
                }
                prev = p;
            }
        }
        for (int i = -FAR_CELLS; !dh && i <= FAR_CELLS; i++) {
            for (int j = -FAR_CELLS; j <= FAR_CELLS; j++) {
                StrandWeb.Node node = w.node(StrandWeb.cellOf((int) c.x) + i, StrandWeb.cellOf((int) c.z) + j);
                if (node.knot()) continue;
                List<StrandWeb.Strand> tied = w.at(node.i(), node.j());
                if (tied.isEmpty()) continue;
                double dx = node.x() - c.x, dy = node.y() - c.y, dz = node.z() - c.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (d > near) pieces.add(new Piece(node.x(), node.y(), node.z(), node.x(), node.y(), node.z(), StrandWeb.knotRadius(5) + 0.5, tied.get(0).room.binding, d));
            }
        }
        // Pulses out past the real blocks: a short lit (or dark) piece riding the far band, drawn over it.
        PULSES_NOW.removeIf(p -> p.done(t));
        for (Pulse p : dh ? List.<Pulse>of() : PULSES_NOW) {
            double f = p.at(t), df = PULSE_LEN * 6 / p.strand.length();
            if (f < 0 || f > 1) continue;
            double[] a = swayed(p.strand, Math.max(0, f - df), t), b = swayed(p.strand, Math.min(1, f + df), t);
            double mx = (a[0] + b[0]) / 2 - c.x, my = (a[1] + b[1]) / 2 - c.y, mz = (a[2] + b[2]) / 2 - c.z;
            double d = Math.sqrt(mx * mx + my * my + mz * mz);
            if (d > near) pieces.add(new Piece(a[0], a[1], a[2], b[0], b[1], b[2], p.strand.width * 0.7, p.rgb() | PULSE_BIT, d - 2));
        }
        if (pieces.isEmpty()) return;
        pieces.sort((a, b) -> Double.compare(b.dist, a.dist));
        Matrix4f pose = stack.last().pose();
        if (overlay) {
            RenderSystem.setShader(SkyShaders::color);
            RenderSystem.depthMask(false);
            SkyShaders.depthOff();
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            pieces(b, pose, c, pieces, near, far);
            BufferUploader.drawWithShader(b.end());
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            return;
        }
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.SKY_WASH;
        pieces(buffers.getBuffer(type), pose, c, pieces, near, far);
        buffers.endBatch(type);
    }

    private static void pieces(VertexConsumer vc, Matrix4f pose, Vec3 c, List<Piece> pieces, double near, double far) {
        for (Piece p : pieces) {
            double fade = Math.max(0, 1 - (p.dist - near) / FAR_FADE);
            if (fade <= 0.02) continue;
            boolean pulse = (p.rgb & PULSE_BIT) != 0;
            float a = (float) ((pulse ? 0.95 : 0.85) * (pulse ? Math.sqrt(fade) : fade));
            int rgb = pulse ? p.rgb & 0xFFFFFF : darken(p.rgb, 0.35 + 0.4 * fade);
            if (p.ax == p.bx && p.ay == p.by && p.az == p.bz) knot(vc, pose, c, p, far, rgb, a);
            else band(vc, pose, c, p, far, rgb, a);
        }
    }

    /** Marks a far piece as a pulse's (drawn at full colour, not dimmed with the distance). */
    private static final int PULSE_BIT = 1 << 24;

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
        if (w == null) return;
        pulsesNear(event);
        double dial = ClientConfig.intersticeRipples();
        if (dial <= 0) return;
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
                ring(vc, pose, c, s.alongZ, u, u + RIPPLE_LEN, v0, v1, y0, y1, s.room.glow, a);
            }
        }
        buffers.endBatch(type);
    }

    /** Pulses within your render distance: a ring round the real bundle, sliding along it. */
    private static void pulsesNear(RenderLevelStageEvent event) {
        if (PULSES_NOW.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 c = event.getCamera().getPosition();
        double t = seconds(event.getPartialTick()), reach = mc.options.getEffectiveRenderDistance() * 16;
        MultiBufferSource.BufferSource buffers = ShaderPacks.levelBuffers();
        RenderType type = RelicRenderTypes.HOLD_WINDOW;
        VertexConsumer vc = null;
        Matrix4f pose = event.getPoseStack().last().pose();
        for (Pulse p : PULSES_NOW) {
            double f = p.at(t);
            if (f < 0 || f > 1) continue;
            StrandWeb.Strand s = p.strand;
            double u = s.u(f);
            if (u < s.uFrom() || u > s.uTo()) continue;
            int[] cr = s.corner((int) Math.floor(u));
            double mid = cr[0] + s.width / 2.0, y = cr[1] + s.width / 2.0;
            double dx = (s.alongZ ? mid : u) - c.x, dy = y - c.y, dz = (s.alongZ ? u : mid) - c.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > reach) continue;
            if (vc == null) vc = buffers.getBuffer(type);
            double v0 = cr[0] - 0.12, v1 = cr[0] + s.width + 0.12, y0 = cr[1] - 0.12, y1 = cr[1] + s.width + 0.12;
            // A bright core and a fainter fore and aft, so it reads as a lump running down the line.
            float a = p.dark ? 0.9f : 0.8f;
            ring(vc, pose, c, s.alongZ, u - PULSE_LEN / 2, u + PULSE_LEN / 2, v0, v1, y0, y1, p.rgb(), a);
            ring(vc, pose, c, s.alongZ, u - PULSE_LEN * 1.5, u - PULSE_LEN / 2, v0 + 0.06, v1 - 0.06, y0 + 0.06, y1 - 0.06, p.rgb(), a * 0.4f);
            ring(vc, pose, c, s.alongZ, u + PULSE_LEN / 2, u + PULSE_LEN * 1.5, v0 + 0.06, v1 - 0.06, y0 + 0.06, y1 - 0.06, p.rgb(), a * 0.4f);
        }
        if (vc != null) buffers.endBatch(type);
    }

    /** The four sides of a band round the bundle, from u0 to u1 along it. */
    private static void ring(VertexConsumer vc, Matrix4f pose, Vec3 c, boolean alongZ, double u0, double u1, double v0, double v1,
                             double y0, double y1, int rgb, float a) {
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
            // Design 5.6: it swells for a few seconds when a pulse runs by; the client's intersticeHum turns it down.
            double swell = Math.max(0, 1 - (seconds(0) - swellAt) / 4.0);
            float want = (float) (ClientConfig.intersticeHum() * (0.55 + 0.35 * swell) * Math.max(0, 1 - d / THRUM_REACH));
            volume += (want - volume) * 0.1f;
            pitch = 0.9f + 0.05f * (float) Math.sin(mc.level.getGameTime() / 90.0);
        }
    }
}
