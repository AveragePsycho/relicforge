package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.Backrooms;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Staff (New Leaf, a new Path with its Illumination; depth pass step 5f). The rule: Facsimiles and the Backrooms'
 * creatures take you for one of the staff and leave you be, until you strike one of them (then for a while every one
 * of them knows: {@link PathRules#STAFF_GRUDGE}); bosses never do. The Blight knows better, and its creatures hit you a
 * quarter harder. Branches: Housekeeping (Master List, Night Porter; Turn-Down: in the Backrooms your cover is never
 * blown, only the one you struck turns on you), Security (Keycard, Riot Gear, Blight Watch; Lockdown: a door you lock
 * crouching keeps creatures from breaking anything round it for five minutes), Management (Overtime Pay, Memo; Middle
 * Manager: one of the staff's creatures, used crouching, follows you). Trials: ten minutes in the Backrooms without
 * striking one of the staff's creatures, a Department Head downed, fifty blighted creatures killed, four floors walked.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendStaff {
    private AscendStaff() {}

    static final int INK = 0xB89A5A;
    private static final DustParticleOptions WATCH = new DustParticleOptions(new Vector3f(0.72f, 0.6f, 0.35f), 1.2f);
    /** Master List: unhurt this long in the Backrooms, you mend a point every {@link #MASTER_LIST_EVERY} ticks. */
    static final int MASTER_LIST_CALM = 100, MASTER_LIST_EVERY = 40;
    /** Night Porter's sight (kept long: a short renewal makes the screen pulse). */
    static final int NIGHT_PORTER = 400, NIGHT_PORTER_RENEW = 220;
    /** Overtime Pay: experience from the Backrooms' creatures. */
    static final double OVERTIME_PAY = 1.5;
    /** Memo: a creature that does turn on you is slowed this long. */
    static final int MEMO_TICKS = 60;
    /** Blight Watch: how far blighted creatures are shown to you, and how often. */
    static final double WATCH_RANGE = 24;
    /** Lockdown: how far round a locked door creatures can't break anything, for how long, and how often a door is locked. */
    static final double LOCK_RANGE = 8;
    static final int LOCK_TICKS = 20 * 60 * 5, LOCK_EVERY = 20 * 60;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long blown = Long.MIN_VALUE / 2, struck = Long.MIN_VALUE / 2, lastLock = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);

    /** A locked door: where, in which world, until when. */
    private record Lock(ResourceKey<Level> dim, BlockPos at, long until) {}

    private static final List<Lock> LOCKS = new ArrayList<>();

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.STAFF, id);
    }

    /** One of the staff's own: a Facsimile anywhere, or a creature of the Backrooms; never a boss, never the Blight's. */
    static boolean staffs(LivingEntity e) {
        if (!(e instanceof Mob m) || AscendKit.boss(m) || Blight.get(m) != null) return false;
        return m instanceof Facsimile || Backrooms.inside(m.level());
    }

    private static boolean blighted(Entity e) {
        return e instanceof LivingEntity l && Blight.get(l) != null;
    }

    /** The staff's creatures leave a walker be while their cover holds. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void target(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer p) || !AscendKit.walks(p, Path.STAFF) || !staffs(event.getEntity())) return;
        Mob m = (Mob) event.getEntity();
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        boolean coverHolds = has(p, "turn_down") && Backrooms.inside(p.level());
        boolean turns = m.getLastHurtByMob() == p || (!coverHolds && now - l.blown < PathRules.STAFF_GRUDGE);
        if (!turns) {
            event.setCanceled(true);
            return;
        }
        if (m.getTarget() != p && has(p, "memo")) m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, MEMO_TICKS, 1));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        long now = victim.level().getGameTime();
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.STAFF) && staffs(victim)) {
            Live l = LIVE.of(p);
            if (now - l.blown >= PathRules.STAFF_GRUDGE) p.level().playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 0.5f, 0.6f);
            l.blown = now;
            AscendService.reset(p, "staff_calm");
        }
        if (victim instanceof ServerPlayer p && AscendKit.walks(p, Path.STAFF)) {
            LIVE.of(p).struck = now;
            if (blighted(event.getSource().getEntity()) && !has(p, "riot_gear"))
                event.setAmount(event.getAmount() * (float) PathRules.STAFF_BLIGHT_TAKEN);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        if (AscendKit.head(dead)) for (ServerPlayer p : AscendKit.walkersNear(dead, Path.STAFF)) AscendService.advance(p, "staff_head", 1);
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && AscendKit.walks(k, Path.STAFF) && blighted(dead)) AscendService.advance(k, "staff_blight", 1);
    }

    /** Overtime Pay: the Backrooms' creatures pay half again in experience. */
    @SubscribeEvent
    public static void experience(LivingExperienceDropEvent event) {
        if (event.getAttackingPlayer() instanceof ServerPlayer p && has(p, "overtime_pay") && Backrooms.inside(p.level()))
            event.setDroppedExperience((int) Math.round(event.getDroppedExperience() * OVERTIME_PAY));
    }

    /** Lockdown (a door, crouching, bare-handed) and Middle Manager (one of the staff's creatures). */
    @SubscribeEvent
    public static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) return;
        if (!p.isCrouching() || !p.getMainHandItem().isEmpty() || event.getHand() != InteractionHand.MAIN_HAND || !has(p, "lockdown")) return;
        if (!(level.getBlockState(event.getPos()).getBlock() instanceof DoorBlock)) return;
        Live l = LIVE.of(p);
        long now = level.getGameTime();
        if (now - l.lastLock < LOCK_EVERY) return;
        l.lastLock = now;
        LOCKS.removeIf(k -> k.until <= now || (k.dim == level.dimension() && k.at.closerThan(event.getPos(), 2)));
        LOCKS.add(new Lock(level.dimension(), event.getPos().immutable(), now + LOCK_TICKS));
        level.playSound(null, event.getPos(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.6f);
        level.playSound(null, event.getPos(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
        level.sendParticles(WATCH, event.getPos().getX() + 0.5, event.getPos().getY() + 1, event.getPos().getZ() + 0.5, 16, 0.3, 0.6, 0.3, 0);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void useEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof Mob m)) return;
        if (!p.isCrouching() || !p.getMainHandItem().isEmpty() || event.getHand() != InteractionHand.MAIN_HAND || !has(p, "middle_manager")) return;
        if (!staffs(m) || AscendFollow.following(m)) return;
        if (AscendFollow.count(p, "middle_manager") > 0) {
            p.level().playSound(null, m.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8f, 0.6f);
            return;
        }
        if (m.getTarget() == p) m.setTarget(null);
        AscendFollow.follow(p, m, Path.STAFF, "middle_manager", Long.MAX_VALUE, false, INK, SoundEvents.VILLAGER_WORK_CARTOGRAPHER);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    private static boolean locked(Level level, BlockPos at) {
        if (LOCKS.isEmpty()) return false;
        long now = level.getGameTime();
        LOCKS.removeIf(k -> k.until <= now);
        for (Lock k : LOCKS) if (k.dim == level.dimension() && k.at.closerThan(at, LOCK_RANGE)) return true;
        return false;
    }

    /** Lockdown: no creature breaks anything round a locked door. */
    @SubscribeEvent
    public static void griefing(EntityMobGriefingEvent event) {
        Entity e = event.getEntity();
        if (e != null && !e.level().isClientSide && !(e instanceof net.minecraft.world.entity.player.Player) && locked(e.level(), e.blockPosition()))
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void blast(ExplosionEvent.Detonate event) {
        if (LOCKS.isEmpty() || event.getLevel().isClientSide || event.getExplosion().getIndirectSourceEntity() instanceof net.minecraft.world.entity.player.Player) return;
        event.getAffectedBlocks().removeIf(b -> locked(event.getLevel(), b));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        if (!AscendKit.walks(p, Path.STAFF) || !p.isAlive() || !(p.level() instanceof ServerLevel level)) return;
        Live l = LIVE.of(p);
        long now = level.getGameTime();
        if (has(p, "blight_watch") && p.tickCount % 40 == 7)
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(WATCH_RANGE), x -> Blight.get(x) != null))
                level.sendParticles(p, WATCH, true, m.getX(), m.getY() + m.getBbHeight() + 0.3, m.getZ(), 4, 0.15, 0.1, 0.15, 0);
        if (!Backrooms.inside(level)) return;
        BackroomsLevels.Def here = BackroomsLevels.of(level);
        if (here != null) floor(p, here);
        if (now - l.blown >= 20) AscendService.advance(p, "staff_calm", 1);
        if (has(p, "master_list") && now - l.struck >= MASTER_LIST_CALM && p.tickCount % MASTER_LIST_EVERY == 7 && p.getHealth() < p.getMaxHealth()) p.heal(1);
        if (has(p, "night_porter")) {
            MobEffectInstance nv = p.getEffect(MobEffects.NIGHT_VISION);
            if (nv == null || nv.getDuration() < NIGHT_PORTER_RENEW) p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_PORTER, 0, true, false));
        }
    }

    private static void floor(ServerPlayer p, BackroomsLevels.Def d) {
        SpatialCore.get(p).ifPresent(core -> {
            var b = core.stats().leaf().ascend();
            if (b.counter("staff_floor:" + d.id()) > 0) return;
            b.count("staff_floor:" + d.id(), 1);
            core.stats().markDirty();
            AscendService.advance(p, "staff_floors", 1);
        });
    }
}
