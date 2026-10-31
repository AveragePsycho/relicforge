package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.dimension.DimensionTravel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;

/**
 * The levels of the Backrooms, each in its own dimension and drawn by the one
 * {@link BackroomsChunkGenerator} (the dimension's generator names its level). A level is a core
 * {@link LevelPlan} plus the little the game side needs to know about it: how close its fog hangs.
 */
public final class BackroomsLevels {
    private BackroomsLevels() {}

    /**
     * A level: its id (as the generator JSON names it), its dimension, how to build its plan from the
     * world seed, and how many blocks away its fog closes in.
     */
    public record Def(String id, ResourceKey<Level> key, LongFunction<LevelPlan> plan, float fog) {
        /** How far the fog hangs at height {@code y}: further off on the Parkade's open roof (rf161). */
        public float fogAt(double y) {
            return id.equals("parkade") && y >= ParkadeLevel.ROOF_Y + 1 ? ParkadeLevel.ROOF_FOG : fog;
        }
    }

    private static final Map<String, Def> BY_ID = new LinkedHashMap<>();
    private static final Map<ResourceKey<Level>, Def> BY_KEY = new LinkedHashMap<>();

    public static final Def LOBBY = add("lobby", Backrooms.LEVEL, BackroomsLayout::new, 44);
    /** rf150: the deeper levels, through the passage doors (see {@link BackroomsPassages}). */
    public static final Def PARKADE = add("parkade", key("parkade"), ParkadeLevel::new, 36);
    public static final Def BOILER_ROOMS = add("boiler_rooms", key("boiler_rooms"), BoilerLevel::new, 26);
    public static final Def POOL_ROOMS = add("pool_rooms", key("pool_rooms"), PoolLevel::new, 64);
    /** rf158: the Mall, the Hotel, the School, the Library. */
    public static final Def MALL = add("mall", key("mall"), MallLevel::new, 56);
    public static final Def HOTEL = add("hotel", key("hotel"), HotelLevel::new, 30);
    public static final Def SCHOOL = add("school", key("school"), SchoolLevel::new, 34);
    public static final Def LIBRARY = add("library", key("library"), LibraryLevel::new, 28);
    /** The Abyss (backrooms/abyss/abyss-design.md): the Premises' reservoir, through the Pool Rooms' deep-end drains. */
    public static final Def ABYSS = add("abyss", key("abyss"), com.jams.relicforge.core.backrooms.AbyssLevel::new, com.jams.relicforge.core.backrooms.AbyssLevel.FOG);
    /**
     * Secrets step 5: the Off-Plan floors, stitched from the levels above (core.backrooms.OffPlanLevel). They never
     * shuffle; each lift trip gets a slot of its own (secret.OffPlan).
     */
    public static final Def OFF_PLAN = add("off_plan", key("off_plan"),
            s -> new com.jams.relicforge.core.backrooms.OffPlanLevel(BackroomsLevels::plan, com.jams.relicforge.secret.OffPlan::slotInfo), 30);

    private static Def add(String id, ResourceKey<Level> key, LongFunction<LevelPlan> plan, float fog) {
        Def d = new Def(id, key, plan, fog);
        BY_ID.put(id, d);
        BY_KEY.put(key, d);
        DimensionTravel.register(key, player -> rescue(d, player));
        return d;
    }

    static ResourceKey<Level> key(String path) {
        return ResourceKey.create(Registries.DIMENSION, RelicForge.id(path));
    }

    public static Collection<Def> all() {
        return BY_ID.values();
    }

    @Nullable
    public static Def byId(String id) {
        return BY_ID.get(id);
    }

    @Nullable
    public static Def of(ResourceKey<Level> key) {
        return BY_KEY.get(key);
    }

    @Nullable
    public static Def of(Level level) {
        return BY_KEY.get(level.dimension());
    }

    public static boolean is(Level level) {
        return BY_KEY.containsKey(level.dimension());
    }

    private static volatile long seed;
    private static final Map<String, LevelPlan> PLANS = new ConcurrentHashMap<>();

    /** A level's plan for the running server's world seed, or null with no server. */
    @Nullable
    public static LevelPlan plan(String id) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        Def d = BY_ID.get(id);
        if (server == null || d == null) return null;
        long s = server.getWorldData().worldGenOptions().seed();
        if (s != seed) {
            PLANS.clear();
            seed = s;
        }
        return PLANS.computeIfAbsent(id, k -> {
            LevelPlan plan = d.plan().apply(s);
            // The Lobby holds copies of players' haunts (rf151).
            if (plan instanceof BackroomsLayout lobby) lobby.mimics(BackroomsMimics.SOURCE);
            return plan;
        });
    }

    @Nullable
    public static LevelPlan plan(Level level) {
        Def d = of(level);
        return d == null ? null : plan(d.id());
    }

    /** The level's regions at their current epochs (see {@link BackroomsShuffle}). */
    public static Epochs epochs(String id) {
        return BackroomsShuffle.epochs(id);
    }

    /**
     * Logging in (or, somehow, below the floor) in a level: stay put, or land somewhere new in it. rf318: also
     * somewhere new if they log in above the level's top (see {@link #stranded}), and set down on open floor
     * nearby if the ground shuffled into a wall around them while they were away.
     */
    @Nullable
    private static Vec3 rescue(Def d, ServerPlayer player) {
        LevelPlan l = plan(d.id());
        if (player.getY() > 0 && (l == null || !stranded(l, player))) {
            if (!buried(player)) return player.position();
            net.minecraft.core.BlockPos open = BackroomsShuffle.openNear(player.serverLevel(), player.blockPosition(), l == null ? player.level().getMaxBuildHeight() : l.height());
            if (open != null) return new Vec3(open.getX() + 0.5, open.getY(), open.getZ() + 0.5);
        }
        return l == null ? null : arrival(d, l, player);
    }

    /** Somewhere new to land in a level, picked for this player now (near someone already there: {@link #near}). */
    static Vec3 arrival(Def d, LevelPlan l, ServerPlayer player) {
        long salt = player.getUUID().getLeastSignificantBits() ^ player.level().getGameTime();
        int[] a = l.arrival(salt, epochs(d.id()), near(player.server, d, l, player, salt));
        return new Vec3(a[0] + 0.5, a[1], a[2] + 0.5);
    }

    /**
     * Where on level {@code d} someone arriving at random should land (polish audit P8, Q10 A; core.backrooms.Arrivals):
     * near one of the players already on it, else near its middle, now and then anywhere. Null: anywhere.
     */
    @Nullable
    public static com.jams.relicforge.core.backrooms.Arrivals.Area near(MinecraftServer server, Def d, LevelPlan l,
                                                                        @Nullable ServerPlayer arriving, long salt) {
        net.minecraft.server.level.ServerLevel level = server.getLevel(d.key());
        java.util.List<int[]> there = new java.util.ArrayList<>();
        if (level != null) {
            for (ServerPlayer p : level.players()) {
                if (p == arriving || p.isSpectator() || !p.isAlive()) continue;
                there.add(new int[] {p.getBlockX(), p.getBlockZ()});
            }
        }
        return com.jams.relicforge.core.backrooms.Arrivals.pick(salt, l.span(), there);
    }

    /**
     * rf318: on top of a level, out over its ceiling (where a chorus fruit, a pearl or a blink can put you), with no
     * way back down. The Parkade is open to the sky above its roof, so its top is part of the level and not this.
     */
    static boolean stranded(LevelPlan l, ServerPlayer player) {
        return !(l instanceof ParkadeLevel) && player.getY() >= l.height();
    }

    /** Feet or head in something solid (the chunk is loaded first if it has to be). */
    static boolean buried(ServerPlayer player) {
        var level = player.serverLevel();
        net.minecraft.core.BlockPos feet = player.blockPosition();
        return !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }
}
