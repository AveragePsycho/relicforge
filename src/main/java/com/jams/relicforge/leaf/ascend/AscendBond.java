package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.UUID;

/**
 * Bonded (New Leaf, a new Path with its Illumination; depth pass step 5f). The rule: crouching, bare-handed, use a
 * crewmate to bind them to your run (a chain rattles between you); within {@link PathRules#BOND_RANGE} blocks of them
 * everything you deal lands a quarter harder, apart (or unbound) a quarter softer. Branches: Shield-Bond (Interpose;
 * Take the Blow: half of every blow on your bond lands on you instead, and lighter), Blood-Bond (Lifeline, Loving Cup,
 * Last Breath; One Pulse: a blow that would kill your bond is refused, now and then, and you pay for it), Soul-Bond
 * (Shared Sight, Mirror Ink, Soul Tether; One Soul: together you deal half again and take a tenth less). Trials: a
 * Department Head downed together, your bond raised from downed (or you by them) twice, two thousand blocks walked
 * together, a Hold's Sovereign dethroned with both of you on its floors.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendBond {
    private AscendBond() {}

    static final int INK = 0xD87A8A;
    /** One Soul: together. */
    static final double ONE_SOUL_DEALT = 1.5, ONE_SOUL_TAKEN = 0.9;
    /** Interpose and Take the Blow: how near, the share of a blow on your bond moved to you, and what's left of it. */
    static final double GUARD_RANGE = 8, INTERPOSE = 0.2, TAKE_THE_BLOW = 0.5, TAKE_THE_BLOW_KEPT = 0.75;
    /** Lifeline: the share of your healing your bond gets. Loving Cup and Mirror Ink: what a kill or a crit mends them. */
    static final double LIFELINE = 0.25;
    static final float LOVING_CUP = 1, MIRROR_INK = 1;
    /** Last Breath: how much faster you raise your bond. */
    static final int LAST_BREATH = 2;
    /** One Pulse: how often, what your bond is left with, and what it costs you. */
    static final int ONE_PULSE_EVERY = 20 * 60 * 5;
    static final float ONE_PULSE_LEFT = 4, ONE_PULSE_COST = 4;
    /** Shared Sight: what your bond's mark (a creature they struck lately) takes from you, and how lately. */
    static final double SHARED_SIGHT = 1.10;
    static final int SHARED_SIGHT_TICKS = 100;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long pulsed = Long.MIN_VALUE / 2;
        Vec3 last;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    /** A blow or heal passed along right now (so one passed back doesn't pass again). */
    private static boolean passing;

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.BONDED, id);
    }

    /** The crewmate bound to {@code p}'s run, if they're on. */
    static ServerPlayer bond(ServerPlayer p) {
        String id = SpatialCore.get(p).map(core -> core.stats().leaf().ascend().bond()).orElse("");
        if (id.isEmpty()) return null;
        try {
            ServerPlayer o = p.server.getPlayerList().getPlayer(UUID.fromString(id));
            return o != null && o != p ? o : null;
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    /** {@code p}'s bond, if near enough to count as together (same world, alive, within {@code range}). */
    static ServerPlayer near(ServerPlayer p, double range) {
        ServerPlayer o = bond(p);
        return o != null && o.isAlive() && o.level() == p.level() && o.distanceTo(p) <= range ? o : null;
    }

    static boolean together(ServerPlayer p) {
        return near(p, PathRules.BOND_RANGE) != null;
    }

    /** The Bonded walkers near {@code e} whose bond {@code e} is. */
    private static List<ServerPlayer> guardians(ServerPlayer e, double range) {
        if (!(e.level() instanceof ServerLevel level)) return List.of();
        return level.getEntitiesOfClass(ServerPlayer.class, e.getBoundingBox().inflate(range),
                o -> o != e && o.isAlive() && AscendKit.walks(o, Path.BONDED) && bond(o) == e);
    }

    /** How much faster {@code by} raises {@code downed} from being downed (Last Breath). */
    public static int reviveSpeed(ServerPlayer by, ServerPlayer downed) {
        return has(by, "last_breath") && bond(by) == downed ? LAST_BREATH : 1;
    }

    /** {@code p} raised from downed by {@code by}. */
    public static void revived(ServerPlayer p, ServerPlayer by) {
        if (AscendKit.walks(by, Path.BONDED) && bond(by) == p) AscendService.advance(by, "bond_revive", 1);
        else if (AscendKit.walks(p, Path.BONDED) && bond(p) == by) AscendService.advance(p, "bond_revive", 1);
    }

    static void crit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        ServerPlayer o = has(p, "mirror_ink") ? near(p, PathRules.BOND_RANGE) : null;
        if (o != null) o.heal(MIRROR_INK);
    }

    /** A Hold's Sovereign fell with these on its floors. */
    static void dethroned(List<ServerPlayer> below) {
        for (ServerPlayer p : below)
            if (AscendKit.walks(p, Path.BONDED) && p.isAlive() && below.contains(bond(p)) && bond(p).isAlive()) AscendService.advance(p, "bond_hold", 1);
    }

    /** Binding: crouching, bare-handed, on a crewmate. */
    @SubscribeEvent
    public static void use(PlayerInteractEvent.EntityInteract event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof ServerPlayer to)) return;
        if (!p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!AscendKit.walks(p, Path.BONDED) || !Crews.same(p, to) || bond(p) == to) return;
        SpatialCore.get(p).ifPresent(core -> {
            core.stats().leaf().ascend().bond(to.getUUID().toString());
            core.stats().markDirty();
        });
        p.level().playSound(null, p.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 0.8f);
        p.level().playSound(null, to.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1f, 1f);
        if (p.level() instanceof ServerLevel level) {
            Vec3 a = p.position().add(0, 1.2, 0), b = to.position().add(0, 1.2, 0);
            for (int i = 0; i <= 12; i++) {
                Vec3 at = a.lerp(b, i / 12.0);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || passing) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.BONDED)) {
            ServerPlayer o = near(p, PathRules.BOND_RANGE);
            double f = o != null ? (has(p, "one_soul") ? ONE_SOUL_DEALT : PathRules.BOND_NEAR) : has(p, "soul_tether") ? 1 : PathRules.BOND_FAR;
            ServerPlayer mate = bond(p);
            if (has(p, "shared_sight") && mate != null && victim.getLastHurtByMob() == mate
                    && victim.tickCount - victim.getLastHurtByMobTimestamp() <= SHARED_SIGHT_TICKS)
                f *= SHARED_SIGHT;
            event.setAmount(event.getAmount() * (float) f);
        }
        if (!(victim instanceof ServerPlayer v)) return;
        if (AscendKit.walks(v, Path.BONDED) && has(v, "one_soul") && together(v)) event.setAmount(event.getAmount() * (float) ONE_SOUL_TAKEN);
        // Interpose and Take the Blow: a share of a blow on your bond lands on you.
        for (ServerPlayer g : guardians(v, GUARD_RANGE)) {
            boolean full = has(g, "take_the_blow");
            if (!full && !has(g, "interpose")) continue;
            double share = full ? TAKE_THE_BLOW : INTERPOSE;
            float moved = (float) (event.getAmount() * share);
            if (moved <= 0) continue;
            event.setAmount(event.getAmount() - moved);
            passing = true;
            try {
                g.hurt(g.damageSources().generic(), moved * (float) (full ? TAKE_THE_BLOW_KEPT : 1));
            } finally {
                passing = false;
            }
            AscendKit.motes(g, INK, 6, 0.8f);
            break;
        }
    }

    /** Lifeline: a share of your healing reaches your bond. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void heal(LivingHealEvent event) {
        if (passing || event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !has(p, "lifeline")) return;
        ServerPlayer o = near(p, PathRules.BOND_RANGE);
        if (o == null || o.getHealth() >= o.getMaxHealth()) return;
        passing = true;
        try {
            o.heal((float) (event.getAmount() * LIFELINE));
        } finally {
            passing = false;
        }
    }

    /** One Pulse: a blow that would kill your bond is refused (before they'd go down). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void dying(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer v)) return;
        long now = v.level().getGameTime();
        for (ServerPlayer g : guardians(v, PathRules.BOND_RANGE)) {
            if (!has(g, "one_pulse")) continue;
            Live l = LIVE.of(g);
            if (now - l.pulsed < ONE_PULSE_EVERY) continue;
            l.pulsed = now;
            event.setCanceled(true);
            v.setHealth(ONE_PULSE_LEFT);
            v.invulnerableTime = 20;
            g.setHealth(Math.max(1, g.getHealth() - ONE_PULSE_COST));
            v.level().playSound(null, v.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, 1f);
            g.level().playSound(null, g.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2f, 1f);
            AscendKit.motes(v, INK, 20, 1.2f);
            AscendKit.motes(g, INK, 20, 1.2f);
            return;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.head(dead))
            for (ServerPlayer p : AscendKit.walkersNear(dead, Path.BONDED)) {
                ServerPlayer o = bond(p);
                if (o != null && o.isAlive() && o.level() == dead.level() && o.distanceTo(dead) <= AscendKit.FIGHT_RANGE) AscendService.advance(p, "bond_head", 1);
            }
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        ServerPlayer o = k != null && has(k, "loving_cup") ? near(k, PathRules.BOND_RANGE) : null;
        if (o != null) o.heal(LOVING_CUP);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 17) return;
        if (!AscendKit.walks(p, Path.BONDED) || !p.isAlive()) return;
        Live l = LIVE.of(p);
        Vec3 at = p.position();
        if (l.last != null && together(p)) {
            double moved = Math.sqrt(at.distanceToSqr(l.last.x, at.y, l.last.z));
            if (moved < 20 && moved >= 1) AscendService.advance(p, "bond_travel", (int) Math.round(moved));
        }
        l.last = at;
    }
}
