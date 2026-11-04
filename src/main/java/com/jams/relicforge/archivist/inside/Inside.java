package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.ArchivistStageEvent;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.setpieces.FontMote;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsidePlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.dimension.DimensionTravel;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Inside the Archivist (blight/archivist-inside-design.md, Jams I1-I14 all A): ring one, its outermost blighted ring,
 * a band of its body ({@link #LEVEL}) that loops every {@link RingPlan#LEN} blocks along x. Players board by riding
 * taken ground ({@link Boarding}) and leave from a lit put-back pad ({@link #putBack}). In here they pour the Font they
 * carry into iris doors, batteries, spawners and the great eyes ({@link Pouring}), drink from its wells, and fight its
 * hijacked cells (which use {@link #sealDoor}, {@link #drainBattery}, {@link #drainWell}, {@link #learn} and
 * {@link #mark} to fight back). The ring keeps its progress for everyone and slips back where nobody holds it (I11A).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Inside {
    private Inside() {}

    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, RelicForge.id("witness"));

    /** How far past the seam someone goes before being moved round to the other end (so nobody flickers across it). */
    static final int SEAM_SLACK = 24;
    /** Ticks someone must stand on a lit put-back pad before it sets them down. */
    static final int PAD_STAND = 40;

    /** When each player's Marked tag runs out (ring one's clock). */
    private static final Map<UUID, Long> MARKED = new HashMap<>();
    /** How long each player has stood on a lit pad. */
    private static final Map<UUID, Integer> ON_PAD = new HashMap<>();
    /** What each feature last showed, to redraw it only when that changes (by feature id). */
    private static final Map<Integer, Integer> SHOWN = new HashMap<>();
    private static int shownClean = -1;
    /** What was last sent to clients, to send again only when it changed. */
    private static long sentHash = Long.MIN_VALUE;

    static void init() {
        DimensionTravel.register(LEVEL, Inside::rescue);
        Boarding.init();
    }

    public static boolean in(Level level) {
        return level.dimension() == LEVEL;
    }

    @Nullable
    public static ServerLevel level(MinecraftServer server) {
        return server.getLevel(LEVEL);
    }

    /** Players inside now (not watching). */
    public static List<ServerPlayer> players(MinecraftServer server) {
        ServerLevel level = level(server);
        List<ServerPlayer> out = new ArrayList<>();
        if (level != null) for (ServerPlayer p : level.players()) if (!p.isSpectator()) out.add(p);
        return out;
    }

    public static int insideCount(MinecraftServer server) {
        return players(server).size();
    }

    /** Players inside on ring {@code ring} (2 ring two, 3 ring three; anything else ring one). */
    public static List<ServerPlayer> onRing(MinecraftServer server, int ring) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : players(server)) if (ringOf(p) == Math.max(1, ring)) out.add(p);
        return out;
    }

    /** The ring an entity in here stands on: 1, 2 or 3 (between the bands counts as ring one). */
    public static int ringOf(Entity e) {
        return Math.max(1, Bands.ring(e.getZ()));
    }

    public static InsideState state(MinecraftServer server) {
        return InsideState.of(server);
    }

    public static RingProgress progress(MinecraftServer server) {
        return InsideState.of(server).progress;
    }

    /** Ring one's own clock (runs while anyone is inside). */
    public static long time(MinecraftServer server) {
        return InsideState.of(server).time;
    }

    /** Where a feature stands: its middle, on the floor (a door's foot). */
    public static BlockPos at(Feature f) {
        return new BlockPos(f.r(), RingPlan.FLOOR + 1, f.z());
    }

    /** The same place's copy nearest {@code x} (the ring repeats every {@link RingPlan#LEN} along x). */
    public static double nearestCopy(double ringX, double x) {
        return ringX + Math.round((x - ringX) / RingPlan.LEN) * (double) RingPlan.LEN;
    }

    // ---- going in and out -------------------------------------------------------------------------------------------

    /** Into ring one at ring position (r, z), on whatever stands there (the test command's way in, and boarding's). */
    public static boolean send(ServerPlayer player, double r, double z, float yaw) {
        ServerLevel to = level(player.server);
        if (to == null) return false;
        int x = (int) Math.floor(r), zz = (int) Math.floor(z);
        to.getChunk(x >> 4, zz >> 4); // generated, so the ground is there to stand on
        int y = standY(to, x, zz);
        boolean first = player.level() != to;
        if (!DimensionTravel.send(player, LEVEL, new Vec3(r, y, z), yaw)) return false;
        if (first) {
            to.playSound(null, BlockPos.containing(r, y, z), ArchivistSounds.HEARTBEAT, SoundSource.AMBIENT, 2.0f, 0.4f);
            Juice.banner(player, Component.translatable("hud.relicforge.inside.ring_one"), null, 0xE0A070, "banner");
            Boarding.firstEntry(player.server);
        }
        sync(player, 0);
        return true;
    }

    /** The lowest place someone can stand in column (x, z) above the floor's underside. */
    static int standY(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = RingPlan.FLOOR + RingPlan.BULKHEAD; y >= InsidePlan.BASE; y--) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.above(2)).isAir()) return y + 1;
        }
        return RingPlan.FLOOR + 1;
    }

    /**
     * A put-back pad sets {@code player} down in the overworld (I10A: riding ground its clean arms put back), near where
     * they boarded, gently, onto the surface.
     */
    public static void putBack(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel home = server.overworld();
        Vec3 from = DimensionTravel.returnPoint(player).filter(p -> p.dimension() == Level.OVERWORLD).map(DimensionTravel.Point::pos)
                .orElse(Vec3.atCenterOf(home.getSharedSpawnPos()));
        DimensionTravel.clearReturn(player);
        int x = (int) Math.floor(from.x), z = (int) Math.floor(from.z);
        home.getChunk(x >> 4, z >> 4);
        int y = home.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        player.stopRiding();
        player.fallDistance = 0;
        player.teleportTo(home, x + 0.5, y + 24, z + 0.5, player.getYRot(), player.getXRot());
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 12, 0, false, false, true));
        home.playSound(null, BlockPos.containing(x, y, z), ArchivistSounds.SEAL_SLEEP, SoundSource.PLAYERS, 1.5f, 0.6f);
        ON_PAD.remove(player.getUUID());
        MARKED.remove(player.getUUID());
        sync(player, 0);
    }

    /** Where someone logging in or lost in here stands: back on the floor where they were, inside the walls. */
    static Vec3 rescue(ServerPlayer player) {
        ServerLevel level = level(player.server);
        // the fight is over: nobody stays inside
        if (level == null || !ArchivistState.of(player.server).stage().fighting()) return null;
        double z = Math.max(-RingPlan.HALF + 2, Math.min(RingPlan.HALF - 2, player.getZ()));
        for (int ring = 2; ring <= 3; ring++) {
            int m = Bands.middle(ring), h = Bands.half(ring);
            if (player.level() == level && Math.abs(player.getZ() - m) < 200) z = Math.max(m - h + 2, Math.min(m + h - 3, player.getZ()));
        }
        double x = player.getX();
        if (player.level() == level && Bands.ring(player.getZ()) == 4) {
            // in the Heart's chamber: where they were, pulled in from the wall
            double r = com.jams.relicforge.core.archivist.inside.HeartPlan.reach(player.getX(), player.getZ()), k = Math.min(1, (Bands.HEART_R - 4) / Math.max(1, r));
            x = Bands.HEART_X + 0.5 + (player.getX() - Bands.HEART_X - 0.5) * k;
            z = Bands.HEART_Z + 0.5 + (player.getZ() - Bands.HEART_Z - 0.5) * k;
        }
        if (player.level() == level && Bands.ring(z) == 3 && !Scriptorium.footing(x, z)) {
            // over a gap between ring three's pages: back onto its district's landing
            int r = com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.wrap((int) Math.floor(x));
            x += 4.5 - com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.local(r) - (x - Math.floor(x));
        }
        if (player.level() != level) {
            int[] at = RingPlan.graftSlots().get(0);
            x = at[0];
            z = at[1];
        }
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        level.getChunk(bx >> 4, bz >> 4);
        return new Vec3(bx + 0.5, standY(level, bx, bz), bz + 0.5);
    }

    // ---- what the cells do to it (and the server keeps) -------------------------------------------------------------

    /** A Mender closes district d's iris door (unless a lit battery holds it). True if it closed. */
    public static boolean sealDoor(MinecraftServer server, int d) {
        InsideState s = InsideState.of(server);
        if (!s.progress.doorOpen[d] || InsideRules.powered(s.progress.battery(d, 0))) return false;
        s.progress.seal(d);
        s.setDirty();
        ServerLevel level = level(server);
        if (level != null) {
            Feature f = RingPlan.feature(Kind.DOOR, d, 0);
            level.playSound(null, at(f), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 3f, 0.4f);
        }
        return true;
    }

    /** A Mender sitting on battery (d, i) drains it. */
    public static void drainBattery(MinecraftServer server, int d, int i, double amount) {
        InsideState s = InsideState.of(server);
        s.progress.drain(d, i, amount);
        s.setDirty();
    }

    /** Blighted cells drink from well (d, i). */
    public static void drainWell(MinecraftServer server, int d, int i, double amount) {
        InsideState s = InsideState.of(server);
        int k = d * RingPlan.WELL_COUNT + i;
        s.progress.well[k] = Math.max(0, s.progress.well[k] - amount);
        s.setDirty();
    }

    /** Its cells took {@code amount} damage of {@code type} with a Scribe writing: they learn it (I5A). */
    public static void learn(MinecraftServer server, String type, double amount) {
        InsideState s = InsideState.of(server);
        s.progress.learn(type, amount);
        s.setDirty();
    }

    /** The share of damage of {@code type} its cells shrug off now. */
    public static double resist(MinecraftServer server, String type) {
        return InsideState.of(server).progress.resist(type);
    }

    /** A Marker tags {@code p}: everything else goes for them until it runs out or a splash of Font washes it off. */
    public static void mark(ServerPlayer p, int ticks) {
        long until = time(p.server) + ticks;
        Long was = MARKED.put(p.getUUID(), until);
        p.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, false, false, false));
        if (was == null || was < time(p.server)) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.6f, 1.6f);
        }
        sync(p, 0);
    }

    public static boolean marked(ServerPlayer p) {
        Long until = MARKED.get(p.getUUID());
        return until != null && until > time(p.server);
    }

    /** Washes the mark off {@code p}. */
    public static void unmark(ServerPlayer p) {
        if (MARKED.remove(p.getUUID()) != null) {
            p.removeEffect(MobEffects.GLOWING);
            sync(p, 0);
        }
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        InsideWork.tick(server);
        bringBack(server);
        ServerLevel level = level(server);
        if (level == null) return;
        List<ServerPlayer> inside = players(server);
        InsideState s = InsideState.of(server);
        if (!inside.isEmpty()) {
            s.time++;
            RingProgress.Ticked t = s.progress.tick(s.time, inside.size());
            if (t.sealed() != 0) {
                for (int d = 0; d < RingPlan.DISTRICTS; d++) {
                    if ((t.sealed() >> d & 1) == 0) continue;
                    level.playSound(null, at(RingPlan.feature(Kind.DOOR, d, 0)), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 3f, 0.4f);
                }
            }
            if (t.spokeOpened()) spokeOpened(server);
            Stacks.tick(server, level, s, inside);
            Scriptorium.tick(server, level, s, inside);
            Chamber.tick(server, level, s, inside);
            Guardians.tick(server, level, s);
            Hazards.fever(level, s, inside);
            Flesh.tick(level, s, inside);
            Hazards.swallow(level, inside);
            if (s.time % 20 == 0) s.setDirty();
        }
        if (server.getTickCount() % 10 == 0) {
            InsideWork.stacksLayout(level);
            InsideWork.seededLayout(level);
            refresh(level, s);
            Hazards.bridges(level, s);
            for (ServerPlayer p : inside) {
                if (ringOf(p) != 1) continue;
                wells(p, s);
                pads(p, s);
                Flesh.canalCue(level, p);
            }
            if (!inside.isEmpty()) padLights(level, s);
            Stacks.slow(level, s, inside);
            Scriptorium.slow(level, s, inside);
        }
        if (server.getTickCount() % 20 == 0) syncAll(server, false);
        if (leaveAt >= 0 && server.getTickCount() >= leaveAt) {
            leaveAt = -1;
            for (ServerPlayer p : inside) {
                putBack(p);
            }
        }
    }

    /** Players crossing the seam are moved round to the other end of the ring (where the same ground is). */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || !in(p.level())) return;
        if (p.isPassenger()) return;
        double x = p.getX();
        int len = Bands.len(Bands.ring(p.getZ()));
        if (x < -SEAM_SLACK) wrap(p, len);
        else if (x >= len + SEAM_SLACK) wrap(p, -len);
    }

    /** Moves a player round the ring by {@code by} blocks (the same place, on the far side of the seam). */
    static void wrap(ServerPlayer p, double by) {
        Vec3 v = p.getDeltaMovement();
        p.teleportTo(p.serverLevel(), p.getX() + by, p.getY(), p.getZ(), p.getYRot(), p.getXRot());
        p.setDeltaMovement(v);
        p.hurtMarked = true;
    }

    /** Creatures go round the seam too, so a chase carries on (every second is enough for them). */
    static void wrapCreatures(ServerLevel level) {
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Player || !(e instanceof LivingEntity) || e.isPassenger()) continue;
            int len = Bands.len(Bands.ring(e.getZ()));
            if (e.getX() < -SEAM_SLACK * 2) e.teleportTo(e.getX() + len, e.getY(), e.getZ());
            else if (e.getX() >= len + SEAM_SLACK * 2) e.teleportTo(e.getX() - len, e.getY(), e.getZ());
        }
    }

    /** Redraws whatever changed how it shows since last time: a door, a battery's crystal, a spawner, a well, a pad, a district. */
    static void refresh(ServerLevel level, InsideState s) {
        InsidePlan.View v = s.view();
        s.publish();
        int clean = s.progress.cleanMask();
        if (shownClean != -1 && clean != shownClean) {
            for (int d = 0; d < RingPlan.DISTRICTS; d++) if (((clean ^ shownClean) >> d & 1) != 0) InsideWork.restampDistrict(level, d);
        }
        shownClean = clean;
        for (Feature f : RingPlan.features()) {
            int now = switch (f.kind()) {
                case DOOR -> v.doorOpen(f.district()) ? 1 : 0;
                case SOCKET -> v.eyeOpen(f.district()) ? 1 : 0;
                case BATTERY -> v.battery(f.district(), f.index());
                case SPAWNER -> v.spawnerClean(f.district(), f.index()) ? 1 : 0;
                case WELL -> v.well(f.district(), f.index());
                case PAD -> v.padLit(f.district()) ? 1 : 0;
                case INDEX -> 0;
            };
            Integer was = SHOWN.put(f.id(), now);
            if (was != null && was != now) InsideWork.restamp(level, f);
        }
        if (level.getServer().getTickCount() % 20 == 0) wrapCreatures(level);
    }

    /** Standing in a well: drink from it, up to what you can carry. */
    static void wells(ServerPlayer p, InsideState s) {
        if (p.isSpectator()) return;
        double r = RingPlan.wrap((int) Math.floor(p.getX())) + (p.getX() - Math.floor(p.getX()));
        Feature f = RingPlan.at(r, p.getZ(), 0);
        if (f == null || f.kind() != Kind.WELL || p.getY() > RingPlan.FLOOR + 0.9) return;
        MinecraftServer server = p.server;
        double have = Beyond.share(server, p.getUUID()), cap = Beyond.shareCap(server);
        double got = s.progress.drink(f.district(), f.index(), Math.max(0, cap - have));
        ServerLevel level = p.serverLevel();
        if (got <= 0) {
            if (server.getTickCount() % 60 == 0) {
                Juice.refused(p, -1, JuiceRules.Refusal.OTHER);
            }
            return;
        }
        s.setDirty();
        ArchivistState.addShare(server, p.getUUID(), (float) got);
        Beyond.sync(p);
        InsideCues.well(level, p);
        if (server.getTickCount() % 40 == 0) {
            level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 0.6f + (float) have);
            p.displayClientMessage(Component.translatable("message.relicforge.inside.drinking", (int) Math.round((have + got) * 100),
                    (int) Math.round(s.progress.well(f.district(), f.index()) * 100)), true);
        }
    }

    /** Standing on a lit put-back pad: after a moment, it takes you home. */
    static void pads(ServerPlayer p, InsideState s) {
        double r = RingPlan.wrap((int) Math.floor(p.getX())) + (p.getX() - Math.floor(p.getX()));
        Feature f = RingPlan.at(r, p.getZ(), 0);
        if (f == null || f.kind() != Kind.PAD || !s.padLit(f.district()) || p.getY() > RingPlan.FLOOR + 2 || p.isSpectator()) {
            ON_PAD.remove(p.getUUID());
            return;
        }
        int stood = ON_PAD.merge(p.getUUID(), 10, Integer::sum);
        ServerLevel level = p.serverLevel();
        InsideCues.padStand(level, p);
        if (stood == 10) {
            sync(p, PAD_STAND + 20);
        }
        if (stood >= PAD_STAND) putBack(p);
    }

    /** A lit pad shows from far off: a column of light over it. */
    static void padLights(ServerLevel level, InsideState s) {
        for (int d = 0; d < RingPlan.DISTRICTS; d++) {
            if (!s.padLit(d)) continue;
            Feature f = RingPlan.feature(Kind.PAD, d, 0);
            for (ServerPlayer p : level.players()) {
                double x = nearestCopy(f.r() + 0.5, p.getX());
                if (Math.abs(x - p.getX()) > 160) continue;
                InsideCues.padLight(p, x, RingPlan.FLOOR + 2, f.z() + 0.5);
            }
        }
    }

    /** All ring one's batteries lit at once: the spoke inward opens, and its lift up to ring two runs from now on (R2A). */
    static void spokeOpened(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        s.spokeAt = s.time;
        s.setDirty();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Juice.banner(p, Component.translatable("message.relicforge.inside.banner_spoke"), null, 0xFFD98A, null);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.8f, 0.6f);
        }
    }

    /** Ring two's batteries lit at once: its spoke opens, and its lift up to ring three runs from now on (T2A, T7A). */
    static void ringTwoSpoke(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        s.twoSpokeAt = s.time;
        s.setDirty();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Juice.banner(p, Component.translatable("message.relicforge.inside.banner_spoke"), null, 0xFFD98A, null);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.8f, 0.6f);
        }
    }

    /** Ring three's inkwells lit at once and all six great eyes open: its spoke opens, and the piece is won (T7A). */
    static void ringThreeWon(MinecraftServer server) {
        InsideState.of(server).setDirty();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Juice.banner(p, Component.translatable("message.relicforge.inside.banner_spoke"), null, 0xFFD98A, null);
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.8f, 0.6f);
        }
        com.jams.relicforge.archivist.setpieces.SetPieces.insideWon(server);
        // with the chamber shut the Heart is fought outside, so everyone is set back down; else the lift carries them in
        if (!Chamber.OPEN && ArchivistState.of(server).stage() == Stage.RETURN) leaveAt = server.getTickCount() + LEAVE_AFTER;
    }

    /** Ticks after the spoke opens that everyone inside is set back down for the Heart; and when (server ticks, or -1). */
    static final int LEAVE_AFTER = 200;
    private static int leaveAt = -1;

    // ---- syncing ----------------------------------------------------------------------------------------------------

    /** Sends {@code p} where ring one stands, and a white fade lasting {@code fade} ticks (0: none). */
    public static void sync(ServerPlayer p, int fade) {
        InsideState s = InsideState.of(p.server);
        int ring = in(p.level()) ? ringOf(p) : 1;
        RingProgress g = s.ring(ring);
        RingProgress one = s.progress;
        float[] charge = new float[g.battery.length];
        for (int i = 0; i < charge.length; i++) charge[i] = (float) g.battery[i];
        Long until = MARKED.get(p.getUUID());
        int marked = until == null ? 0 : (int) Math.max(0, Math.min(Integer.MAX_VALUE, until - s.time));
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new InsidePacket(one.cleanMask(), one.eyeMask(), g.lit(),
                InsideRules.spokeNeeds(onRing(p.server, ring).size(), g.battery.length), g.spokeOpen, charge, marked, fade, graftData(s),
                Hazards.feverAt(s, p).ordinal(), Hazards.feverLeft(s, p), Hazards.shielded(s, p), ring, ring == 1 ? Stacks.liftIn(s) : ring == 2 ? Scriptorium.liftIn(s) : ring == 3 ? Chamber.liftIn(s) : -1,
                s.time, g.eyesOpen(), com.jams.relicforge.core.archivist.inside.layout.RingLayouts.seed()));
    }

    /** Grafted ground as {r, z, radius} triples, for the sky to paint. */
    static int[] graftData(InsideState s) {
        int[] out = new int[s.grafts.size() * 3];
        for (int i = 0; i < s.grafts.size(); i++) {
            InsideState.Graft g = s.grafts.get(i);
            int[] at = g.at();
            out[i * 3] = at[0];
            out[i * 3 + 1] = at[1];
            out[i * 3 + 2] = g.radius();
        }
        return out;
    }

    /** Everyone's copy, when it changed (or {@code force}). */
    public static void syncAll(MinecraftServer server, boolean force) {
        InsideState s = InsideState.of(server);
        long h = s.grafts.size() * 1299709L + onRing(server, 2).size() * 15485863L + onRing(server, 3).size() * 32452843L
                + (s.spokeAt >= 0 ? 7 : 0) + (s.twoSpokeAt >= 0 ? 11 : 0);
        for (RingProgress g : new RingProgress[] {s.progress, s.stacks, s.three}) {
            h = h * 31 + g.cleanMask() * 31L + g.eyeMask() * 997L + g.lit() * 7919L + (g.spokeOpen ? 1 : 0) + insideCount(server) * 104729L;
            for (double b : g.battery) h = h * 13 + (long) (b * 20);
        }
        if (!force && h == sentHash) return;
        sentHash = h;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p, 0);
    }

    // ---- events -----------------------------------------------------------------------------------------------------

    /** The rings' layouts are rolled from the world's seed (G1A): set before any of their chunks are made. */
    @SubscribeEvent
    public static void onAboutToStart(net.minecraftforge.event.server.ServerAboutToStartEvent event) {
        com.jams.relicforge.core.archivist.inside.layout.RingLayouts.seed(event.getServer().getWorldData().worldGenOptions().seed());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MARKED.clear();
        ON_PAD.clear();
        SHOWN.clear();
        shownClean = -1;
        Hazards.clear();
        Flesh.clear();
        sentHash = Long.MIN_VALUE;
        leaveAt = -1;
        InsideWork.clear();
        Stacks.clear();
        Scriptorium.clear();
        Chamber.clear();
        FELL.clear();
        BACK.clear();
        InsideState.of(event.getServer()).publish();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, 0);
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && in(level)) InsideWork.loaded(level, event.getChunk().getPos());
    }

    /** Its body can't be broken; taken ground grafted on, and what players built, can. */
    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !in(level)) return;
        if (event.getPlayer() != null && event.getPlayer().isCreative()) return;
        if (!InsideWork.breakable(level.getServer(), event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !in(level)) return;
        event.getAffectedBlocks().removeIf(pos -> !InsideWork.breakable(level.getServer(), pos));
    }

    /** Dying in here drops most of the Font you carried where you fell, as motes for your friends (I10A). */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !in(p.level())) return;
        MinecraftServer server = p.server;
        double have = Beyond.share(server, p.getUUID()), drop = have * InsideRules.DEATH_DROP;
        MARKED.remove(p.getUUID());
        if (heartOn(server)) FELL.put(p.getUUID(), p.getX());
        if (drop <= 0) return;
        ArchivistState.addShare(server, p.getUUID(), (float) -drop);
        int n = Math.max(1, (int) Math.round(drop / InsideRules.MOTE));
        for (int i = 0; i < n; i++) {
            double a = i * 2.39996, rr = 0.6 + 0.35 * i;
            FontMote.share(p.serverLevel(), p.getX() + Math.cos(a) * rr, p.getY() + 1, p.getZ() + Math.sin(a) * rr, (float) (drop / n));
        }
        Beyond.sync(p);
    }

    /** Who died inside while the Heart was fought in its chamber, and where along the ring they fell (x). */
    private static final Map<UUID, Double> FELL = new HashMap<>();
    /** Respawned and waiting a tick to be carried back to ring three's lift. */
    private static final Map<UUID, Double> BACK = new HashMap<>();

    /** Dying in the Heart's fight doesn't send you home: you come round on ring three, by its lift into the chamber. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.isEndConquered()) return;
        Double x = FELL.remove(p.getUUID());
        if (x != null) BACK.put(p.getUUID(), x);
    }

    /** Those who fell in the Heart's fight, set back down by ring three's nearest great eye (a tick after respawning). */
    static void bringBack(MinecraftServer server) {
        if (BACK.isEmpty()) return;
        boolean on = heartOn(server);
        ServerLevel level = level(server);
        for (Map.Entry<UUID, Double> e : new ArrayList<>(BACK.entrySet())) {
            BACK.remove(e.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (!on || level == null || p == null || !p.isAlive() || in(p.level())) continue;
            Vec3 at = socketNear(e.getValue());
            level.getChunk((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4);
            if (!DimensionTravel.send(p, LEVEL, at, 0f)) continue;
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, false));
            level.playSound(null, BlockPos.containing(at), ArchivistSounds.HEARTBEAT, SoundSource.AMBIENT, 2f, 0.4f);
            sync(p, 40);
        }
    }

    /** Whether the Heart's fight stands open in its chamber (the lift runs, the Heart not yet broken) in the Return. */
    static boolean heartOn(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        return Chamber.running(s) && s.heart.form != com.jams.relicforge.core.archivist.inside.HeartProgress.WON
                && ArchivistState.of(server).stage() == Stage.RETURN;
    }

    /** Ring three's great eye (where its lift rises) nearest ring position {@code x}, a little over the page. */
    static Vec3 socketNear(double x) {
        Vec3 best = null;
        double far = Double.MAX_VALUE;
        for (int d = 0; d < com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.DISTRICTS; d++) {
            Feature f = com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.feature(Kind.SOCKET, d, 0);
            double sx = Scriptorium.nearestCopy(f.r() + 0.5, x);
            if (Math.abs(sx - x) < far) {
                far = Math.abs(sx - x);
                best = new Vec3(sx, com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.STAND + 0.5, Bands.THREE_Z + f.z() + 0.5);
            }
        }
        return best;
    }

    /** The fight ended (or never began): ring one is as it was, and nobody stays inside. */
    @SubscribeEvent
    public static void onStage(ArchivistStageEvent event) {
        MinecraftServer server = event.server();
        if (event.to() == Stage.RETURN) return;
        if (event.to() == Stage.AFTERMATH || !event.to().fighting()) {
            for (ServerPlayer p : players(server)) putBack(p);
            InsideState s = InsideState.of(server);
            s.reset();
            s.publish();
            ServerLevel level = level(server);
            if (level != null) {
                for (int d = 0; d < RingPlan.DISTRICTS; d++) InsideWork.restampDistrict(level, d);
                for (int d = 0; d < com.jams.relicforge.core.archivist.inside.StacksPlan.DISTRICTS; d++) InsideWork.restampDistrictTwo(level, d);
                for (int d = 0; d < com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.DISTRICTS; d++) InsideWork.restampDistrictThree(level, d);
                for (Feature f : com.jams.relicforge.core.archivist.inside.ScriptoriumPlan.features()) InsideWork.restampThree(level, f);
                HeartFight.clear(level);
                HeartFight.refresh(level, s);
            }
            syncAll(server, true);
        }
    }

    /** Players riding up, who are mid-air in the overworld: not ours to judge. Players in here, within the walls. */
    static boolean inBand(Entity e) {
        return Math.abs(e.getZ()) < RingPlan.HALF + RingPlan.WALL_THICK;
    }

    /** Everyone inside within {@code range} of (x, z) by the ring (round the seam too). */
    public static List<ServerPlayer> near(ServerLevel level, double x, double z, double range) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            int len = Bands.len(Bands.ring(z));
            double px = p.getX() + Math.round((x - p.getX()) / len) * (double) len;
            if (Math.hypot(px - x, p.getZ() - z) <= range) out.add(p);
        }
        return out;
    }

    static AABB around(BlockPos pos, double r) {
        return new AABB(pos).inflate(r);
    }
}
