package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.support.Allies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Creatures that take to following a walker for an Ascendancy's sake (Blightborn's Crowned and Bloom, Staff's Middle
 * Manager): they keep at heel, go for what the walker strikes or what strikes the walker, never take a player as a
 * target, and can't be struck by the walker or their allies. Each holds while its walker keeps the place that called
 * it (and until its time, if it has one); then it goes back to what it was, or (one that fades) crumbles. Kept in
 * memory: one met after a restart (it carries {@value #TAG}) is simply itself again.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendFollow {
    private AscendFollow() {}

    /** The tag a follower carries (dropped when it is met with no walker to follow). */
    static final String TAG = "relicforge_blightkin";
    /** How far a follower strays before it is brought back, and how close it keeps when idle. */
    static final double HEEL = 6, STRAY = 24;
    /** How long a blow of the walker's still points their followers at its target (ticks). */
    static final int STRUCK_TICKS = 100;

    /** One follower: whose, for which Path's place, until when, and whether it crumbles when let go. */
    record Follower(UUID owner, Path path, String node, long until, boolean fades, int rgb) {}

    private static final Map<UUID, Follower> ALL = new HashMap<>();

    private static final class Live {
        int lastStruck = -1;
        long struckAt = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    /** Whether {@code e} follows anyone. */
    static boolean following(Entity e) {
        return ALL.containsKey(e.getUUID());
    }

    /** Whether {@code e} follows {@code p}. */
    public static boolean follows(Entity e, Player p) {
        Follower f = ALL.get(e.getUUID());
        return f != null && f.owner.equals(p.getUUID());
    }

    /** How many follow {@code p} for place {@code node}. */
    static int count(ServerPlayer p, String node) {
        int n = 0;
        for (Follower f : ALL.values()) if (f.owner.equals(p.getUUID()) && f.node.equals(node)) n++;
        return n;
    }

    static void follow(ServerPlayer p, Mob m, Path path, String node, long until, boolean fades, int rgb, SoundEvent sound) {
        ALL.put(m.getUUID(), new Follower(p.getUUID(), path, node, until, fades, rgb));
        m.getPersistentData().putUUID(TAG, p.getUUID());
        if (m.getTarget() instanceof Player) m.setTarget(null);
        AscendKit.motes(m, rgb, 14, 1.1f);
        m.level().playSound(null, m.blockPosition(), sound, SoundSource.HOSTILE, 1f, 0.7f);
    }

    private static void release(Mob m, Follower f) {
        m.getPersistentData().remove(TAG);
        if (f.fades) {
            AscendKit.motes(m, f.rgb, 10, 0.9f);
            m.discard();
        }
    }

    // ---- events ------------------------------------------------------------------------------------------------------

    /** A walker never strikes their own followers (nor do their allies); followers never strike players. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attacked(LivingAttackEvent event) {
        Follower f = ALL.get(event.getEntity().getUUID());
        Entity src = event.getSource().getEntity();
        if (f != null && src instanceof ServerPlayer p
                && (p.getUUID().equals(f.owner) || (p.level().getPlayerByUUID(f.owner) instanceof ServerPlayer o && Allies.of(o, p))))
            event.setCanceled(true);
        else if (src != null && ALL.containsKey(src.getUUID()) && event.getEntity() instanceof Player) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void target(LivingChangeTargetEvent event) {
        if (ALL.containsKey(event.getEntity().getUUID()) && event.getNewTarget() instanceof Player) event.setCanceled(true);
    }

    /** What a walker strikes, their followers go for. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (ALL.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer p) || p == event.getEntity()) return;
        Live l = LIVE.of(p);
        l.lastStruck = event.getEntity().getId();
        l.struckAt = p.level().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        ALL.remove(event.getEntity().getUUID());
    }

    /** Ones that fade leave nothing behind. */
    @SubscribeEvent
    public static void drops(LivingDropsEvent event) {
        Follower f = ALL.get(event.getEntity().getUUID());
        if (f != null && f.fades) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void experience(LivingExperienceDropEvent event) {
        Follower f = ALL.get(event.getEntity().getUUID());
        if (f != null && f.fades) event.setCanceled(true);
    }

    /** A follower met with nobody to follow (after a restart) is itself again. */
    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob m) || !m.getPersistentData().contains(TAG)) return;
        if (!ALL.containsKey(m.getUUID())) m.getPersistentData().remove(TAG);
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ALL.isEmpty() || event.getServer().getTickCount() % 10 != 5) return;
        var server = event.getServer();
        ALL.entrySet().removeIf(e -> {
            Mob m = null;
            for (ServerLevel lv : server.getAllLevels()) if (lv.getEntity(e.getKey()) instanceof Mob x) m = x;
            if (m == null || !m.isAlive()) return true;
            Follower f = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(f.owner);
            boolean keep = p != null && p.isAlive() && p.level() == m.level() && AscendKit.has(p, f.path, f.node)
                    && m.level().getGameTime() < f.until;
            if (!keep) {
                release(m, f);
                return true;
            }
            if (m.distanceTo(p) > STRAY) {
                m.teleportTo(p.getX(), p.getY(), p.getZ());
                m.setTarget(null);
                return false;
            }
            Live l = LIVE.peek(p);
            LivingEntity want = null;
            if (l != null && m.level().getGameTime() - l.struckAt < STRUCK_TICKS && m.level().getEntity(l.lastStruck) instanceof LivingEntity s
                    && s.isAlive() && !ALL.containsKey(s.getUUID()))
                want = s;
            LivingEntity by = p.getLastHurtByMob();
            if (want == null && by != null && by.isAlive() && !ALL.containsKey(by.getUUID())) want = by;
            if (want instanceof Player) want = null;
            if (want != null && m.getTarget() != want) m.setTarget(want);
            else if (want == null && (m.getTarget() == null || !m.getTarget().isAlive()) && m.distanceTo(p) > HEEL)
                m.getNavigation().moveTo(p, 1.2);
            return false;
        });
    }
}
