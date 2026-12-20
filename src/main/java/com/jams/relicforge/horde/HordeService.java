package com.jams.relicforge.horde;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CityOutbreak;
import net.minecraft.world.level.levelgen.Heightmap;
import com.jams.relicforge.core.horde.CityField;
import com.jams.relicforge.core.horde.Horde;
import com.jams.relicforge.core.horde.HordeDirector;
import com.jams.relicforge.core.horde.HordeTuning;
import com.jams.relicforge.core.horde.HordeWire;
import com.jams.relicforge.core.horde.WallBreaker;
import com.jams.relicforge.network.HordePacket;
import com.jams.relicforge.network.FarCrowdPacket;
import com.jams.relicforge.network.ModNetwork;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.entity.BloomedProxy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the horde (outbreak brief B, core.horde.HordeDirector) in a level that has one: a Bloom city while a player is
 * within its pursuit reach ({@link CityHorde}: started and stopped by itself, counts kept in {@link CityHordeData}), or
 * the test yard ({@code /relicforge testbench horde}). A level without one costs nothing.
 *
 * <p>Each tick: the director moves the three tiers; arrows and gunshots ({@link #shot}) hit flow-tier agents through
 * its spatial hash; crowd pushes strain weak blocks (glass, wooden doors, fences) until they give, never in a settled
 * chunk; the bodies nearest players get hit proxies ({@link BloomedProxy}: invisible hitboxes, so whatever is written
 * against entities reaches them), the elite strains near players become full Bloomed for their signature moves and go
 * back when they lose interest (horde rework W4); and each player gets a snapshot of the crowd round them
 * ({@link HordePacket}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HordeService {
    private HordeService() {}

    public static final String TAG = "relicforge_horde";
    /** A Bloomed with this tag is left as it is by a running horde (test bodies: {@code /relicforge bloomed ...}). */
    public static final String KEEP = "relicforge_keep";
    private static final Map<ResourceKey<Level>, Instance> LEVELS = new HashMap<>();
    /** Hordes started so far, from a start no two server runs share (a client may outlive a server). */
    private static int EPOCHS = (int) (System.nanoTime() >>> 8) & 0xFFFFF;

    /**
     * How the Bloom senses a player now (N2): a multiplier on how far it sees them (crouched half, sprinting half again,
     * in the dark at night 0.6 unless they hold a light), and how far their steps carry (sprint 10, walk 5, crouch 1.5,
     * standing still none).
     */
    public static float[] sense(net.minecraft.world.entity.player.Player p) {
        double moved = Math.hypot(p.getX() - p.xo, p.getZ() - p.zo);
        float sight = p.isCrouching() ? 0.5f : p.isSprinting() ? 1.5f : 1f;
        if (p.level() instanceof ServerLevel sl && night(sl)) {
            boolean lit = lightOf(p.getMainHandItem()) > 0 || lightOf(p.getOffhandItem()) > 0
                    || sl.getMaxLocalRawBrightness(p.blockPosition()) >= 10;
            if (!lit) sight *= 0.6f;
        }
        float hear = moved < 0.02 ? 0f : p.isCrouching() ? 1.5f : p.isSprinting() ? 10f : 5f;
        return new float[]{sight, hear};
    }

    private static int lightOf(net.minecraft.world.item.ItemStack st) {
        return st.getItem() instanceof net.minecraft.world.item.BlockItem bi ? bi.getBlock().defaultBlockState().getLightEmission() : 0;
    }

    /** Whether the Bloom runs as by night here now: it is night, or a horde test yard keeps it night. */
    public static boolean night(ServerLevel level) {
        Instance in = get(level);
        return level.isNight() || (in != null && in.alwaysNight);
    }

    /** Whether the test yard's crowd runs here and {@code pos} is in it (thread E: the Bloomed break glass there too). */
    public static boolean inYard(ServerLevel level, net.minecraft.core.BlockPos pos) {
        Instance in = LEVELS.get(level.dimension());
        return in != null && !in.cityMode && in.bounds.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    /** A melee swing at a crowd body (HordeStrikePacket). */
    public static void strike(ServerPlayer p, int agentId) {
        if (!(p.level() instanceof ServerLevel sl)) return;
        Instance in = get(sl);
        if (in != null) in.strike(p, agentId);
    }

    public static Instance get(ServerLevel level) {
        return LEVELS.get(level.dimension());
    }

    /** Starts (or replaces) the horde in a level over the nav band [minY, maxY]; {@code bounds} limits it (null: anywhere). */
    public static Instance start(ServerLevel level, int minY, int maxY, AABB bounds) {
        return start(level, minY, maxY, bounds, null);
    }

    /** As above with the crowd's seed fixed (the benchmark, so every run is the same crowd); null: from the level seed. */
    public static Instance start(ServerLevel level, int minY, int maxY, AABB bounds, Long seed) {
        stop(level);
        Instance in = new Instance(level, minY, maxY, bounds, false, seed);
        LEVELS.put(level.dimension(), in);
        return in;
    }

    public static void stop(ServerLevel level) {
        Instance in = LEVELS.remove(level.dimension());
        if (in == null) return;
        // R1: the far crowd it drew goes with it (a client kept a stopped yard's cells while another horde's packets came).
        for (UUID u : in.viewers.keySet()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(u);
            if (p != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), FarCrowdPacket.stopped(in.epoch));
        }
        in.fights.releaseAll();
        in.dropProxies();
        if (in.cityMode) {
            // Everything goes back into the count: the elites near nobody, then the walking crowd.
            for (Mob z : in.elites) {
                if (z.isAlive()) in.city().add(CityField.keyAt(z.getX(), z.getZ()), 1);
                z.discard();
            }
            in.elites.clear();
            in.data.capture(in);
            in.data.live = null;
        } else {
            for (Mob z : in.elites) z.discard();
        }
        if (in.yard != null) in.yard.restore();
        in.stopped = true;
    }

    /** Starts the city horde in a level (its saved counts loaded): calm senses, no bounds but the city's reach. */
    public static Instance startCity(ServerLevel level) {
        stop(level);
        int sea = level.getSeaLevel();
        Instance in = new Instance(level, Math.max(level.getMinBuildHeight(), sea - 48),
                Math.min(level.getMaxBuildHeight() - 1, sea + 112), null, true);
        LEVELS.put(level.dimension(), in);
        return in;
    }

    /** Whether a city horde should run here now: the Bloom holds cities this season and a player stands in or by one. */
    static boolean cityWanted(ServerLevel level) {
        if (!CityBiomes.exist(level.getServer()) || !CityOutbreak.present(level.getServer())) return false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            for (int k = 0; k <= 8; k++) {
                double a = k * Math.PI / 4, d = k == 0 ? 0 : 96;
                int x = (int) (p.getX() + Math.cos(a) * d), z = (int) (p.getZ() + Math.sin(a) * d);
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
                if (CityBiomes.city(level, at)) return true;
            }
        }
        return false;
    }

    /**
     * A gun's round from {@code eye} toward {@code end}: hits the first flow-tier agent on the line, if it is nearer
     * than {@code maxDist}. Returns the distance it stopped at, or -1 when it met none.
     */
    public static double shot(ServerLevel level, Vec3 eye, Vec3 end, double maxDist, double damage) {
        return shot(level, eye, end, maxDist, damage, null);
    }

    /**
     * As above, from {@code shooter} (the kill is theirs: loot, XP). The round lands where it meets the body (W5: head,
     * trunk, a limb), and pushes it back a little.
     */
    public static double shot(ServerLevel level, Vec3 eye, Vec3 end, double maxDist, double damage, @javax.annotation.Nullable ServerPlayer shooter) {
        Instance in = get(level);
        if (in == null) return -1;
        Vec3 d = end.subtract(eye);
        double len = Math.min(d.length(), maxDist);
        double[] at = in.hitAt;
        int id = in.director.horde.raycast(eye.x, eye.y, eye.z, d.x, d.y, d.z, len, at);
        if (id < 0) return -1;
        double dist = Math.sqrt((at[0] - eye.x) * (at[0] - eye.x) + (at[1] - eye.y) * (at[1] - eye.y) + (at[2] - eye.z) * (at[2] - eye.z));
        double dl = Math.max(1e-6, d.length());
        Horde h = in.director.horde;
        h.blow(com.jams.relicforge.core.gore.WoundStyle.BULLET.ordinal(), com.jams.relicforge.core.gore.WoundFamily.PIERCE.ordinal());
        if (!h.hurtAt(id, (float) damage, at[0], at[1], at[2], d.x / dl, d.z / dl, in.indexOf(shooter), com.jams.relicforge.core.horde.Combat.SHOT))
            h.knock(id, d.x / dl, d.z / dl, 0.3);
        return Math.min(len, dist);
    }

    /**
     * Area damage on crowd bodies (W5): every body within {@code radius} of a point takes {@code amount}, struck in the
     * chest and pushed away from the centre; a kill is {@code player}'s (null: nobody's). Returns how many were hit. No
     * allocation (relic areas call it on every pulse).
     */
    public static int hurtArea(ServerLevel level, double x, double y, double z, double radius, float amount,
                               @javax.annotation.Nullable ServerPlayer player) {
        Instance in = get(level);
        if (in == null || amount <= 0 || in.director.horde.size() == 0) return 0;
        Horde h = in.director.horde;
        int n = h.forNear(x, y, z, radius, in.areaIds);
        int who = in.indexOf(player);
        for (int k = 0; k < n; k++) {
            int i = h.index(in.areaIds[k]);
            if (i < 0) continue;
            double dx = h.x(i) - x, dz = h.z(i) - z, l = Math.sqrt(dx * dx + dz * dz);
            if (l > 1e-3) { dx /= l; dz /= l; }
            if (!h.hurtAt(in.areaIds[k], amount, h.x(i), h.y(i) + 1.2, h.z(i), dx, dz, who, com.jams.relicforge.core.horde.Combat.OTHER))
                h.knock(in.areaIds[k], dx, dz, 0.4);
        }
        return n;
    }

    /** A ray of damage (a beam, a lance): the first crowd body on the line takes it where it meets. True on a hit. */
    public static boolean hurtRay(ServerLevel level, Vec3 from, Vec3 to, float amount, @javax.annotation.Nullable ServerPlayer player) {
        Instance in = get(level);
        if (in == null || amount <= 0) return false;
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-6) return false;
        double[] at = in.hitAt;
        int id = in.director.horde.raycast(from.x, from.y, from.z, d.x, d.y, d.z, len, at);
        if (id < 0) return false;
        in.director.horde.blow(com.jams.relicforge.core.gore.WoundStyle.BORE.ordinal(), 0);
        in.director.horde.hurtAt(id, amount, at[0], at[1], at[2], d.x / len, d.z / len, in.indexOf(player), com.jams.relicforge.core.horde.Combat.SHOT);
        return true;
    }

    /** A loud thing happened (a gunshot, a blast): crowds within {@code radius} come to it. */
    public static void noise(ServerLevel level, double x, double y, double z, double radius, float strength) {
        noise(level, x, y, z, radius, strength, false);
    }

    /**
     * As above; {@code bloom}: a sound the Bloom made itself (a cry, a move, glass it broke), counting a quarter toward
     * the district's alert and never toward a horde (N4, N6). Full Bloomed with no prey that it reaches go to see (N1).
     */
    public static void noise(ServerLevel level, double x, double y, double z, double radius, float strength, boolean bloom) {
        com.jams.relicforge.bloom.dress.DistrictAlert.heard(level, x, y, z, radius, strength, bloom); // thread G: the district's alert, its calls
        double reach = radius * strength;
        if (reach > 1) {
            Vec3 at = new Vec3(x, y + 0.5, z);
            for (BloomedFacsimile b : level.getEntitiesOfClass(BloomedFacsimile.class, new AABB(at, at).inflate(reach, 16, reach),
                    b -> b.isAlive() && b.getTarget() == null)) {
                double d = b.position().distanceTo(at);
                if (d > reach) continue;
                // Walls muffle: past half its reach a noise needs a clear way to the ear.
                if (d > reach * 0.5) {
                    var hit = level.clip(new net.minecraft.world.level.ClipContext(b.getEyePosition(), at,
                            net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, b));
                    if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
                }
                b.alertTo(x, z, 600);
            }
        }
        com.jams.relicforge.bloom.moves.BloomEars.heard(level, x, y, z, radius, strength); // thread E: Pod Volley, the Blind
        Instance in = get(level);
        if (in != null) in.director.noise(x, y, z, radius, strength, 80);
    }

    // ------------------------------------------------------------------------------------------ events

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        Instance in = LEVELS.get(level.dimension());
        if (level.getGameTime() % 100 == 17) {
            // Cities start their horde by themselves and let it go once everyone has been gone a minute.
            if (in == null) {
                if (cityWanted(level)) in = startCity(level);
            } else if (in.cityMode) {
                boolean near = CityOutbreak.present(level.getServer()) && (in.cityHorde.anyoneNear(in.players) || cityWanted(level));
                in.idle = near ? 0 : in.idle + 100;
                if (in.idle >= 1200) { stop(level); in = null; }
            }
        }
        if (in != null && in.level == level) in.tick();
    }

    /**
     * A Bloomed coming into a level whose horde runs (R9): an elite saved with its chunk comes back under the horde
     * (so it can be handed back); any other Bloomed that isn't a thrall, named or kept becomes a crowd agent where it
     * stands (next tick: an entity can't be taken away while it joins).
     */
    @SubscribeEvent
    public static void joined(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof BloomedFacsimile b)) return;
        Instance in = LEVELS.get(level.dimension());
        if (in == null) return;
        if (HordeDirector.eliteKind(b.bodySeed())) {
            if (b.getTags().contains(TAG) && !in.elites.contains(b)) in.elites.add(b);
            return;
        }
        if (b.isThrall() || b.hasCustomName() || b.getTags().contains(KEEP)) return;
        in.toAgents.add(b);
    }

    // ------------------------------------------------------------------------------------------ hit proxies (W4)

    private static Instance of(BloomedProxy p) {
        return p.level() instanceof ServerLevel sl ? LEVELS.get(sl.dimension()) : null;
    }

    /** Whether a proxy still stands for a live agent of a running horde (else blows pass it by). */
    public static boolean proxyReady(BloomedProxy p) {
        Instance in = of(p);
        return in != null && p.hordeId() != 0 && in.director.horde.index(p.hordeId()) >= 0 && in.proxyOf(p.hordeId()) == p;
    }

    /** What a proxy took (vanilla's hurt: armour, enchantments, effects already applied) goes on to its agent. */
    public static void proxyHurt(BloomedProxy p, net.minecraft.world.damagesource.DamageSource src, float taken, boolean killing, float overkill) {
        Instance in = of(p);
        if (in != null) in.proxyHurt(p, src, taken, killing, overkill);
    }

    /** A proxy's vanilla death (loot, XP and the death event went that way): its agent goes, paid for. */
    public static void proxyDied(BloomedProxy p, net.minecraft.world.damagesource.DamageSource src) {
        Instance in = of(p);
        if (in != null) in.proxyDied(p, src);
    }

    /** Knockback a proxy took becomes its agent's knock (strength, the way it is thrown). */
    public static void proxyKnocked(BloomedProxy p, double strength, double dx, double dz) {
        Instance in = of(p);
        if (in == null || p.hordeId() == 0) return;
        in.director.horde.knock(p.hordeId(), dx, dz, strength * 2.5);
    }

    @SubscribeEvent
    public static void saving(LevelEvent.Save e) {
        if (e.getLevel() instanceof ServerLevel level) {
            Instance in = LEVELS.get(level.dimension());
            if (in != null && in.cityMode) in.data.setDirty();
        }
    }

    @SubscribeEvent
    public static void changed(BlockEvent.NeighborNotifyEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        Instance in = LEVELS.get(level.dimension());
        // Only edits that change what bodies can stand in rebuild the nav (leaves, fluids, crops never do).
        if (in != null) in.director.nav.blockChanged(e.getPos().getX(), e.getPos().getY(), e.getPos().getZ(), e.getState().blocksMotion(),
                LevelTerrain.partial(e.getState()));
    }

    @SubscribeEvent
    public static void blast(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        Instance in = LEVELS.get(level.dimension());
        if (in == null) return;
        for (BlockPos p : e.getAffectedBlocks()) in.director.nav.blockChanged(p.getX(), p.getY(), p.getZ());
        Vec3 c = e.getExplosion().getPosition();
        in.director.noise(c.x, c.y, c.z, 96, 1f, 100);
        // A player's blast (their TNT, their relic) is their kill.
        net.minecraft.world.entity.LivingEntity by = e.getExplosion().getIndirectSourceEntity();
        int who = in.indexOf(by instanceof ServerPlayer sp ? sp : null);
        Horde h = in.director.horde;
        int n = h.forNear(c.x, c.y, c.z, 5, in.areaIds);
        for (int k = 0; k < n; k++) {
            int i = h.index(in.areaIds[k]);
            if (i < 0) continue;
            double d = Math.sqrt((h.x(i) - c.x) * (h.x(i) - c.x) + (h.z(i) - c.z) * (h.z(i) - c.z));
            h.blow(0, com.jams.relicforge.core.gore.WoundFamily.BLAST.ordinal());
            h.hurtBlast(in.areaIds[k], (float) (30 * Math.max(0.3, 1 - d / 6)), c.x, c.y, c.z, who);
        }
    }

    /** A test yard still running when the server stops is taken down first (its blocks put back). */
    @SubscribeEvent
    public static void stopping(net.minecraftforge.event.server.ServerStoppingEvent e) {
        for (ServerLevel level : e.getServer().getAllLevels()) {
            Instance in = LEVELS.get(level.dimension());
            if (in != null && in.yard != null) stop(level);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) {
            Instance in = LEVELS.get(level.dimension());
            if (in != null && in.cityMode) stop(level);
            LEVELS.remove(level.dimension());
        }
    }

    // ------------------------------------------------------------------------------------------ one level

    public static final class Instance implements HordeDirector.Host, com.jams.relicforge.core.horde.Combat.Host {
        /** PerfProbe sections (W4): the proxies' tick and assignment; elites made and handed back (and saved ones taken in). */
        static final int PROXIES = com.jams.relicforge.core.perf.PerfProbe.section("horde.proxies");
        static final int ELITES = com.jams.relicforge.core.perf.PerfProbe.section("horde.elites");
        final ServerLevel level;
        final LevelTerrain terrain;
        public final HordeDirector director;
        final AABB bounds;
        /** Elites out now (full Bloomed of the elite strains, W4). */
        final List<BloomedFacsimile> elites = new ArrayList<>();
        /** Elite entity id -> tick it last had a target (or was made). */
        private final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap eliteSeen = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        /** Bloomed that came into the level to be made agents (R9). */
        final List<BloomedFacsimile> toAgents = new ArrayList<>();
        // Hit proxies: by agent id, the idle pool (with the tick each went idle), the assignment pass.
        private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<BloomedProxy> proxies = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
        private final java.util.ArrayDeque<BloomedProxy> idleProxies = new java.util.ArrayDeque<>();
        private final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap idleSince = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        private final com.jams.relicforge.core.horde.ProxyAssign assign = new com.jams.relicforge.core.horde.ProxyAssign();
        /** The proxies in use, packed (the tick walks this, no iterator). */
        private BloomedProxy[] active = new BloomedProxy[64];
        private int activeN;
        /** Stats: proxies made, reassigned from the pool, let go; elites made/back are the director's. */
        long proxiesMade, proxiesReused, proxiesReleased, proxyKills, eliteDemotes;
        /** Server ns spent on proxies and elites, last 400 ticks (W4 budget: 0.15 ms a player with 48 proxies). */
        final long[] proxyNs = new long[400];
        final WallBreaker breaker = new WallBreaker();
        private final Map<UUID, Viewer> viewers = new HashMap<>();
        private final HordeWire wire = new HordeWire();
        // Stats: whole tick cost (director + hits + entities + network), last 400 ticks.
        final long[] ticks = new long[400];
        int tick, kills, broken;
        /** Which horde this is, for the client (HordePacket): ids and ticks start over with every new one. */
        final int epoch = ++EPOCHS;
        public boolean alwaysNight;
        /** The nav band (stands in [min + 1, max]; far figures stand within it too). */
        public int terrainMinY() { return terrain.minY(); }

        public int terrainMaxY() { return terrain.maxY(); }

        /** The test yard this horde runs in (put back when it stops), or null. */
        public HordeYard.Restore yard;
        /** A Bloom city's horde (calm senses, counts from {@link CityHordeData}); false for the test yard. */
        final boolean cityMode;
        final CityHordeData data;
        final CityHorde cityHorde;
        boolean stopped;
        int idle;
        // Players this tick.
        final List<ServerPlayer> players = new ArrayList<>();
        private double[] xyz = new double[12];
        /** Per player: last x, z and eased velocity x, z (blocks a tick). */
        private final Map<UUID, double[]> motion = new HashMap<>();
        // Fighting (W5): scratch for hit points and area hits, the players' keys this tick, deaths waiting on loot.
        final double[] hitAt = new double[3];
        final int[] areaIds = new int[512];
        private int[] keys = new int[8];
        private boolean[] hittable = new boolean[8];
        final HordeFights fights = new HordeFights(this);

        Instance(ServerLevel level, int minY, int maxY, AABB bounds) {
            this(level, minY, maxY, bounds, false);
        }

        Instance(ServerLevel level, int minY, int maxY, AABB bounds, boolean cityMode) {
            this(level, minY, maxY, bounds, cityMode, null);
        }

        Instance(ServerLevel level, int minY, int maxY, AABB bounds, boolean cityMode, Long seed) {
            this.level = level;
            this.terrain = new LevelTerrain(level, minY, maxY);
            this.bounds = bounds;
            HordeTuning tune = new HordeTuning();
            tune.localCap = com.jams.relicforge.config.ServerConfig.hordeWalkingCap();
            tune.figureView = com.jams.relicforge.config.ServerConfig.hordeFigureView();
            this.director = new HordeDirector(terrain, tune, this, seed != null ? seed : level.getSeed() ^ 0x48_4F_52_44_45L);
            director.horde.combat().setHost(this);
            this.cityMode = cityMode;
            if (cityMode) {
                data = CityHordeData.of(level);
                data.into(director.city);
                data.live = this;
                director.setCalm(true);
                cityHorde = new CityHorde(this);
            } else {
                data = null;
                cityHorde = null;
            }
        }

        public CityField city() {
            return director.city;
        }

        void tick() {
            long t0 = System.nanoTime();
            tick++;
            terrain.forget();
            players.clear();
            for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.isAlive()) players.add(p);
            if (xyz.length < players.size() * 3) xyz = new double[players.size() * 6];
            for (int i = 0; i < players.size(); i++) {
                ServerPlayer p = players.get(i);
                xyz[i * 3] = p.getX(); xyz[i * 3 + 1] = p.getY(); xyz[i * 3 + 2] = p.getZ();
            }
            director.setPlayers(xyz, players.size());
            for (int i = 0; i < players.size(); i++) {
                net.minecraft.world.phys.Vec3 look = players.get(i).getLookAngle();
                director.setLook(i, look.x, look.z);
            }
            for (int i = 0; i < players.size(); i++) {
                ServerPlayer p = players.get(i);
                // Server players' motion isn't kept: velocity from how far they moved, eased over ~10 ticks.
                double[] v = motion.computeIfAbsent(p.getUUID(), u -> new double[]{p.getX(), p.getZ(), 0, 0});
                double mx = p.getX() - v[0], mz = p.getZ() - v[1];
                if (mx * mx + mz * mz > 64) { mx = 0; mz = 0; } // a teleport
                v[2] = v[2] * 0.8 + mx * 0.2;
                v[3] = v[3] * 0.8 + mz * 0.2;
                v[0] = p.getX();
                v[1] = p.getZ();
                float[] sn = sense(p);
                director.setSense(i, sn[0], sn[1]);
            }
            if (tick % 200 == 0) motion.keySet().removeIf(u -> players.stream().noneMatch(p -> p.getUUID().equals(u)));
            if (cityMode) {
                cityHorde.tick(tick, players);
                if (tick % 600 == 0) data.setDirty();
            }
            // Who may be hit (creative players are chased, never struck), keyed so a shifted list drops stale holds.
            int np = players.size();
            if (keys.length < np) { keys = new int[np * 2]; hittable = new boolean[np * 2]; }
            for (int i = 0; i < np; i++) { keys[i] = players.get(i).getId(); hittable[i] = !players.get(i).isCreative(); }
            director.horde.combat().setPlayers(np, keys, hittable);
            fights.beginTick();
            director.setTime(level.getGameTime());
            director.tick(alwaysNight || level.isNight() ? 1 : 0);
            arrows();
            fights.burns();
            Horde h = director.horde;
            h.drainDeaths(fights.deaths);
            fights.endTick();
            h.drainPushes(this::pushed);
            breaker.tick();
            long tp = System.nanoTime();
            proxies();
            long tpe = System.nanoTime() - tp;
            agentsFromSaved();
            if (tick % 20 == 0) elitesBack();
            long tel = System.nanoTime() - tp - tpe;
            proxyNs[tick % proxyNs.length] = tpe + tel;
            send();
            long dt = System.nanoTime() - t0;
            ticks[tick % ticks.length] = dt;
            com.jams.relicforge.core.perf.PerfProbe probe = com.jams.relicforge.core.perf.PerfProbe.SERVER;
            if (probe.enabled()) { // the horde benchmark (W0): the director's own split, and this whole tick
                probe.add(com.jams.relicforge.core.perf.BenchSections.HORDE_NAV, director.nsNav);
                probe.add(com.jams.relicforge.core.perf.BenchSections.HORDE_FIELD, director.nsField);
                probe.add(com.jams.relicforge.core.perf.BenchSections.HORDE_CROWD, director.nsHorde);
                probe.add(com.jams.relicforge.core.perf.BenchSections.HORDE_TIERS, director.nsTiers);
                probe.add(com.jams.relicforge.core.perf.BenchSections.HORDE_INSTANCE, dt);
                probe.add(PROXIES, tpe);
                probe.add(ELITES, tel + director.nsElites);
            }
        }

        /** Real entities this horde has out: elites and hit proxies in use (the benchmark counts them). */
        public int liveCount() {
            return elites.size() + proxies.size();
        }

        public int eliteCount() {
            return elites.size();
        }

        public int proxyCount() {
            return proxies.size();
        }

        /** Crowd bodies killed in this horde's life, however they died. */
        public int kills() {
            return kills;
        }

        // Arrows in flight hit flow-tier agents they pass through.
        private void arrows() {
            if (director.horde.size() == 0) return;
            for (ServerPlayer p : players) {
                for (AbstractArrow a : level.getEntitiesOfClass(AbstractArrow.class, p.getBoundingBox().inflate(96),
                        a -> a.isAlive() && a.getDeltaMovement().lengthSqr() > 0.01)) {
                    Vec3 v = a.getDeltaMovement();
                    int id = director.horde.raycast(a.getX(), a.getY(), a.getZ(), v.x, v.y, v.z, v.length(), hitAt);
                    if (id < 0) continue;
                    double l = Math.max(1e-6, v.length());
                    int who = indexOf(a.getOwner() instanceof ServerPlayer sp ? sp : null);
                    director.horde.blow(com.jams.relicforge.core.gore.WoundStyle.ARROW.ordinal(), com.jams.relicforge.core.gore.WoundFamily.PIERCE.ordinal());
                    if (!director.horde.hurtAt(id, (float) (a.getBaseDamage() * v.length()), hitAt[0], hitAt[1], hitAt[2], v.x / l, v.z / l,
                            who, com.jams.relicforge.core.horde.Combat.SHOT))
                        director.horde.knock(id, v.x / l, v.z / l, 0.3 + a.getKnockback() * 0.5);
                    a.discard();
                }
            }
        }

        private void pushed(int x, int y, int z, int agents) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos pos = new BlockPos(x, y + dy, z);
                BlockState s = level.getBlockState(pos);
                if (!weak(s)) continue;
                if (cityMode && !CityBiomes.city(level, pos)) continue; // out on a pursuit, it climbs but breaks nothing
                if (com.jams.relicforge.realm.PlacedBlocks.get(level).settled(pos)) continue; // Q6 A: settled holds
                if (!breaker.push(x, y + dy, z, agents, s.is(com.jams.relicforge.registry.ModBlocks.BARRICADE_BOARDS.get()) ? 360 : 120)) continue;
                if (!com.jams.relicforge.cast.Casters.mayEdit(level, null, pos, null)) continue;
                level.destroyBlock(pos, false);
                broken++;
                director.noise(x, y, z, 32, 0.4f, 40); // breaking glass draws more
            }
        }

        public static boolean weak(BlockState s) {
            return s.getSoundType() == SoundType.GLASS || s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS)
                    || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.LEAVES) || s.is(BlockTags.WOOL)
                    || s.is(com.jams.relicforge.registry.ModBlocks.BARRICADE_BOARDS.get());   // thread D: boards hold longer (pushed)
        }

        // ---------------------------------------------------------------- entity tier: elites (W4)

        @Override
        public boolean standOk(int x, int y, int z, boolean night) {
            // By day the city keeps its crowd in the dark: a body appears under a roof, but for the odd wanderer.
            if (!cityMode || night) return true;
            return !level.canSeeSky(new BlockPos(x, y + 1, z)) || level.random.nextFloat() < 0.1f;
        }

        @Override
        public boolean unseen(int x, int y, int z) {
            // In front of a player (within about 70 degrees of where they look) with nothing solid between: seen.
            if (!cityMode) return true;
            Vec3 head = new Vec3(x + 0.5, y + 1.6, z + 0.5);
            for (ServerPlayer p : players) {
                Vec3 eye = p.getEyePosition();
                Vec3 to = head.subtract(eye);
                double len = to.length();
                if (len > 130 || len < 1e-3) continue;
                if (p.getLookAngle().dot(to) / len < 0.34) continue;
                var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, head, net.minecraft.world.level.ClipContext.Block.VISUAL,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, p));
                if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return false;
            }
            return true;
        }

        /**
         * An elite: a full Bloomed of the agent's seed with its health share and lost parts, hunting player p if it was.
         * Until entities draw from the same bake as the crowd (W7) it is only made out of every player's sight or
         * {@link HordeTuning#eliteUnseen} blocks or more from them, so nobody watches the body change.
         */
        @Override
        public boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
            if (!unseen((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)) && nearestPlayer(x, z) < director.tune.eliteUnseen)
                return false;
            BloomedFacsimile zb = com.jams.relicforge.registry.ModEntities.BLOOMED.get().create(level);
            if (zb == null) return false;
            float yaw = Float.isNaN(face) ? (float) Math.floorMod(seed, 360) : (float) Math.toDegrees(face) - 90f;
            zb.moveTo(x, y, z, yaw, 0);
            zb.setYHeadRot(yaw);
            zb.setYBodyRot(yaw);
            // Never made inside a block (a body high on a heap, or a stand the world has since filled): the push out
            // of a wall throws an entity about. It stays an agent and tries again next pass.
            if (!level.noCollision(zb, zb.getBoundingBox()) && !freeSpot(zb, x, y, z)) { zb.discard(); return false; }
            zb.addTag(TAG);
            zb.getPersistentData().putLong("rfHordeSeed", seed);
            zb.setPersistenceRequired();
            zb.bloom(seed);
            float share = Math.min(1f, hp / director.tune.health);
            zb.setHealth(Math.max(1, share * zb.getMaxHealth()));
            int idx = director.horde.index(agentId);
            if (awake && player < players.size()) zb.setTarget(players.get(player)); // a sleeper wakes on its own senses
            float[] ap = idx < 0 ? null : director.horde.alertPoint(idx);
            if (ap != null) zb.alertTo(ap[0], ap[1], 300);
            zb.setHordeId(agentId);
            if (!level.addFreshEntity(zb)) return false;
            elites.add(zb);
            eliteSeen.put(zb.getId(), tick);
            return true;
        }

        @Override
        public int elitesNear(int player) {
            if (player >= players.size()) return 0;
            ServerPlayer p = players.get(player);
            double r = director.tune.eliteFar;
            int n = 0;
            for (Mob z : elites) if (z.isAlive() && z.distanceToSqr(p) < r * r) n++;
            return n;
        }

        @Override
        public int elites() {
            return elites.size();
        }

        private double nearestPlayer(double x, double z) {
            double best = Double.MAX_VALUE;
            for (ServerPlayer p : players) best = Math.min(best, (p.getX() - x) * (p.getX() - x) + (p.getZ() - z) * (p.getZ() - z));
            return Math.sqrt(best);
        }

        /**
         * Every 20 ticks: an elite that has had no target for {@link HordeTuning#eliteGiveUp} ticks goes back to being a
         * crowd body (out of sight, or far enough off), and one past {@link HordeTuning#eliteFar} of every player
         * always does. Dead and removed ones are forgotten.
         */
        private void elitesBack() {
            HordeTuning t = director.tune;
            for (int i = elites.size() - 1; i >= 0; i--) {
                BloomedFacsimile z = elites.get(i);
                if (z.isRemoved() || !z.isAlive() || z.level() != level) { eliteSeen.remove(z.getId()); elites.remove(i); continue; }
                if (z.getTarget() != null || !eliteSeen.containsKey(z.getId())) eliteSeen.put(z.getId(), tick);
                double far = nearestPlayer(z.getX(), z.getZ());
                boolean gone = far > t.eliteFar;
                boolean bored = tick - eliteSeen.get(z.getId()) >= t.eliteGiveUp
                        && (far >= t.eliteUnseen || unseen(z.getBlockX(), z.getBlockY(), z.getBlockZ()));
                if (!gone && !bored) continue;
                // The way its body was turned (what was drawn) and where it was going to see a noise go with it.
                float face = (float) Math.toRadians(z.yBodyRot + 90f);
                int agent = director.demote((float) z.getX(), (float) z.getY(), (float) z.getZ(), z.getPersistentData().getLong("rfHordeSeed"),
                        z.getHealth() / z.getMaxHealth() * t.health, face, z.getTarget() != null);
                double[] ap = z.alertPoint();
                if (agent >= 0 && ap != null) director.horde.setAlert(agent, ap[0], ap[1]);
                eliteSeen.remove(z.getId());
                z.discard();
                elites.remove(i);
                eliteDemotes++;
            }
        }

        /**
         * R9: Bloomed that came into the level (saved with their chunk before W4, an egg) are crowd agents now: one at
         * its spot with its seed and health share, or a count in its city cell where the nav isn't built there yet.
         */
        private void agentsFromSaved() {
            if (toAgents.isEmpty()) return;
            for (BloomedFacsimile b : toAgents) {
                if (b.isRemoved() || !b.isAlive() || b.level() != level) continue;
                long seed = b.bodySeed();
                float hp = b.getHealth() / b.getMaxHealth() * director.tune.health;
                int id = director.horde.add((float) b.getX(), (float) b.getY(), (float) b.getZ(), seed, hp);
                if (id < 0) director.city.add(CityField.keyAt(b.getX(), b.getZ()), 1);
                else {
                    director.horde.setFace(id, (float) Math.toRadians(b.yBodyRot + 90f));
                    if (b.getTarget() != null) director.horde.setState(id, Horde.CHASE);
                }
                b.discard();
                fromSaved++;
            }
            toAgents.clear();
        }

        long fromSaved;

        // ---------------------------------------------------------------- entity tier: hit proxies (W4)

        /** The proxy standing for agent {@code agentId}, or null. */
        public BloomedProxy proxyOf(int agentId) {
            return proxies.get(agentId);
        }

        /**
         * Each tick: every proxy stands where its agent stands (a heal it took goes back to the agent; every 5 ticks its
         * slows and stuns too); proxies whose agent is gone go idle. Every 2 ticks the assignment pass
         * ({@link com.jams.relicforge.core.horde.ProxyAssign}) lets go of far ones and gives the nearest bodies one,
         * from the idle pool first, making at most {@link HordeTuning#proxyNewPerTick} new entities a tick. Idle ones
         * are discarded after 40 ticks.
         */
        private void proxies() {
            Horde h = director.horde;
            boolean effects = tick % 5 == 0;
            for (int k = activeN - 1; k >= 0; k--) {
                BloomedProxy p = active[k];
                int id = p.hordeId();
                int i = h.index(id);
                if (p.isRemoved() || !p.isAlive()) { unlist(p); if (proxies.get(id) == p) { proxies.remove(id); h.setProxied(id, false); } continue; }
                if (i < 0) { idle(id); continue; }
                float healed = p.healed();
                if (healed > 0) h.setHealthShare(id, p.getHealth() / p.getMaxHealth());
                if (effects) {
                    h.setSlow(id, p.slowShare());
                    int stun = p.stunTicks();
                    if (stun > 0) h.stun(id, Math.min(stun, 5));
                }
                p.follow(h.hp(i) / director.tune.health, h.lostParts(i) & 0xFF, h.x(i), h.y(i), h.z(i), yawOf(h.face(i)));
            }
            if (tick % 2 == 0) {
                int np = players.size();
                assign.pass(h, np, xyz, director.tune, proxies.size());
                for (int k = 0; k < assign.releaseN; k++) idle(assign.release[k]);
                int made = 0;
                for (int k = 0; k < assign.assignN; k++) {
                    int id = assign.assign[k];
                    int i = h.index(id);
                    if (i < 0) continue;
                    BloomedProxy p = idleProxies.poll();
                    if (p != null) { idleSince.remove(p.getId()); proxiesReused++; }
                    else {
                        if (made >= director.tune.proxyNewPerTick) break;
                        p = com.jams.relicforge.registry.ModEntities.BLOOMED_PROXY.get().create(level);
                        if (p == null) break;
                        p.assign(id, h.seed(i), h.hp(i) / director.tune.health, h.lostParts(i) & 0xFF, h.x(i), h.y(i), h.z(i), yawOf(h.face(i)));
                        if (!level.addFreshEntity(p)) break;
                        made++;
                        proxiesMade++;
                        list(id, p);
                        continue;
                    }
                    p.assign(id, h.seed(i), h.hp(i) / director.tune.health, h.lostParts(i) & 0xFF, h.x(i), h.y(i), h.z(i), yawOf(h.face(i)));
                    list(id, p);
                }
            }
            // Idle ones nobody took within 2 s go.
            while (!idleProxies.isEmpty()) {
                BloomedProxy p = idleProxies.peek();
                if (!p.isRemoved() && tick - idleSince.get(p.getId()) < 40) break;
                idleProxies.poll();
                idleSince.remove(p.getId());
                p.discard();
            }
        }

        private void list(int id, BloomedProxy p) {
            proxies.put(id, p);
            director.horde.setProxied(id, true);
            if (activeN == active.length) active = Arrays.copyOf(active, activeN * 2);
            active[activeN++] = p;
        }

        private void unlist(BloomedProxy p) {
            for (int k = 0; k < activeN; k++)
                if (active[k] == p) { active[k] = active[--activeN]; active[activeN] = null; return; }
        }

        /** Agent {@code id}'s proxy goes to the idle pool (unpickable, standing where it was) or, if dead, away. */
        private void idle(int id) {
            BloomedProxy p = proxies.remove(id);
            director.horde.setProxied(id, false);
            if (p == null) return;
            unlist(p);
            proxiesReleased++;
            if (p.isRemoved() || !p.isAlive()) return;
            p.assign(0, p.seed(), 1f, 0, p.getX(), p.getY(), p.getZ(), p.getYRot());
            idleProxies.add(p);
            idleSince.put(p.getId(), tick);
        }

        /** Every proxy goes (the horde stops). */
        void dropProxies() {
            for (BloomedProxy p : proxies.values()) p.discard();
            for (BloomedProxy p : idleProxies) p.discard();
            proxies.clear();
            Arrays.fill(active, null);
            activeN = 0;
            idleProxies.clear();
            idleSince.clear();
        }

        /** The agent's facing (atan2(z, x)) as an entity yaw. */
        private static float yawOf(float face) {
            return (float) Math.toDegrees(face) - 90f;
        }

        /** Scratch for GoreStyles' swing angle (unused by the crowd's HIT). */
        private final int[] styleAngle = new int[1];

        void proxyHurt(BloomedProxy p, net.minecraft.world.damagesource.DamageSource src, float taken, boolean killing, float overkill) {
            int id = p.hordeId();
            Horde h = director.horde;
            int i = h.index(id);
            if (i < 0) return;
            // Where it was struck: along the projectile's flight or the attacker's look, through the body's box;
            // the chest when nothing says.
            double hx = p.getX(), hy = p.getY() + 1.2, hz = p.getZ(), dx = 0, dz = 0;
            net.minecraft.world.entity.Entity direct = src.getDirectEntity();
            Vec3 from = null, dir = null;
            if (direct instanceof net.minecraft.world.entity.projectile.Projectile pr && pr.getDeltaMovement().lengthSqr() > 1e-6) {
                dir = pr.getDeltaMovement().normalize();
                from = pr.position().subtract(dir.scale(2));
            } else if (direct instanceof net.minecraft.world.entity.LivingEntity le) {
                from = le.getEyePosition();
                dir = le.getLookAngle();
            }
            byte cause = com.jams.relicforge.core.horde.Combat.OTHER;
            if (from != null) {
                var hit = p.getBoundingBox().clip(from, from.add(dir.scale(8)));
                if (hit.isPresent()) { hx = hit.get().x; hy = hit.get().y; hz = hit.get().z; }
                double l = Math.hypot(dir.x, dir.z);
                if (l > 1e-6) { dx = dir.x / l; dz = dir.z / l; }
                cause = direct instanceof net.minecraft.world.entity.projectile.Projectile ? com.jams.relicforge.core.horde.Combat.SHOT
                        : com.jams.relicforge.core.horde.Combat.MELEE;
            }
            if (src.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) cause = com.jams.relicforge.core.horde.Combat.BLAST;
            // A gun's round: the line it was fired along (as the entity gore reads it).
            if (com.jams.relicforge.gore.GoreStyles.shotFrom != null && com.jams.relicforge.gore.GoreStyles.shotDir != null) {
                Vec3 f = com.jams.relicforge.gore.GoreStyles.shotFrom, d = com.jams.relicforge.gore.GoreStyles.shotDir;
                var hit = p.getBoundingBox().inflate(0.05).clip(f, f.add(d.scale(256)));
                if (hit.isPresent()) { hx = hit.get().x; hy = hit.get().y; hz = hit.get().z; }
                cause = com.jams.relicforge.core.horde.Combat.SHOT;
            }
            int who = indexOf(src.getEntity() instanceof ServerPlayer sp ? sp : null);
            // What struck it, as on a creature (R5): wounds by weapon on the crowd's bodies too.
            h.blow(com.jams.relicforge.gore.GoreStyles.of(src, p.getRandom(), styleAngle).ordinal(),
                    com.jams.relicforge.gore.GoreFamilies.of(src).ordinal());
            if (killing) {
                // Vanilla's death (proxyDied) takes the agent; where this blow landed decides what it takes off.
                h.killedAt(id, hx, hy, hz, Math.max(0, overkill), taken);
                return;
            }
            if (h.hurtAt(id, taken, hx, hy, hz, dx, dz, who, cause, true)) {
                // Its head took more than vanilla knew (a head blow): the crowd's own death paid for it (HordeFights).
                idle(id);
            }
        }

        void proxyDied(BloomedProxy p, net.minecraft.world.damagesource.DamageSource src) {
            int id = p.hordeId();
            if (id == 0) return;
            byte cause = src.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) ? com.jams.relicforge.core.horde.Combat.BLAST
                    : src.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile ? com.jams.relicforge.core.horde.Combat.SHOT
                    : src.getEntity() != null ? com.jams.relicforge.core.horde.Combat.MELEE : com.jams.relicforge.core.horde.Combat.OTHER;
            // (What the killing blow took off was decided where it landed: proxyHurt, Horde.killedAt.)
            if (director.horde.removeKilled(id, cause, false)) {
                kills++;
                proxyKills++;
                com.jams.relicforge.bloom.dress.BloomVoices.say(level, p.getX(), p.getY(), p.getZ(), p.seed(), "death");
            }
            if (proxies.get(id) == p) proxies.remove(id);
            unlist(p);
        }

        @Override
        public long bodySeed(int x, int y, int z, long raw) {
            BlockPos at = new BlockPos(x, y, z);
            return com.jams.relicforge.city.CityBiomes.city(level, at) ? com.jams.relicforge.bloom.BloomSites.stamp(level, at, raw)
                    : BloomedFacsimile.anyKind(raw).stamp(raw);
        }

        /** Cell stamps worked out (R1), for cells whose spots were read whole. */
        private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap stamps = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();

        /**
         * A cell's stamp (Host.cellStamp): the top 16 bits a body standing up on each of its far figure spots would get
         * (strain, stage and biome as BloomSites stamps them there, and the building's site hint), with one roll for the
         * whole cell; the most common of them.
         */
        @Override
        public int cellStamp(long k) {
            if (stamps.containsKey(k)) return stamps.get(k);
            int[] spots = director.figureSpots(k);
            long roll = com.jams.relicforge.core.horde.IdleLife.mix(k * 0x51ED27L) & 0x0000_FFFF_FFFF_FFFFL;
            it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap n = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
            int best = -1, bestN = 0;
            for (int i = 0; i + 2 < spots.length; i += 3) {
                int st = (int) (bodySeed(spots[i], spots[i + 1], spots[i + 2], roll) >>> 48) & 0xFFFF;
                int c = n.addTo(st, 1) + 1;
                if (c > bestN || c == bestN && st < best) { bestN = c; best = st; }
            }
            if (best < 0) {
                int x = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2, z = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2;
                best = (int) (bodySeed(x, terrain.maxY(), z, roll) >>> 48) & 0xFFFF;
            }
            if (director.figureSpotsWhole(k)) stamps.put(k, best);
            return best;
        }

        @Override
        public boolean navAllowed(int cx, int cz) {
            if (!level.hasChunk(cx, cz)) return false;
            if (cityMode) return director.city.withinReach(cx * 16 + 8, cz * 16 + 8, director.tune.pursuitReach + 16);
            return bounds == null || bounds.intersects(cx * 16, bounds.minY, cz * 16, cx * 16 + 16, bounds.maxY, cz * 16 + 16);
        }

        /** A clear line from player p's eyes to the chest of a body at (x, y, z) (a crowd blow needs one, W5). */
        @Override
        public boolean clearLine(int player, double x, double y, double z) {
            if (player >= players.size()) return false;
            ServerPlayer p = players.get(player);
            var hit = level.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), new Vec3(x, y + 1.5, z),
                    net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        }

        @Override
        public int groundAt(int x, int z) {
            // R1: the street under the heightmap within the nav band (the client reads it the same way: FarCrowdPacket band).
            return StreetHeight.at(level, x, z, terrain.minY(), terrain.maxY());
        }

        @Override
        public int groundAt(int x, int z, int top) {
            return StreetHeight.at(level, x, z, terrain.minY(), terrain.maxY(), top);
        }

        /**
         * A body high on a heap or brushing a wall: the nearest free spot within a block (its own block's middle, a step
         * up, then the blocks round it), standing on something; false if none (it stays an agent and tries again).
         */
        private boolean freeSpot(BloomedFacsimile zb, float x, float y, float z) {
            double bx = Math.floor(x) + 0.5, bz = Math.floor(z) + 0.5;
            double[][] tries = {{bx, y, bz}, {x, y + 1, z}, {bx, Math.floor(y) + 1, bz}};
            for (double[] t : tries) if (fits(zb, t[0], t[1], t[2])) return true;
            for (int dy = 0; dy <= 1; dy++)
                for (int k = 0; k < 8; k++) {
                    double tx = bx + NavWorldDX[k], tz = bz + NavWorldDZ[k];
                    if (fits(zb, tx, Math.floor(y) + dy, tz)) return true;
                }
            return false;
        }

        private static final int[] NavWorldDX = {1, 1, 0, -1, -1, -1, 0, 1}, NavWorldDZ = {0, 1, 1, 1, 0, -1, -1, -1};

        private boolean fits(BloomedFacsimile zb, double x, double y, double z) {
            zb.setPos(x, y, z);
            if (!level.noCollision(zb, zb.getBoundingBox())) return false;
            return !level.noCollision(zb, zb.getBoundingBox().move(0, -0.6, 0));   // something underfoot
        }

        /** Player p's index this tick (as the sim numbers players), or -1. */
        int indexOf(@javax.annotation.Nullable net.minecraft.world.entity.Entity p) {
            if (p == null) return -1;
            for (int i = 0; i < players.size(); i++) if (players.get(i) == p) return i;
            return -1;
        }

        /**
         * A player's melee swing that met a crowd body (the client says which, HordeStrikePacket). Within reach it lands
         * where the crosshair meets the body (the ray is recomputed here from the player's eye and look): the attack's
         * charge, enchantment bonus, a crit, sweep, knockback, fire aspect and the weapon's wear, as on any mob (W5).
         */
        public void strike(ServerPlayer p, int agentId) {
            fights.strike(p, agentId);
        }

        // ---------------------------------------------------------------- the crowd fights (Combat.Host)

        @Override
        public boolean agentHit(int player, int agentId, float damage, long seed, boolean grab) {
            return player < players.size() && fights.agentHit(players.get(player), agentId, damage, seed, grab);
        }

        @Override
        public boolean holding(int player, int agentId, float x, float y, float z, float face) {
            return player < players.size() && fights.holding(players.get(player), x, y, z, face);
        }

        @Override
        public void released(int player, int agentId) {
            fights.released(player, agentId);
        }

        // ---------------------------------------------------------------- network

        static final class Viewer {
            final IntOpenHashSet onClient = new IntOpenHashSet(), seeded = new IntOpenHashSet();
            /** Far crowd (L1): cell counts this player was last sent, and whether it had any marches. */
            final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap farSent = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
            boolean farStarted, hadMarches;
            long bytes;
            final long[] perTick = new long[400];
        }

        private void send() {
            fights.sendEvents(players, viewers);
            boolean nearTick = tick % HordeWire.NEAR_EVERY == 0, farTick = tick % HordeWire.FAR_EVERY == 0;
            Horde h = director.horde;
            viewers.keySet().removeIf(u -> players.stream().noneMatch(p -> p.getUUID().equals(u)));
            for (ServerPlayer p : players) {
                Viewer v = viewers.computeIfAbsent(p.getUUID(), u -> new Viewer());
                v.perTick[tick % v.perTick.length] = 0;
                if (!nearTick && !farTick) continue;
                // Who this player sees: within flow range, nearest first, at most the local cap.
                int n = h.size();
                long[] near = new long[n];
                int c = 0;
                for (int i = 0; i < n; i++) {
                    double dx = h.x(i) - p.getX(), dz = h.z(i) - p.getZ(), d2 = dx * dx + dz * dz;
                    if (d2 <= director.tune.flowRadius * director.tune.flowRadius)
                        near[c++] = (long) (Math.sqrt(d2) * 64) << 32 | h.id(i);
                }
                Arrays.sort(near, 0, c);
                c = Math.min(c, director.tune.localCap + director.tune.figureExtra);   // R1: figures stepped out past a full crowd
                IntOpenHashSet visible = new IntOpenHashSet(c);
                int[] ids = new int[c];
                int m = 0;
                for (int k = 0; k < c; k++) {
                    int id = (int) near[k];
                    visible.add(id);
                    boolean isNear = (near[k] >>> 32) < HordeWire.NEAR * 64L;
                    if (isNear ? nearTick : farTick || !v.onClient.contains(id)) ids[m++] = id;
                }
                Arrays.sort(ids, 0, m);
                IntOpenHashSet goneSet = new IntOpenHashSet();
                for (int id : v.onClient) if (!visible.contains(id)) goneSet.add(id);
                if (m == 0 && goneSet.isEmpty()) continue;
                wire.reset();
                wire.write(p.getBlockX(), p.getBlockZ(), tick, h, ids, m, v.seeded::contains);
                for (int k = 0; k < m; k++) { v.seeded.add(ids[k]); v.onClient.add(ids[k]); }
                int[] gone = goneSet.toIntArray();
                for (int id : gone) { v.onClient.remove(id); v.seeded.remove(id); }
                byte[] bytes = wire.bytes();
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new HordePacket(epoch, bytes, gone));
                long size = bytes.length + gone.length * 3L + 6;
                v.bytes += size;
                v.perTick[tick % v.perTick.length] = size;
            }
            far();
        }

        /**
         * The far crowd (L1, L5): each player's city cells within farRadius, as changed counts every half second (all of
         * them the first time), and the marches near them every half second. The client draws them as far figures.
         */
        private void far() {
            // Changed counts go out with the crowd's far updates (every 10 ticks), so a far figure goes as the walking body
            // that takes its place arrives.
            boolean cellTick = tick % HordeWire.FAR_EVERY == 0, marchTick = cellTick;
            if (!cellTick && !marchTick) return;
            CityField f = director.city;
            double r = director.tune.farRadius;
            boolean night = alwaysNight || level.isNight();
            for (ServerPlayer p : players) {
                Viewer v = viewers.get(p.getUUID());
                if (v == null) continue;
                int[] cells = new int[0];
                boolean full = false;
                if (cellTick || !v.farStarted) {
                    full = !v.farStarted;
                    v.farStarted = true;
                    it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList();
                    it.unimi.dsi.fastutil.longs.LongOpenHashSet inRange = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
                    for (int c = 0; c < f.cells(); c++) {
                        long k = f.keyOf(c);
                        double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
                        double dx = cx - p.getX(), dz = cz - p.getZ();
                        if (dx * dx + dz * dz > (r + 24) * (r + 24)) continue;
                        inRange.add(k);
                        int n = f.countAt(c);
                        int stamp = n > 0 ? cellStamp(k) : 0, sent = n * 65537 ^ stamp;
                        if (!full && v.farSent.containsKey(k) && v.farSent.get(k) == sent) continue;
                        v.farSent.put(k, sent);
                        out.add(CityField.cellX(k)); out.add(CityField.cellZ(k)); out.add(n); out.add(stamp);
                        if (out.size() >= 4 * 1000) break;
                    }
                    v.farSent.keySet().removeIf(k -> !inRange.contains(k));
                    cells = out.toIntArray();
                }
                it.unimi.dsi.fastutil.ints.IntArrayList ms = new it.unimi.dsi.fastutil.ints.IntArrayList();
                for (HordeDirector.March m : director.marches()) {
                    double dx = m.x - p.getX(), dz = m.z - p.getZ();
                    if (dx * dx + dz * dz > (r + 48) * (r + 48) || ms.size() >= 5 * 250) continue;
                    ms.add(m.id); ms.add((int) Math.floor(m.x)); ms.add((int) Math.floor(m.z)); ms.add(m.count);
                    ms.add((int) Math.round(m.heading() * 1000));
                }
                if (!cellTick && ms.isEmpty() && !v.hadMarches) continue;
                v.hadMarches = !ms.isEmpty();
                int[] marchArr = ms.toIntArray();
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new FarCrowdPacket(epoch, terrain.minY(), terrain.maxY(), night, full, cells, marchArr));
                long size = 4 + cells.length * 2L + marchArr.length * 2L;
                v.bytes += size;
                v.perTick[tick % v.perTick.length] += size;
            }
        }

        // ---------------------------------------------------------------- readout

        /** One line per fact, for {@code /relicforge testbench horde stats}. */
        public List<String> stats() {
            int n = Math.min(tick, ticks.length);
            long[] s = Arrays.copyOf(ticks, ticks.length);
            if (n < ticks.length) s = Arrays.copyOf(ticks, n);
            Arrays.sort(s);
            double sum = 0;
            for (long t : s) sum += t;
            List<String> out = new ArrayList<>();
            if (n == 0) { out.add("No horde ticks yet."); return out; }
            out.add(String.format("Horde tick over the last %d ticks: mean %.2f ms, p95 %.2f, p99 %.2f, max %.2f",
                    n, sum / n / 1e6, s[(int) (n * 0.95)] / 1e6, s[Math.min(n - 1, (int) (n * 0.99))] / 1e6, s[n - 1] / 1e6));
            out.add(String.format("Last tick split: nav %.2f, field %.2f, crowd %.2f, tiers %.2f ms",
                    director.nsNav / 1e6, director.nsField / 1e6, director.nsHorde / 1e6, director.nsTiers / 1e6));
            out.add(String.format("Agents %d, elites %d, city count %d, kills %d, blocks broken %d",
                    director.horde.size(), elites.size(), director.city.total(), kills, broken));
            if (cityMode) out.add(String.format("City: %d cells, packs called %d, hordes called %d, district alert here %.1f",
                    director.city.cells(), cityHorde.packs, cityHorde.hordes,
                    players.isEmpty() ? 0f : com.jams.relicforge.bloom.dress.DistrictAlert.value(level, players.get(0).blockPosition())));
            {
                double secs = Math.max(1, tick / 20.0);
                int np = Math.max(1, players.size()), m = Math.min(tick, proxyNs.length);
                long[] ps = Arrays.copyOf(proxyNs, m);
                Arrays.sort(ps);
                double psum = 0;
                for (long t : ps) psum += t;
                out.add(String.format("Hit proxies: %d in use (cap %d a player), %d idle in the pool; made %d, reused %d, let go %d, %d killed as entities",
                        proxies.size(), director.tune.proxyCap, idleProxies.size(), proxiesMade, proxiesReused, proxiesReleased, proxyKills));
                out.add(String.format("Proxies + elites cost: mean %.3f ms a tick (%.3f a player), p99 %.3f, max %.3f",
                        m == 0 ? 0 : psum / m / 1e6, m == 0 ? 0 : psum / m / 1e6 / np, m == 0 ? 0 : ps[Math.min(m - 1, (int) (m * 0.99))] / 1e6,
                        m == 0 ? 0 : ps[m - 1] / 1e6));
                out.add(String.format("Elites: %d out (cap %d a player, %d in all), %.2f made/s, %d handed back, %d Bloomed turned agents on load",
                        elites.size(), director.tune.eliteCap, director.tune.eliteGlobalCap, director.elitesMade / secs, eliteDemotes, fromSaved));
            }
            out.add(fights.statsLine(tick));
            out.add(String.format("Marching: %d groups, %d bodies", director.marches().size(), director.marching()));
            out.add(String.format("Bodies removed while in a player's sight: %d folded, %d evicted for a figure",
                    director.removedInSight[0], director.removedInSight[1]));
            out.add(String.format("Far figures stepped out: %d (crowd bodies folded back to make room: %d, of them unseen within reach: %d, past a full crowd: %d); "
                    + "spot had no stand, kept for later: %d (nav built under one: %d); undrawn top figure out of sight: %d", director.figureHandoffs,
                    director.figureEvictions, director.figureEvictionsNear, director.figureOverCap, director.figureNoStand, director.figureNavBuilds, director.figureNearOut));
            out.add(String.format("Nav: %d chunks, %d nodes, %d rebuilds (%d from edits), %d snapshots; field last reached %d nodes, %d builds skipped",
                    director.nav.chunks(), director.nav.nodeCount(), director.nav.rebuilds, director.nav.snapEdits,
                    director.nav.snapshots(), director.field.lastSettled, director.fieldReused));
            for (ServerPlayer p : players) {
                Viewer v = viewers.get(p.getUUID());
                if (v == null) continue;
                long b = 0;
                for (long x : v.perTick) b += x;
                out.add(String.format("%s: %.1f kB/s of horde data", p.getGameProfile().getName(), b / (v.perTick.length / 20.0) / 1000));
            }
            return out;
        }
    }
}
