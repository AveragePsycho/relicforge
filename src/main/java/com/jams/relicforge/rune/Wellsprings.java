package com.jams.relicforge.rune;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactAwlItem;
import com.jams.relicforge.core.nav.SandTable;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Cell;
import com.jams.relicforge.core.rune.works.Ley;
import com.jams.relicforge.core.rune.works.ModuleKind;
import com.jams.relicforge.core.rune.works.Shapes;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ley Wellspring (grand works step 4, rf405; design automation/grand-runeworks-design.md 2.4): a well shaft dug down
 * through a {@link Ley ley line}, its keystone carved at the top and a Lattice Ingot framed inside it (the spindle). A
 * closed loop of conduits round it, on its own network, sets how much it draws ({@link Ley#flow}: the root of the
 * area it closes round); 4 to 8 relics framed on pillars standing on the loop tune it by their elements, in order round
 * it; the time of day and the moon swell and ebb it. What it draws goes onto the networks its shaft is on, so a short
 * line down to Cisterns banks it (a long loop loses its share to the conduits). Two on the same line within
 * {@link #SHARE_RADIUS} split it. Clashing pillars steam: more flow, but now and then a pillar's relic cracks off its
 * frame. A sneaking player with an awl in the main hand feels the nearest line (dowsing).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
final class Wellsprings {
    private Wellsprings() {}

    /** Works setting: cycles its pillars have steamed since one last cracked. */
    static final String STEAM = "ley_steam";
    /** Steaming this many cycles (three days) cracks a pillar of each clashing pair. */
    static final int STEAM_CYCLES = 3 * 24000 / WorksRules.CYCLE_TICKS;
    /** Wellsprings on the same family of line this near split its flow. */
    static final double SHARE_RADIUS = 512;
    /** How often (cycles) a Wellspring looks its loop and pillars over again. */
    static final int RESURVEY = 10;

    /** What a Wellspring found of its loop last time it looked. */
    private record Loop(long at, int area, List<ItemFrame> pillars, List<String> elements) {}

    /** A Wellspring drawing this cycle, for the others on its line. */
    private record Drawing(int family, int x, int z, long at) {}

    private static final Map<ResourceKey<Level>, Map<Long, Loop>> LOOPS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Map<Long, Drawing>> DRAWING = new HashMap<>();
    /** Each Wellspring's last flow (Mana a second), for its page. */
    private static final Map<ResourceKey<Level>, Map<Long, Double>> FLOW = new HashMap<>();

    // --- the cycle ---------------------------------------------------------------------------------------

    static void run(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        ModuleState m = n.ins.module;
        Cell tap = Shapes.wellTap(m.shape);
        Map<Long, Double> flows = FLOW.computeIfAbsent(c.level.dimension(), k -> new HashMap<>());
        flows.remove(n.id);
        if (tap == null) return;
        if (!cored(c.level, m.shape)) {
            m.status = "works.relicforge.status.well_core";
            stop(c, n);
            return;
        }
        Ley.Spot spot = spot(c.level, tap.x() + 0.5, tap.z() + 0.5);
        if (!spot.on()) {
            m.status = "works.relicforge.status.well_off_line";
            stop(c, n);
            return;
        }
        Loop loop = loop(c, n, tap);
        if (loop.area <= 0) {
            m.status = "works.relicforge.status.well_loop";
            stop(c, n);
            return;
        }
        DRAWING.computeIfAbsent(c.level.dimension(), k -> new HashMap<>()).put(n.id, new Drawing(spot.family(), tap.x(), tap.z(), c.now));
        double tuning = Ley.tuning(loop.elements, RelicContent.synergies());
        double flow = Ley.flow(spot.strength(), spot.convergence(), loop.area, tuning, Ley.rhythm(c.level.getDayTime(), c.level.getMoonPhase()))
                / sharing(c, n.id, spot.family(), tap);
        flows.put(n.id, flow);
        double before = n.ins.charge;
        n.ins.charge = Math.min(WorksRuntime.cap(n.ins), n.ins.charge + flow * WorksRules.CYCLE_TICKS / 20.0);
        if (n.ins.charge != before) WorksRuntime.syncCharge(c, n, before);
        m.status = "works.relicforge.status.well_flowing";
        steam(c, n, loop);
    }

    static void idle(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        stop(c, n);
        Map<Long, Double> flows = FLOW.get(c.level.dimension());
        if (flows != null) flows.remove(n.id);
    }

    private static void stop(WorksRuntime.Cycle c, WorksRuntime.Node n) {
        Map<Long, Drawing> d = DRAWING.get(c.level.dimension());
        if (d != null) d.remove(n.id);
    }

    /** The ley at (x, z) in {@code level}. */
    static Ley.Spot spot(ServerLevel level, double x, double z) {
        return PlenumTaps.nether(level, x, z, Ley.at(level.getSeed(), level.dimension().location().toString().hashCode(), x, z));
    }

    /** How many draw on this line near here, this one too (1 when it's alone). */
    private static int sharing(WorksRuntime.Cycle c, long id, int family, Cell tap) {
        int n = 1;
        Map<Long, Drawing> all = DRAWING.get(c.level.dimension());
        if (all == null) return n;
        for (Map.Entry<Long, Drawing> e : all.entrySet()) {
            Drawing d = e.getValue();
            if (e.getKey() == id || d.family != family || c.now - d.at > WorksRules.CYCLE_TICKS * 2L) continue;
            double dx = d.x - tap.x(), dz = d.z - tap.z();
            if (dx * dx + dz * dz <= SHARE_RADIUS * SHARE_RADIUS) n++;
        }
        return n;
    }

    /** Whether a Lattice Ingot is framed inside its shaft, on its walls. */
    static boolean cored(ServerLevel level, Shapes.Shape shape) {
        AABB box = null;
        for (Cell c : shape.space()) {
            AABB b = new AABB(WorksTerrain.pos(c));
            box = box == null ? b : box.minmax(b);
        }
        if (box == null) return false;
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, box)) {
            if (!f.getItem().is(ModItems.LATTICE_INGOT.get())) continue;
            if (shape.blocks().contains(WorksTerrain.cell(f.getPos().relative(f.getDirection().getOpposite())))) return true;
        }
        return false;
    }

    /** Its loop, looked over every {@link #RESURVEY} cycles: the biggest area one of its networks closes round its tap. */
    private static Loop loop(WorksRuntime.Cycle c, WorksRuntime.Node n, Cell tap) {
        Map<Long, Loop> loops = LOOPS.computeIfAbsent(c.level.dimension(), k -> new HashMap<>());
        Loop was = loops.get(n.id);
        if (was != null && c.now - was.at < (long) RESURVEY * WorksRules.CYCLE_TICKS) return was;
        int best = 0;
        Set<Long> cols = null;
        int y0 = 0, y1 = 0;
        for (Set<Cell.Face> net : c.nets.getOrDefault(n.ins, List.of())) {
            Set<Long> here = new HashSet<>();
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (Cell.Face f : net) {
                here.add(Ley.pack(f.cell().x(), f.cell().z()));
                lo = Math.min(lo, f.cell().y());
                hi = Math.max(hi, f.cell().y());
            }
            int area = Ley.enclosed(here, tap.x(), tap.z());
            if (area > best) {
                best = area;
                cols = here;
                y0 = lo;
                y1 = hi;
            }
        }
        List<ItemFrame> pillars = new ArrayList<>();
        List<String> elements = new ArrayList<>();
        if (cols != null) {
            int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
            for (long p : cols) {
                x0 = Math.min(x0, (int) (p >> 32)); x1 = Math.max(x1, (int) (p >> 32));
                z0 = Math.min(z0, (int) p); z1 = Math.max(z1, (int) p);
            }
            AABB box = new AABB(x0 - 1, y0 - 1, z0 - 1, x1 + 2, y1 + 6, z1 + 2);
            Set<Long> taken = new HashSet<>();
            for (ItemFrame f : c.level.getEntitiesOfClass(ItemFrame.class, box)) {
                BlockPos on = f.getPos().relative(f.getDirection().getOpposite());
                long col = Ley.pack(on.getX(), on.getZ());
                if (!cols.contains(col) || relic(f.getItem()) == null || !taken.add(col)) continue;
                pillars.add(f);
            }
            pillars.sort(Comparator.comparingDouble(f -> Math.atan2(f.getZ() - tap.z() - 0.5, f.getX() - tap.x() - 0.5)));
            for (ItemFrame f : pillars) {
                RelicGenome g = relic(f.getItem());
                elements.add(g == null || g.elements().isEmpty() ? null : g.elements().get(0));
            }
        }
        Loop loop = new Loop(c.now, best, pillars, elements);
        loops.put(n.id, loop);
        return loop;
    }

    private static RelicGenome relic(ItemStack s) {
        return s.isEmpty() ? null : RelicNbt.fromStack(s).orElse(null);
    }

    /** Clashing pillars steam; three days of it cracks one of each clashing pair off its frame. */
    private static void steam(WorksRuntime.Cycle c, WorksRuntime.Node n, Loop loop) {
        if (!Ley.steams(loop.elements, RelicContent.synergies())) {
            if (n.ins.settings.remove(STEAM) != null) c.data.setDirty();
            return;
        }
        int steamed = 0;
        try {
            steamed = Integer.parseInt(n.ins.settings.getOrDefault(STEAM, "0"));
        } catch (NumberFormatException ignored) {
        }
        if (++steamed < STEAM_CYCLES) {
            n.ins.settings.put(STEAM, Integer.toString(steamed));
            c.data.setDirty();
            if (steamed % 30 == 0 && !loop.pillars.isEmpty()) {
                ItemFrame f = loop.pillars.get(c.level.random.nextInt(loop.pillars.size()));
                c.level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, f.getX(), f.getY() + 0.3, f.getZ(), 6, 0.2, 0.3, 0.2, 0.02);
            }
            return;
        }
        n.ins.settings.remove(STEAM);
        c.data.setDirty();
        // The pillars as they stand now (the frames looked at last time may since have unloaded and come back).
        LOOPS.getOrDefault(c.level.dimension(), Map.of()).remove(n.id);
        Cell tap = Shapes.wellTap(n.ins.module.shape);
        if (tap == null) return;
        loop = loop(c, n, tap);
        int count = Math.min(loop.pillars.size(), Ley.MAX_PILLARS);
        for (int i = 0; i < count; i++) {
            String a = loop.elements.get(i), b = loop.elements.get((i + 1) % count);
            if (a == null || b == null || RelicContent.synergies().score(a, b) >= 0) continue;
            ItemFrame f = loop.pillars.get((i + 1) % count);
            if (!f.isAlive() || f.getItem().isEmpty()) continue;
            f.spawnAtLocation(f.getItem().copy());
            f.setItem(ItemStack.EMPTY);
            c.level.playSound(null, f.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 0.8f);
        }
        LOOPS.getOrDefault(c.level.dimension(), Map.of()).remove(n.id);
    }

    // --- its page ------------------------------------------------------------------------------------------

    static void notes(ServerLevel level, BlockPos pos, Direction face, Inscription ins, ModuleState m, List<Map<String, Object>> notes) {
        Cell tap = m.shape == null ? null : Shapes.wellTap(m.shape);
        if (tap == null) return;
        Ley.Spot spot = spot(level, tap.x() + 0.5, tap.z() + 0.5);
        if (spot.on()) {
            notes.add(Txt.of("works.relicforge.note.well_line", (double) Math.round(spot.strength() * 100), (double) Math.round(spot.convergence() * 10) / 10.0));
        } else {
            notes.add(Txt.of("works.relicforge.note.well_off", (double) Math.round(spot.distance())));
        }
        long id = ArrayRuntime.id(pos, face);
        Loop loop = LOOPS.getOrDefault(level.dimension(), Map.of()).get(id);
        if (loop != null) {
            notes.add(Txt.of("works.relicforge.note.well_loop", (double) loop.area));
            notes.add(Txt.of("works.relicforge.note.well_pillars", (double) loop.pillars.size(),
                    (double) Math.round(Ley.tuning(loop.elements, RelicContent.synergies()) * 100)));
            if (Ley.steams(loop.elements, RelicContent.synergies())) notes.add(Txt.of("works.relicforge.note.well_steam"));
        }
        notes.add(Txt.of("works.relicforge.note.well_rhythm", (double) Math.round(Ley.rhythm(level.getDayTime(), level.getMoonPhase()) * 100)));
        Double flow = FLOW.getOrDefault(level.dimension(), Map.of()).get(id);
        if (flow != null) notes.add(Txt.of("works.relicforge.note.well_flow", (double) Math.round(flow * 10) / 10.0));
    }

    // --- dowsing and sensing ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!p.isShiftKeyDown() || p.isSpectator() || !GrandWorks.enabled(ModuleKind.WELLSPRING)) return;
        // The main hand's awl dowses: an off-hand awl is there to cut your own flesh (BodySlates.openOwnFlesh).
        if (!(p.getMainHandItem().getItem() instanceof ArtifactAwlItem)) return;
        Ley.Spot s = spot(p.serverLevel(), p.getX(), p.getZ());
        double strength = Math.round(s.strength() * 100);
        if (s.on()) {
            Gatehouses.tell(p, "message.relicforge.ley.on", strength, Math.round(s.convergence() * 10) / 10.0);
        } else if (s.distance() > DOWSE_REACH) {
            Gatehouses.tell(p, "message.relicforge.ley.faint");
        } else {
            Gatehouses.tell(p, "message.relicforge.ley.near", (double) Math.round(s.distance()),
                    net.minecraft.network.chat.Component.translatable("message.relicforge.ley.dir." + compass(s.dirX(), s.dirZ())), strength);
        }
    }

    /** Past this the awl only feels that there's nothing near. */
    static final double DOWSE_REACH = 256;

    /** The compass point (n, ne, e ... nw) the way (dx, dz) faces. */
    static String compass(double dx, double dz) {
        String[] points = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};
        double a = Math.atan2(-dx, dz);
        int i = (int) Math.round(a / (Math.PI / 4));
        return points[Math.floorMod(i, 8)];
    }

    /** Pins along the ley lines within {@code radius} of (x, z), for an Orrery's sensing sweep. */
    static List<SandTable.Pin> pins(ServerLevel level, double x, double z, double radius) {
        List<SandTable.Pin> hits = new ArrayList<>();
        int step = 4;
        for (double u = -radius; u <= radius; u += step) {
            for (double v = -radius; v <= radius; v += step) {
                if (spot(level, x + u, z + v).distance() <= step / 2.0) hits.add(new SandTable.Pin(SandTable.PinKind.LEY, -1, x + u, z + v));
            }
        }
        // Thinned evenly, so every line in view shows.
        int every = Math.max(1, (hits.size() + 47) / 48);
        List<SandTable.Pin> out = new ArrayList<>();
        for (int i = 0; i < hits.size(); i += every) out.add(hits.get(i));
        return out;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LOOPS.clear();
        DRAWING.clear();
        FLOW.clear();
    }
}
