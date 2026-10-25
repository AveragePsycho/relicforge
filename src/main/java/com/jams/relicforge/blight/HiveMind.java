package com.jams.relicforge.blight;

import com.jams.relicforge.core.blight.Behaviour;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.network.BlightAlertPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The Hive's alert (step 3): when one blighted creature finds you, a pulse runs out through its Hive. Each creature
 * it reaches flares and stands frozen mid-step for one beat, then turns on you together. Until Hives exist (step 4)
 * a Hive is every blighted creature sharing a hive seed (one per aspect and dimension) within the alert's reach.
 */
public final class HiveMind {
    private HiveMind() {}

    /** A creature waiting for the alert ({@code start}), frozen until {@code end}, then sent at {@code prey}. */
    private record Hold(long start, long end, LivingEntity prey) {}

    private static final Map<Mob, Hold> HOLDS = new WeakHashMap<>();
    /** When each (dimension, hive, prey) was last alerted, so a fight doesn't freeze the Hive over and over. */
    private static final Map<String, Long> LAST = new HashMap<>();

    /** Whether {@code m} belongs to the Hive {@code hive} and has finished turning. */
    static boolean inHive(LivingEntity m, long hive) {
        Blight.State s = Blight.get(m);
        return s != null && s.stage() >= Strain.BLIGHTED && s.hive() == hive;
    }

    /**
     * Whether {@code m} carries the Blight at all, still turning or turned, of any Hive. The Blight never fights
     * itself: what it takes grows the Hive (Jams, 2026-10-09). An Annex Construct (step 4c) is kin too.
     */
    public static boolean kin(LivingEntity m) {
        return m != null && (Blight.get(m) != null || m instanceof com.jams.relicforge.entity.AnnexConstruct);
    }

    /** {@code source} (blighted, in {@code s}'s Hive) has found {@code prey}: the Hive learns of it. */
    public static void alert(Mob source, Blight.State s, LivingEntity prey) {
        if (!(source.level() instanceof ServerLevel level) || prey == null || !prey.isAlive()) return;
        long now = level.getGameTime();
        String key = level.dimension().location() + "/" + s.hive() + "/" + prey.getUUID();
        Long last = LAST.get(key);
        if (last != null && now - last < Behaviour.ALERT_COOLDOWN) return;
        if (LAST.size() > 256) LAST.values().removeIf(t -> now - t >= Behaviour.ALERT_COOLDOWN);
        LAST.put(key, now);

        boolean tethered = BlightBehaviour.mutations(source).contains(Mutation.TETHER);
        // A Hold's Choir calls its whole floor.
        double r = Behaviour.alertRadius(tethered) * (source.getPersistentData().getBoolean(Holds.CHOIR) ? 3 : 1);
        List<Mob> hive = level.getEntitiesOfClass(Mob.class, source.getBoundingBox().inflate(r),
                m -> m.isAlive() && m.distanceToSqr(source) <= r * r && inHive(m, s.hive()));
        int[] ids = new int[hive.size()], delays = new int[hive.size()];
        for (int i = 0; i < hive.size(); i++) {
            Mob m = hive.get(i);
            int delay = Behaviour.alertDelay(m.distanceTo(source), tethered);
            HOLDS.put(m, new Hold(now + delay, now + delay + Behaviour.FREEZE, prey));
            ids[i] = m.getId();
            delays[i] = delay;
        }
        if (ids.length > 0) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> source), new BlightAlertPacket(ids, delays));
        }
    }

    /**
     * A Hive notices {@code prey} (rf217; the Works design section 6): every creature of it in its territory stops at
     * once and stands through the hush ({@link com.jams.relicforge.core.blight.works.Notice#HUSH}), then turns on them
     * together; its clients hold its Works still and quicken them after.
     */
    public static void hush(ServerLevel level, Hives.Hive h, LivingEntity prey) {
        long now = level.getGameTime();
        int hush = com.jams.relicforge.core.blight.works.Notice.HUSH, r = h.radius();
        for (Mob m : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(h.heart).inflate(r, 32, r),
                m -> m.isAlive() && inHive(m, h.id) && !(m instanceof com.jams.relicforge.entity.BlightTender))) {
            HOLDS.put(m, new Hold(now, now + hush, prey));
        }
        h.hushAt = now;
        HiveWorks.studyPrint(level, h); // and a Foundry starts printing something their size
        var msg = new com.jams.relicforge.network.BlightHushPacket(h.id, h.heart, r + 16, now);
        for (net.minecraft.server.level.ServerPlayer p : level.players())
            if (p.blockPosition().closerThan(h.heart, r + 96)) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
        // The cut to silence, and (at the end of the hush) the chord coming back a step down.
        level.playSound(null, prey.blockPosition(), net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE, net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.5f);
    }

    /** Whether a Hive is in its hush now (rf217). */
    public static boolean hushed(ServerLevel level, Hives.Hive h) {
        return com.jams.relicforge.core.blight.works.Notice.hushed(level.getGameTime(), h.hushAt);
    }

    /** Whether {@code m} is standing frozen for the alert now. */
    public static boolean frozen(Mob m) {
        Hold h = HOLDS.get(m);
        if (h == null) return false;
        long now = m.level().getGameTime();
        return now >= h.start() && now < h.end();
    }

    /**
     * Runs a held creature's alert this tick: nothing before its turn, frozen through the beat, then sent at the
     * prey. Returns whether it is frozen (it does nothing else this tick).
     */
    static boolean tick(Mob m) {
        Hold h = HOLDS.get(m);
        if (h == null) return false;
        long now = m.level().getGameTime();
        if (now < h.start()) return false;
        if (now >= h.end()) {
            HOLDS.remove(m);
            LivingEntity prey = h.prey();
            if (prey.isAlive() && prey.level() == m.level() && !prey.isSpectator() && !BlightCrowd.lulled(m)) {
                m.setTarget(prey);
                BlightBehaviour.shimBrain(m, prey);
            }
            return false;
        }
        m.getNavigation().stop();
        m.setTarget(null);
        m.setZza(0);
        m.setXxa(0);
        m.setJumping(false);
        m.setDeltaMovement(0, m.isNoGravity() ? 0 : Math.min(0, m.getDeltaMovement().y), 0);
        return true;
    }

    static void forget(Mob m) {
        HOLDS.remove(m);
    }
}
