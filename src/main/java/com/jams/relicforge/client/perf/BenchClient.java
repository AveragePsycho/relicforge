package com.jams.relicforge.client.perf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.crowd.flywheel.InstancedCrowd;
import com.jams.relicforge.core.perf.BenchReport;
import com.jams.relicforge.core.perf.BenchSections;
import com.jams.relicforge.core.perf.PerfProbe;
import com.jams.relicforge.network.BenchPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * The client half of the horde benchmark (W0). The server says when a station's recording starts and stops
 * ({@link BenchPacket}); between those, frame time (one RenderTickEvent START to the next) and every section on
 * {@link PerfProbe#CLIENT} (a row a frame) and {@link PerfProbe#CLIENT_TICK} (a row a client tick) are recorded, with GC
 * and render-thread allocation. Each station's results go back to the server, and at the end the whole run's.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class BenchClient {
    private BenchClient() {}

    /** Rows held a station: 20 s at 1,000 fps fit; a longer run keeps its newest rows. */
    private static final int FRAME_ROWS = 1 << 15, TICK_ROWS = 1 << 12;

    private static int station = -1;
    private static long lastFrame;
    private static long gcCount0, gcMs0, alloc0, started;
    /** Per probe and section id: the stations' rows, for the overall figures. */
    private static List<long[]>[] frameParts, tickParts;
    private static final List<Double> frameCounts = new ArrayList<>();
    private static long gcCountAll, gcMsAll, allocAll, framesAll, nanosAll;
    private static boolean shaderSeen;
    /** Frames each crowd path drew (InstancedCrowd's paths): at a station's start, and summed over the run. */
    private static final long[] path0 = new long[InstancedCrowd.PATH_NAMES.length], pathAll = new long[InstancedCrowd.PATH_NAMES.length];
    private static final long[] pathStation = new long[InstancedCrowd.PATH_NAMES.length];

    public static void receive(BenchPacket msg) {
        switch (msg.op()) {
            case BenchPacket.START -> start(msg.station());
            case BenchPacket.STOP -> stop(msg.station());
            case BenchPacket.FINISH -> finish();
            default -> {}
        }
    }

    @SuppressWarnings("unchecked")
    private static void start(int s) {
        BenchSections.init();
        if (frameParts == null) {
            frameParts = new List[PerfProbe.MAX_SECTIONS];
            tickParts = new List[PerfProbe.MAX_SECTIONS];
        }
        station = s;
        PerfProbe.CLIENT.enable(true, FRAME_ROWS);
        PerfProbe.CLIENT_TICK.enable(true, TICK_ROWS);
        lastFrame = 0;
        gcCount0 = gcCount();
        gcMs0 = gcMs();
        alloc0 = allocated();
        for (int p = 0; p < path0.length; p++) path0[p] = InstancedCrowd.pathFrames(p);
        started = System.nanoTime();
    }

    private static void stop(int s) {
        if (station != s || !PerfProbe.CLIENT.enabled()) return;
        long gcN = gcCount() - gcCount0, gcT = gcMs() - gcMs0, alloc = allocated() - alloc0, nanos = System.nanoTime() - started;
        PerfProbe.CLIENT.enable(false, FRAME_ROWS);
        PerfProbe.CLIENT_TICK.enable(false, TICK_ROWS);
        station = -1;
        BenchReport.Side side = new BenchReport.Side();
        long frames = PerfProbe.CLIENT.held();
        for (int p = 0; p < path0.length; p++) {
            pathStation[p] = InstancedCrowd.pathFrames(p) - path0[p];
            pathAll[p] += pathStation[p];
        }
        collect(PerfProbe.CLIENT, frameParts, side, BenchSections.FRAME);
        collect(PerfProbe.CLIENT_TICK, tickParts, side, -1);
        facts(side, frames, PerfProbe.CLIENT_TICK.held(), gcN, gcT, alloc, nanos);
        paths(side, pathStation);
        gcCountAll += gcN;
        gcMsAll += gcT;
        allocAll += alloc;
        framesAll += frames;
        nanosAll += nanos;
        send(s, side);
    }

    private static void finish() {
        if (frameParts == null) return;
        BenchReport.Side side = new BenchReport.Side();
        overall(frameParts, side, BenchSections.FRAME);
        overall(tickParts, side, -1);
        long ticks = 0;
        if (tickParts[BenchSections.CLIENT_TICK] != null) for (long[] p : tickParts[BenchSections.CLIENT_TICK]) ticks += p.length;
        facts(side, framesAll, ticks, gcCountAll, gcMsAll, allocAll, nanosAll);
        paths(side, pathAll);
        java.util.Arrays.fill(pathAll, 0);
        send(-1, side);
        frameParts = tickParts = null;
        gcCountAll = gcMsAll = allocAll = framesAll = nanosAll = 0;
    }

    /** Sections with anything in them (and {@code always}), into the side and the overall parts. */
    private static void collect(PerfProbe probe, List<long[]>[] parts, BenchReport.Side side, int always) {
        int n = PerfProbe.sections();
        for (int id = 0; id < n; id++) {
            long[] rows = probe.samples(id);
            if (id != always && !any(rows)) continue;
            side.sections.put(PerfProbe.name(id), PerfProbe.Stats.of(rows, PerfProbe.isCounter(id)));
            if (parts[id] == null) parts[id] = new ArrayList<>();
            parts[id].add(rows);
        }
    }

    private static void overall(List<long[]>[] parts, BenchReport.Side side, int always) {
        for (int id = 0; id < parts.length; id++)
            if (parts[id] != null || id == always)
                side.sections.put(PerfProbe.name(id), PerfProbe.Stats.of(parts[id] == null ? new long[0] : PerfProbe.concat(parts[id]),
                        PerfProbe.isCounter(id)));
    }

    private static boolean any(long[] rows) {
        for (long v : rows) if (v != 0) return true;
        return false;
    }

    /**
     * Which way the crowd was drawn: the Crowd drawing setting (0 Auto, 1 Batched, 2 Instanced, 3 Direct) and the frames each
     * path drew ("crowd_frames_gpu", or "crowd_frames_batched_<why>"), only those with any.
     */
    private static void paths(BenchReport.Side side, long[] frames) {
        side.facts.put("crowd_setting", (double) com.jams.relicforge.client.ClientConfig.crowdBackend().ordinal());
        for (int p = 0; p < frames.length; p++)
            if (frames[p] > 0 || p == InstancedCrowd.GPU) side.facts.put("crowd_frames_" + InstancedCrowd.PATH_NAMES[p], (double) frames[p]);
    }

    private static void facts(BenchReport.Side side, long frames, long ticks, long gcN, long gcT, long alloc, long nanos) {
        Minecraft mc = Minecraft.getInstance();
        boolean shader = com.jams.relicforge.client.ShaderPacks.inUse();
        side.facts.put("frames", (double) frames);
        side.facts.put("client_ticks", (double) ticks);
        side.facts.put("seconds", nanos / 1e9);
        side.facts.put("fps", nanos > 0 ? frames / (nanos / 1e9) : 0);
        side.facts.put("shader_pack", shader ? 1.0 : 0.0);
        side.facts.put("render_distance", (double) mc.options.getEffectiveRenderDistance());
        side.facts.put("window_width", (double) mc.getWindow().getWidth());
        side.facts.put("window_height", (double) mc.getWindow().getHeight());
        side.facts.put("gc_count", (double) gcN);
        side.facts.put("gc_ms", (double) gcT);
        side.facts.put("alloc_mb", alloc < 0 ? -1 : alloc / 1048576.0);
        side.facts.put("alloc_bytes_per_frame", alloc < 0 || frames == 0 ? -1 : (double) alloc / frames);
    }

    private static void send(int s, BenchReport.Side side) {
        ModNetwork.CHANNEL.sendToServer(new BenchPacket.Result(s, side));
    }

    // ------------------------------------------------------------------ recording

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !PerfProbe.CLIENT.enabled()) return;
        long now = System.nanoTime();
        if (lastFrame != 0) {
            PerfProbe.CLIENT.add(BenchSections.FRAME, now - lastFrame);
            PerfProbe.CLIENT.frame();
        }
        lastFrame = now;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END) PerfProbe.CLIENT_TICK.frame();
    }

    // ------------------------------------------------------------------ JVM figures

    static long gcCount() {
        long n = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionCount());
        return n;
    }

    static long gcMs() {
        long n = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionTime());
        return n;
    }

    /** Bytes allocated by this (the render) thread so far, or -1 where the JVM can't say. */
    public static long allocated() {
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t && t.isThreadAllocatedMemorySupported()
                && t.isThreadAllocatedMemoryEnabled())
            return t.getCurrentThreadAllocatedBytes();
        return -1;
    }
}
