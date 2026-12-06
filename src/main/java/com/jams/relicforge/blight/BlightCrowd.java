package com.jams.relicforge.blight;

import net.minecraft.world.phys.Vec3;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps the Blight's crowds down (rf546; Jams 2026-10-25: Hives made too many creatures, worst with several Hives
 * close together, and ones buried in the rock that could never reach anyone). Three things:
 * <ul>
 * <li>One cap for every Hive's ordinary creatures round a place ({@link #crowded}): past it nothing more turns, prints,
 *     hatches or buds there, however many Hives overlap.</li>
 * <li>A creature that can't get at anyone ({@link #watch}): hunting something it has no way to and can't see, or
 *     standing in the rock with a player near who never sees it. It gives up the hunt after a while (no more paths
 *     searched for nothing), and later sinks back into its Hive (gone, no drops), which remembers it.</li>
 * <li>A place over the cap ({@link #thin}): its Hive draws back its spare creatures, the ones farthest from anyone and
 *     hunting nothing, a few a beat.</li>
 * </ul>
 * Only ordinary creatures: Lords, Wardens, Tenders, Constructs, copies, named or ridden ones and anything else kept
 * for good (persistence required) are never counted or taken back.
 */
public final class BlightCrowd {
    private BlightCrowd() {}

    /** The most ordinary Blight creatures (any Hive's) within {@link #RADIUS} (and {@link #DEPTH} up or down). */
    static final int CAP = com.jams.relicforge.core.blight.BlightPace.CROWD_CAP; // 40 until the tone-down (T11)
    static final int RADIUS = 64, DEPTH = 40;
    /** Over the cap by this many, a Hive draws its spare creatures back, up to {@link #THIN_PER_BEAT} each beat. */
    static final int THIN_OVER = 6, THIN_PER_BEAT = 4;
    /** Each creature is looked at this often (ticks), staggered by id. */
    static final int CHECK = 40;
    /** Stuck this long (ticks), it gives up its hunt for {@link #LULL_FOR}; this long, it sinks back into its Hive. */
    static final int LULL_AFTER = 400, LULL_FOR = 400, FOLD_AFTER = 1200;
    /** Idle in the rock, unseen with a player near, it sinks back after this long instead. */
    static final int IDLE_FOLD_AFTER = 1800;
    /** Players this near keep a creature from despawning (vanilla), so they are who it is measured against. */
    static final double NEAR = 32;
    /** Idle creatures this near their own Heart stand guard and are left alone. */
    static final double GUARD = 12;

    static final String STUCK = "relicforge_blight_stuck", LULL = "relicforge_blight_lull";

    /** The cap now: lower while the server is strained. */
    static int cap() {
        return Math.max(8, Math.round(CAP * (1 - 0.25f * BlightLoad.tier())));
    }

    /** An ordinary Blight creature: counted against the cap, and one that can be taken back. */
    static boolean ordinary(Mob m) {
        return m.isAlive() && Blight.get(m) != null && !m.isPersistenceRequired() && !m.requiresCustomPersistence()
                && !m.hasCustomName() && !m.isPassenger() && !m.isVehicle() && !BlightForms.lord(m)
                && !(m instanceof com.jams.relicforge.entity.BlightTender) && !(m instanceof com.jams.relicforge.entity.BlightConstruct)
                && !m.getPersistentData().getBoolean(Holds.HELD);
    }

    /** How many ordinary Blight creatures (any Hive's) are round {@code pos}. */
    static List<Mob> around(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(RADIUS, DEPTH, RADIUS), BlightCrowd::ordinary);
    }

    /** Whether the Blight already has as many creatures round {@code pos} as it may. */
    public static boolean crowded(ServerLevel level, BlockPos pos) {
        return around(level, pos).size() >= cap();
    }

    /** Whether {@code mob} has given up hunting for now. */
    static boolean lulled(Mob mob) {
        return mob.getPersistentData().getLong(LULL) > mob.level().getGameTime();
    }

    /**
     * Every {@link #CHECK} ticks for each creature with the Blight: counts how long it has been stuck and acts on it.
     * Returns whether it is gone.
     */
    static boolean watch(ServerLevel level, Mob mob, long now) {
        if (!ordinary(mob)) return false;
        CompoundTag d = mob.getPersistentData();
        LivingEntity t = mob.getTarget();
        boolean hunting = t != null && t.isAlive() && t.level() == level;
        boolean stuck = hunting ? !reaches(mob, t) : buried(level, mob);
        if (!stuck) {
            if (d.contains(STUCK)) d.remove(STUCK);
            if (d.contains(LULL) && !lulled(mob)) d.remove(LULL);
            return false;
        }
        int at = d.getInt(STUCK) + CHECK;
        d.putInt(STUCK, at);
        if (hunting && at >= LULL_AFTER && !lulled(mob)) {
            // It stops searching for a way that isn't there.
            mob.setTarget(null);
            mob.getNavigation().stop();
            d.putLong(LULL, now + LULL_FOR);
        }
        // One that gave up a hunt goes sooner than one that was only standing about.
        if (at < (d.contains(LULL) ? FOLD_AFTER : IDLE_FOLD_AFTER) || seen(level, mob)) return false;
        fold(level, mob);
        return true;
    }

    /** Whether {@code mob} can get at {@code t}: close, in sight, or on a path that arrives. */
    private static boolean reaches(Mob mob, LivingEntity t) {
        if (mob.distanceToSqr(t) <= 9 || mob.hasLineOfSight(t)) return true;
        Path p = mob.getNavigation().getPath();
        return p != null && p.canReach();
    }

    /** Idle in the rock (no sky), with a player near enough to keep it from despawning who has no sight of it. */
    private static boolean buried(ServerLevel level, Mob mob) {
        BlockPos at = mob.blockPosition();
        if (level.canSeeSky(at) || seen(level, mob)) return false;
        boolean near = false;
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.distanceToSqr(mob) <= NEAR * NEAR) {
                near = true;
                break;
            }
        }
        if (!near) return false;
        Blight.State s = Blight.get(mob);
        Hives.Hive h = s == null ? null : Hives.of(level).byId(s.hive());
        return h == null || !h.heart.closerToCenterThan(mob.position(), GUARD);
    }

    /** Whether a player near has sight of {@code mob}. */
    private static boolean seen(ServerLevel level, Mob mob) {
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.distanceToSqr(mob) <= NEAR * NEAR && p.hasLineOfSight(mob)) return true;
        }
        return false;
    }

    /** {@code mob} sinks back into its Hive: gone (no drops), and its Hive remembers what it was. */
    static void fold(ServerLevel level, Mob mob) {
        Blight.State s = Blight.get(mob);
        Hives hs = Hives.of(level);
        Hives.Hive h = s == null ? null : hs.byId(s.hive());
        if (h != null) {
            h.ate(EntityType.getKey(mob.getType()).toString());
            hs.setDirty();
        }
        SceneFx.play(level, SceneVerb.RISE, SceneLook.CHITIN, new Vec3(mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ()), 0.45f, 2); // was SCULK_SOUL
        HiveMind.forget(mob);
        mob.discard();
    }

    /**
     * Each beat of a Hive: if the place round its Heart is well over the cap, it draws back its own spare creatures
     * (hunting nothing, unseen), farthest from any player first.
     */
    static void thin(ServerLevel level, Hives.Hive h, List<Mob> crowd) {
        int over = crowd.size() - cap() - THIN_OVER;
        if (over <= 0) return;
        List<Mob> spare = new ArrayList<>();
        for (Mob m : crowd) {
            Blight.State s = Blight.get(m);
            if (s != null && s.hive() == h.id && m.getTarget() == null && !seen(level, m)) spare.add(m);
        }
        spare.sort(Comparator.comparingDouble((Mob m) -> nearestPlayerSqr(level, m)).reversed());
        for (int i = 0; i < Math.min(spare.size(), Math.min(over, THIN_PER_BEAT)); i++) fold(level, spare.get(i));
    }

    private static double nearestPlayerSqr(ServerLevel level, Mob m) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) if (!p.isSpectator()) best = Math.min(best, p.distanceToSqr(m));
        return best;
    }
}
