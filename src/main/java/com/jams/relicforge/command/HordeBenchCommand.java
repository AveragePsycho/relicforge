package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.perf.BenchReport;
import com.jams.relicforge.core.perf.BenchSchedule;
import com.jams.relicforge.core.perf.BenchSections;
import com.jams.relicforge.core.perf.PerfProbe;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.horde.HordeYard;
import com.jams.relicforge.network.BenchPacket;
import com.jams.relicforge.network.ModNetwork;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.io.File;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@code /relicforge testbench horde bench [count] [seconds]} (horde rework W0): one repeatable benchmark of the
 * horde. Lays the horde yard round you with {@code count} Bloomed (default 600) on a fixed seed, always night, makes
 * you safe (invulnerable, flying), then walks you through five fixed stations of {@code seconds} each (default 20)
 * after a 3 s settle: S1 overview, S2 street level, S3 at the gap, S4 inside the crowd turning, S5 far back. Server
 * tick and horde sections are recorded here; the client records frames ({@code BenchClient}) and sends its side
 * back. The report goes to {@code <game dir>/relicforge-bench/horde-<time>.json} and a {@code .txt} table beside it.
 * Op only; nothing here changes gameplay. A small state machine ticked from ServerTickEvent, never a blocking loop.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HordeBenchCommand {
    private HordeBenchCommand() {}

    /** The crowd's seed in bench mode: every run is the same crowd. */
    public static final long SEED = 0x48_4F_52_44_45_42_4E_43L;
    public static final int DEFAULT_COUNT = 600, DEFAULT_SECONDS = 20, SETTLE_TICKS = 60;
    /** Ticks the report waits for the client's last results before it is written without them. */
    static final int CLIENT_WAIT = 100;

    /**
     * The stations, relative to the yard origin (horde.HordeYard: the crowd appears in the west lot, x below -56, comes
     * through the 3-wide gap at x -50, then over the wall at x -15 to the platform at 0). Yaw 90 faces west.
     */
    public record Station(String id, String name, double dx, double dy, double dz, float yaw, float pitch, boolean spin) {}

    public static final Station[] STATIONS = {
            new Station("S1", "overview from above the platform", 0.5, 11, 0.5, 90, 22, false),
            new Station("S2", "street level, 30 blocks from the front", -19.5, 0, 0.5, 90, 0, false),
            new Station("S3", "at the wall gap as the crowd pours through", -44.5, 0, 2.5, 114, 8, false),
            new Station("S4", "inside the crowd, turning", -75.5, 0, 0.5, 90, 4, true),
            new Station("S5", "far view, 120 blocks back", 60.5, 10, 0.5, 90, 5, false),
    };

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("testbench").then(Commands.literal("horde").then(Commands.literal("bench")
                        .executes(c -> bench(c, DEFAULT_COUNT, DEFAULT_SECONDS))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 20000))
                                .executes(c -> bench(c, IntegerArgumentType.getInteger(c, "count"), DEFAULT_SECONDS))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(5, 600))
                                        .executes(c -> bench(c, IntegerArgumentType.getInteger(c, "count"),
                                                IntegerArgumentType.getInteger(c, "seconds")))))))));
    }

    private static int bench(CommandContext<CommandSourceStack> c, int count, int seconds) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        if (run != null) {
            c.getSource().sendFailure(Component.literal("A horde benchmark is already running."));
            return 0;
        }
        if (p.blockPosition().getY() + HordeYard.HIGH + 12 >= level.getMaxBuildHeight() || p.blockPosition().getY() - 4 < level.getMinBuildHeight()) {
            c.getSource().sendFailure(Component.literal("No room for the horde yard at this height."));
            return 0;
        }
        int total = (SETTLE_TICKS / 20 + seconds) * STATIONS.length;
        start(level, p, p.blockPosition(), count, seconds * 20, SETTLE_TICKS, STATIONS.length, true,
                line -> p.sendSystemMessage(Component.literal(line)));
        c.getSource().sendSuccess(() -> Component.literal("Horde benchmark: " + count + " Bloomed, " + STATIONS.length
                + " stations of " + seconds + " s, about " + total + " s. Hands off until it ends."), true);
        return 1;
    }

    // ------------------------------------------------------------------ the run

    private static Run run;

    /** The run going now, or null. */
    public static Run current() {
        return run;
    }

    /**
     * Starts a run (the command, or a GameTest with {@code withClient} false and fewer, shorter stations).
     * {@code done} gets the summary line once the report is written.
     */
    public static Run start(ServerLevel level, ServerPlayer p, BlockPos origin, int count, int recordTicks, int settleTicks,
                            int stations, boolean withClient, Consumer<String> done) {
        if (run != null) run.abort("replaced");
        BenchSections.init();
        run = new Run(level, p, origin, count, new BenchSchedule(Math.min(stations, STATIONS.length), settleTicks, recordTicks), withClient, done);
        return run;
    }

    public static final class Run {
        final ServerLevel level;
        final ServerPlayer player;
        final BlockPos origin;
        final int count;
        int playCap;
        final BenchSchedule schedule;
        final boolean withClient;
        final Consumer<String> done;
        final BenchReport report = new BenchReport();
        final HordeService.Instance horde;
        // The player as it was, restored at the end.
        final ServerLevel homeLevel;
        final double hx, hy, hz;
        final float hyaw, hpitch;
        final boolean wasInvulnerable, wasMayfly, wasFlying;
        /** Server rows of every station, per section id (the overall figures). */
        @SuppressWarnings("unchecked")
        final List<long[]>[] parts = new List[PerfProbe.MAX_SECTIONS];
        long gc0, gcMs0, alloc0, started;
        long gcAll, gcMsAll, allocAll;
        int t, waited, clientResults;
        boolean finished, restored, written;
        File file;
        String summary;

        Run(ServerLevel level, ServerPlayer p, BlockPos origin, int count, BenchSchedule schedule, boolean withClient, Consumer<String> done) {
            this.level = level;
            this.player = p;
            this.origin = origin;
            this.count = count;
            this.schedule = schedule;
            this.withClient = withClient;
            this.done = done;
            homeLevel = p.serverLevel();
            hx = p.getX();
            hy = p.getY();
            hz = p.getZ();
            hyaw = p.getYRot();
            hpitch = p.getXRot();
            wasInvulnerable = p.isInvulnerable();
            wasMayfly = p.getAbilities().mayfly;
            wasFlying = p.getAbilities().flying;
            p.setInvulnerable(true);
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            horde = HordeYard.build(level, origin, count, SEED);
            // The bench measures the count it was asked for: the walking-crowd cap (300 round one player in play) would
            // otherwise leave a 600 run with 324 bodies. A count past the cap raises it for this yard only; the report says so.
            HordeTuning tune = horde.director.tune;
            playCap = tune.localCap;
            if (count > tune.localCap) tune.localCap = count;
            if (count > tune.globalCap) tune.globalCap = count;
            for (int i = 0; i < schedule.stations; i++) report.stations.add(new BenchReport.Station(STATIONS[i].id, STATIONS[i].name));
            MinecraftServer server = level.getServer();
            report.meta.put("kind", "horde");
            report.meta.put("build", buildId());
            report.meta.put("minecraft", server.getServerVersion());
            report.meta.put("started", LocalDateTime.now().toString());
            report.meta.put("count", Integer.toString(count));
            report.meta.put("seconds", Integer.toString(schedule.recordTicks / 20));
            report.meta.put("settle_seconds", Double.toString(schedule.settleTicks / 20.0));
            report.meta.put("stations", Integer.toString(schedule.stations));
            report.meta.put("seed", Long.toHexString(SEED));
            report.meta.put("walking_cap", Integer.toString(horde.director.tune.localCap));
            report.meta.put("walking_cap_in_play", Integer.toString(playCap));
            report.meta.put("dedicated_server", Boolean.toString(server.isDedicatedServer()));
            report.meta.put("java", System.getProperty("java.version"));
            report.meta.put("os", System.getProperty("os.name") + " " + System.getProperty("os.arch"));
            report.meta.put("cpus", Integer.toString(Runtime.getRuntime().availableProcessors()));
            report.meta.put("max_heap_mb", Long.toString(Runtime.getRuntime().maxMemory() / 1048576));
            PerfProbe.SERVER.enable(true, Math.max(64, schedule.stationTicks() + 8));
        }

        public boolean finished() {
            return written;
        }

        public BenchReport report() {
            return report;
        }

        public File file() {
            return file;
        }

        /** Start of a server tick: move the player, open or close a station's recording. */
        void beforeTick() {
            if (finished) {
                if (!written && (clientResults >= schedule.stations + 1 || ++waited > CLIENT_WAIT)) write();
                return;
            }
            if (player.isRemoved() || player.hasDisconnected() || player.level() != level) {
                abort("the player left");
                return;
            }
            if (schedule.recordEnd(t)) closeStation(schedule.station(t - 1));
            if (t >= schedule.totalTicks()) {
                finish();
                return;
            }
            int s = schedule.station(t);
            Station st = STATIONS[s];
            if (schedule.stationStart(t) || st.spin) place(st, st.spin ? st.yaw + schedule.spin(t) : st.yaw);
            if (schedule.recordStart(t)) openStation(s);
        }

        /** End of a server tick. */
        void afterTick() {
            if (finished) return;
            t++;
        }

        private void place(Station st, float yaw) {
            player.teleportTo(level, origin.getX() + st.dx, origin.getY() + st.dy, origin.getZ() + st.dz, yaw, st.pitch);
            player.setDeltaMovement(0, 0, 0);
            if (!player.getAbilities().flying) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            }
        }

        private void openStation(int s) {
            PerfProbe.SERVER.reset();
            gc0 = gcCount();
            gcMs0 = gcMs();
            alloc0 = allocated();
            started = System.nanoTime();
            if (withClient) send(new BenchPacket(BenchPacket.START, s));
        }

        private void closeStation(int s) {
            if (withClient) send(new BenchPacket(BenchPacket.STOP, s));
            long gc = gcCount() - gc0, gcMs = gcMs() - gcMs0, alloc = allocated() - alloc0, nanos = System.nanoTime() - started;
            int ticks = PerfProbe.SERVER.held();
            BenchReport.Side side = report.stations.get(s).server;
            int n = PerfProbe.sections();
            for (int id = 0; id < n; id++) {
                long[] rows = PerfProbe.SERVER.samples(id);
                if (id != BenchSections.SERVER_TICK && !any(rows)) continue;
                side.sections.put(PerfProbe.name(id), PerfProbe.Stats.of(rows, PerfProbe.isCounter(id)));
                if (parts[id] == null) parts[id] = new ArrayList<>();
                parts[id].add(rows);
            }
            facts(side, ticks, gc, gcMs, alloc, nanos);
            gcAll += gc;
            gcMsAll += gcMs;
            allocAll += alloc;
        }

        private void finish() {
            finished = true;
            PerfProbe.SERVER.enable(false, 1);
            // Overall server side: every station's rows together.
            BenchReport.Side side = report.overall.server;
            long ticks = 0;
            for (int id = 0; id < parts.length; id++) {
                if (parts[id] == null) continue;
                long[] all = PerfProbe.concat(parts[id]);
                if (id == BenchSections.SERVER_TICK) ticks = all.length;
                side.sections.put(PerfProbe.name(id), PerfProbe.Stats.of(all, PerfProbe.isCounter(id)));
            }
            facts(side, ticks, gcAll, gcMsAll, allocAll, -1);
            if (withClient) send(new BenchPacket(BenchPacket.FINISH, -1));
            restore();
            if (!withClient) write();
        }

        private void facts(BenchReport.Side side, long ticks, long gc, long gcMs, long alloc, long nanos) {
            side.facts.put("ticks", (double) ticks);
            if (nanos > 0) side.facts.put("tps", Math.min(20, ticks / (nanos / 1e9)));
            side.facts.put("ticks_over_50ms", (double) over50(side));
            side.facts.put("gc_count", (double) gc);
            side.facts.put("gc_ms", (double) gcMs);
            side.facts.put("alloc_mb", alloc / 1048576.0);
            side.facts.put("alloc_bytes_per_tick", ticks == 0 ? 0 : (double) alloc / ticks);
        }

        private static int over50(BenchReport.Side side) {
            PerfProbe.Stats s = side.sections.get("server.tick");
            return s == null ? 0 : s.over()[s.over().length - 1];
        }

        /** Stops the horde and gives the player back where, and as, they were. */
        private void restore() {
            if (restored) return;
            restored = true;
            HordeService.stop(level);
            if (player.isRemoved() || player.hasDisconnected()) return;
            player.setInvulnerable(wasInvulnerable);
            player.getAbilities().mayfly = wasMayfly;
            player.getAbilities().flying = wasFlying;
            player.onUpdateAbilities();
            player.teleportTo(homeLevel, hx, hy, hz, hyaw, hpitch);
        }

        void abort(String why) {
            if (!finished) {
                finished = true;
                PerfProbe.SERVER.enable(false, 1);
                report.meta.put("aborted", why);
                restore();
            }
            if (!written) write();
        }

        void clientSide(int station, BenchReport.Side side) {
            if (station == -1) report.overall.client = side;
            else if (station >= 0 && station < report.stations.size()) report.stations.get(station).client = side;
            else return;
            clientResults++;
            // The shader flag is the client's to tell.
            Double sp = side.facts.get("shader_pack");
            if (sp != null) report.meta.put("shader_pack", Boolean.toString(sp > 0.5));
        }

        private void write() {
            written = true;
            if (run == this) run = null;
            String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            File dir = new File(level.getServer().getServerDirectory(), "relicforge-bench");
            file = new File(dir, "horde-" + stamp + ".json");
            try {
                Files.createDirectories(dir.toPath());
                Files.writeString(file.toPath(), report.json(), StandardCharsets.UTF_8);
                Files.writeString(new File(dir, "horde-" + stamp + ".txt").toPath(), report.text(), StandardCharsets.UTF_8);
                summary = report.summary(file.getAbsolutePath());
            } catch (java.io.IOException e) {
                RelicForge.LOGGER.error("Horde benchmark report could not be written", e);
                summary = "Bench: the report could not be written (" + e.getMessage() + ").";
            }
            RelicForge.LOGGER.info(summary);
            if (done != null) done.accept(summary);
        }

        private void send(BenchPacket msg) {
            if (!player.hasDisconnected()) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
        }
    }

    /** A client's results: taken only from the player running the bench. */
    public static void clientResult(ServerPlayer from, int station, BenchReport.Side side) {
        Run r = run;
        if (r != null && r.player == from) r.clientSide(station, side);
    }

    // ------------------------------------------------------------------ ticking

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tickStart(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        Run r = run;
        if (r != null) r.beforeTick();
        PerfProbe.SERVER.begin(BenchSections.SERVER_TICK);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tickEnd(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        PerfProbe.SERVER.end(BenchSections.SERVER_TICK);
        Run r = run;
        if (r != null && PerfProbe.SERVER.enabled()) {
            PerfProbe.SERVER.add(BenchSections.COUNT_AGENTS, r.horde.director.horde.size());
            PerfProbe.SERVER.add(BenchSections.COUNT_ENTITIES, r.horde.liveCount());
        }
        PerfProbe.SERVER.frame();
        if (r != null) r.afterTick();
    }

    /** A run cut short by the server stopping still writes what it has. */
    @SubscribeEvent
    public static void stopping(net.minecraftforge.event.server.ServerStoppingEvent e) {
        Run r = run;
        if (r != null) r.abort("the server stopped");
        run = null;
    }

    /** The mod file's name and last-modified time: a build id that needs no git. */
    static String buildId() {
        try {
            java.nio.file.Path f = ModList.get().getModFileById(RelicForge.MODID).getFile().getFilePath();
            return f.getFileName() + " " + Files.getLastModifiedTime(f).toInstant();
        } catch (Exception | LinkageError e) {
            return "?";
        }
    }

    // ------------------------------------------------------------------ JVM figures

    static boolean any(long[] rows) {
        for (long v : rows) if (v != 0) return true;
        return false;
    }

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

    /** Bytes allocated by this (the server) thread so far, or 0 where the JVM can't say. */
    static long allocated() {
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t && t.isThreadAllocatedMemorySupported()
                && t.isThreadAllocatedMemoryEnabled())
            return t.getCurrentThreadAllocatedBytes();
        return 0;
    }
}
