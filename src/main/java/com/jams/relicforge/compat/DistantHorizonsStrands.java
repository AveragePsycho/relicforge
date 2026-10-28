package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.interstice.IntersticeClient;
import com.jams.relicforge.core.interstice.Plating;
import com.jams.relicforge.core.interstice.Room;
import com.jams.relicforge.core.interstice.StrandWeb;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderObjectFactory;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderRegister;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Interstice's far web as Distant Horizons boxes (rf597, rf598). The far web is drawn in the sky pass, behind everything,
 * and DH's far terrain is drawn after it: in the vanilla End that terrain is a few islands, but Nullscape (which the
 * pack is meant for) fills the whole view with islands up to y 300, so the web vanished behind them. With DH drawing,
 * each far Strand and knot is a run of DH's own boxes instead, in its far terrain, hidden only where an island really
 * stands in front. Boxes start at your render distance (inside it the real blocks are there) and step like the real
 * bundles do; they don't sway. Pulses still ride the old far web layer ({@link IntersticeClient}).
 *
 * <p>Ticked on the client; reached only when DH is installed, and stands down for good if its API doesn't answer.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class DistantHorizonsStrands {
    private DistantHorizonsStrands() {}

    private static Boolean present;
    private static boolean broken;
    private static volatile boolean drawing;

    /** True while DH draws the far web, so the far web layer leaves Strands and knots to it. */
    public static boolean drawing() {
        return drawing;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (present == null) present = ModList.get() != null && ModList.get().isLoaded("distanthorizons");
        if (!present || broken) return;
        try {
            drawing = Boxes.tick();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            broken = true;
            drawing = false;
            RelicForge.LOGGER.warn("Relicforge: couldn't draw the Interstice's far Strands through Distant Horizons; its far terrain may hide them", e);
        }
    }

    /** Everything that names DH's types, kept out of the outer class so it loads without DH. */
    private static final class Boxes {
        /** How far you move before the boxes nearest you are cut again, and the longest box along a Strand. */
        static final int MOVE = 24, LONGEST = 32;
        static final String NAME = RelicForge.MODID + ":interstice_strands";

        static Object register;
        /** Each Strand's (and knot's, keyed by its negative node code) group, and which boxes it holds. */
        static final Map<Long, IDhApiRenderableBoxGroup> groups = new HashMap<>();
        static final Map<Long, Long> cuts = new HashMap<>();
        static StrandWeb builtWeb;
        static double builtFront = -1;
        static int lastX = Integer.MIN_VALUE, lastZ;

        static boolean tick() throws ReflectiveOperationException {
            StrandWeb w = IntersticeClient.webHere();
            if (w == null || !enabled()) {
                clear();
                return false;
            }
            IDhApiCustomRenderRegister reg = register();
            if (reg == null) {
                clear();
                return false;
            }
            if (reg != register || w != builtWeb || IntersticeClient.platingFront() != builtFront) {
                clear();
                register = reg;
                builtWeb = w;
                builtFront = IntersticeClient.platingFront();
            }
            Minecraft mc = Minecraft.getInstance();
            Vec3 p = mc.player.position();
            int px = (int) Math.floor(p.x), pz = (int) Math.floor(p.z);
            double near = mc.options.getEffectiveRenderDistance() * 16 - 16;
            pulses(reg, near);
            if (!groups.isEmpty() && Math.abs(px - lastX) < MOVE && Math.abs(pz - lastZ) < MOVE) return true;
            lastX = px;
            lastZ = pz;
            build(reg, w, px, pz, near);
            return true;
        }

        static void build(IDhApiCustomRenderRegister reg, StrandWeb w, int px, int pz, double near) throws ReflectiveOperationException {
            IDhApiCustomRenderObjectFactory factory = (IDhApiCustomRenderObjectFactory) delayed("customRenderObjectFactory");
            if (factory == null) return;
            Map<Long, Plating.Reach> reaches = Plating.reaches(w);
            int ci = StrandWeb.cellOf(px), cj = StrandWeb.cellOf(pz);
            Map<Long, List<DhApiRenderableBox>> want = new HashMap<>();
            Map<Long, Long> wantCut = new HashMap<>();
            for (StrandWeb.Strand s : w.strandsAround(ci, cj, IntersticeClient.FAR_CELLS)) {
                Plating.Reach reach = reaches.get(s.id);
                double plated = reach == null ? 0 : Plating.fraction(reach.hop(), builtFront);
                List<DhApiRenderableBox> boxes = new ArrayList<>();
                long cut = strand(s, reach, plated, px, pz, near, boxes);
                if (!boxes.isEmpty()) {
                    want.put(s.id, boxes);
                    wantCut.put(s.id, cut);
                }
            }
            for (int i = ci - IntersticeClient.FAR_CELLS; i <= ci + IntersticeClient.FAR_CELLS; i++) {
                for (int j = cj - IntersticeClient.FAR_CELLS; j <= cj + IntersticeClient.FAR_CELLS; j++) {
                    StrandWeb.Node node = w.node(i, j);
                    if (node.knot()) continue;
                    List<StrandWeb.Strand> tied = w.at(i, j);
                    if (tied.isEmpty() || Math.hypot(node.x() - px, node.z() - pz) < near) continue;
                    double r = StrandWeb.knotRadius(5) + 0.5;
                    long key = -1 - ((long) i << 32 ^ (j & 0xFFFFFFFFL));
                    want.put(key, List.of(box(node.x() - r + 0.5, node.y() - r + 0.5, node.z() - r + 0.5,
                            node.x() + r + 0.5, node.y() + r + 0.5, node.z() + r + 0.5, tied.get(0).room.binding)));
                    wantCut.put(key, 0L);
                }
            }
            // Drop what's gone or cut differently, then add what's new; groups that didn't change stay as they were.
            for (var it = groups.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                Long cut = wantCut.get(e.getKey());
                if (cut != null && cut.equals(cuts.get(e.getKey()))) {
                    want.remove(e.getKey());
                    continue;
                }
                reg.remove(e.getValue().getId());
                cuts.remove(e.getKey());
                it.remove();
            }
            for (var e : want.entrySet()) {
                IDhApiRenderableBoxGroup g = factory.createAbsolutePositionedGroup(NAME, e.getValue());
                // Lit as the real Strands are (they give no light; the End has no sky light), so they sit with the islands.
                g.setBlockLight(0);
                g.setSkyLight(0);
                g.setSsaoEnabled(false);
                reg.add(g);
                groups.put(e.getKey(), g);
                cuts.put(e.getKey(), wantCut.get(e.getKey()));
            }
        }

        /**
         * One Strand's boxes past {@code near} of you, stepped along its long axis as its blocks are; returns a code for
         * which stretch was cut (so an unchanged Strand isn't rebuilt).
         */
        static long strand(StrandWeb.Strand s, Plating.Reach reach, double plated, int px, int pz, double near, List<DhApiRenderableBox> out) {
            int from = s.uFrom(), to = s.uTo();
            double[] a = s.point(0), b = s.point(1);
            // A diagonal Strand steps short, so its boxes still join corner to corner.
            double slope = Math.abs(s.alongZ ? b[0] - a[0] : b[2] - a[2]) / Math.max(1, to - from);
            int step = (int) Math.max(4, Math.min(LONGEST, Math.floor(s.width / Math.max(slope, 1e-3))));
            int lo = s.lo(), hi = s.hi();
            long cut = 17;
            for (int u = from; u <= to; u += step) {
                int end = Math.min(to + 1, u + step);
                double f = s.along((u + end) / 2.0);
                double[] m = s.point(f);
                boolean shown = Math.hypot(m[0] - px, m[2] - pz) >= near && !StrandWeb.cleared((int) m[0], (int) m[2]);
                cut = cut * 31 + (shown ? 1 : 0);
                if (!shown) continue;
                double fa = s.along(u), fb = s.along(end);
                double[] pa = s.point(fa), pb = s.point(fb);
                double vMin = Math.floor(Math.min(s.alongZ ? pa[0] : pa[2], s.alongZ ? pb[0] : pb[2]) + 0.5) - lo;
                double vMax = Math.floor(Math.max(s.alongZ ? pa[0] : pa[2], s.alongZ ? pb[0] : pb[2]) + 0.5) + hi + 1;
                double y0 = Math.floor(m[1] + 0.5) - lo, y1 = Math.floor(m[1] + 0.5) + hi + 1;
                double from0 = reach == null || reach.fromLow() ? f : 1 - f;
                int rgb = from0 < plated ? Room.ANNEX.binding : s.room.fibre;
                out.add(s.alongZ ? box(vMin, y0, u, vMax, y1, end, rgb) : box(u, y0, vMin, end, y1, vMax, rgb));
            }
            return cut;
        }

        /** Each running pulse's box (one, moved along its Strand every frame). */
        static final Map<IntersticeClient.Pulse, IDhApiRenderableBoxGroup> pulses = new HashMap<>();

        /**
         * Traffic pulses as a box each riding its Strand's boxes, a little proud of them: lit ones glow (DH's illuminated
         * material, which Complementary makes emissive), dark ones are near-black. Hidden inside your render distance.
         */
        static void pulses(IDhApiCustomRenderRegister reg, double near) throws ReflectiveOperationException {
            List<IntersticeClient.Pulse> now = IntersticeClient.pulsesNow();
            for (var it = pulses.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (now.contains(e.getKey())) continue;
                reg.remove(e.getValue().getId());
                it.remove();
            }
            IDhApiCustomRenderObjectFactory factory = null;
            for (IntersticeClient.Pulse pulse : now) {
                if (pulses.containsKey(pulse)) continue;
                if (factory == null) factory = (IDhApiCustomRenderObjectFactory) delayed("customRenderObjectFactory");
                if (factory == null) return;
                StrandWeb.Strand s = pulse.strand();
                double half = IntersticeClient.PULSE_LEN * 6, r = s.width / 2.0 + 0.6; // as long as the far web layer drew it
                DhApiRenderableBox b = new DhApiRenderableBox(s.alongZ ? new DhApiVec3d(-r, -r, -half) : new DhApiVec3d(-half, -r, -r),
                        s.alongZ ? new DhApiVec3d(r, r, half) : new DhApiVec3d(half, r, r), colour(pulse.rgb()),
                        pulse.dark() ? EDhApiBlockMaterial.UNKNOWN : EDhApiBlockMaterial.ILLUMINATED);
                IDhApiRenderableBoxGroup g = factory.createRelativePositionedGroup(NAME, new DhApiVec3d(0, -1000, 0), List.of(b));
                g.setBlockLight(pulse.dark() ? 0 : 15);
                g.setSkyLight(0);
                g.setSsaoEnabled(false);
                g.setActive(false);
                g.setPreRenderFunc(param -> follow(g, pulse, near));
                reg.add(g);
                pulses.put(pulse, g);
            }
        }

        /** Puts a pulse's box where its pulse is this frame, or hides it (done, or near enough for the real blocks). */
        static void follow(IDhApiRenderableBoxGroup g, IntersticeClient.Pulse pulse, double near) {
            Minecraft mc = Minecraft.getInstance();
            double f = pulse.at(IntersticeClient.seconds(mc.getFrameTime()));
            if (f < 0 || f > 1 || mc.player == null) {
                g.setActive(false);
                return;
            }
            StrandWeb.Strand s = pulse.strand();
            double[] m = s.point(f);
            // Centred on the bundle the way its boxes stand: whole blocks, lo below the middle's block and hi above.
            double y = Math.floor(m[1] + 0.5) - s.lo() + s.width / 2.0;
            double x = s.alongZ ? Math.floor(m[0] + 0.5) - s.lo() + s.width / 2.0 : m[0];
            double z = s.alongZ ? m[2] : Math.floor(m[2] + 0.5) - s.lo() + s.width / 2.0;
            g.setActive(Math.hypot(x - mc.player.getX(), z - mc.player.getZ()) >= near);
            g.setOriginBlockPos(new DhApiVec3d(x, y, z));
        }

        static Color colour(int rgb) {
            return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255);
        }

        static DhApiRenderableBox box(double x0, double y0, double z0, double x1, double y1, double z1, int rgb) {
            return new DhApiRenderableBox(new DhApiVec3d(x0, y0, z0), new DhApiVec3d(x1, y1, z1),
                    colour(rgb), EDhApiBlockMaterial.UNKNOWN);
        }

        static void clear() {
            if (register instanceof IDhApiCustomRenderRegister reg) {
                for (IDhApiRenderableBoxGroup g : groups.values()) reg.remove(g.getId());
                for (IDhApiRenderableBoxGroup g : pulses.values()) reg.remove(g.getId());
            }
            groups.clear();
            pulses.clear();
            cuts.clear();
            register = null;
            builtWeb = null;
            lastX = Integer.MIN_VALUE;
        }

        /** The render register of the level you're in, or null while DH has no level loaded. */
        static IDhApiCustomRenderRegister register() throws ReflectiveOperationException {
            Object world = delayed("worldProxy");
            if (world == null || !(Boolean) world.getClass().getMethod("worldLoaded").invoke(world)) return null;
            try {
                Object level = world.getClass().getMethod("getSinglePlayerLevel").invoke(world);
                return level instanceof IDhApiLevelWrapper l ? l.getRenderRegister() : null;
            } catch (java.lang.reflect.InvocationTargetException | IllegalStateException e) {
                return null; // between levels: DH says no world loaded
            }
        }

        /** DH drawing at all, and its generic objects (the boxes) on. */
        static boolean enabled() throws ReflectiveOperationException {
            Object configs = delayed("configs");
            if (configs == null) return false;
            Object graphics = call(configs, "graphics");
            return Boolean.TRUE.equals(call(call(graphics, "renderingEnabled"), "getValue"))
                    && Boolean.TRUE.equals(call(call(call(graphics, "genericRendering"), "renderingEnabled"), "getValue"));
        }

        static Object delayed(String field) throws ReflectiveOperationException {
            return Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed").getField(field).get(null);
        }

        static Object call(Object on, String name) throws ReflectiveOperationException {
            java.lang.reflect.Method m = on.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(on);
        }
    }
}
