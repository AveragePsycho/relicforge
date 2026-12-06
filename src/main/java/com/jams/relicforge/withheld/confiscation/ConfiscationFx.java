package com.jams.relicforge.withheld.confiscation;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.withheld.ConfiscationRules;
import com.jams.relicforge.core.withheld.ConfiscationRules.Kind;
import com.jams.relicforge.core.withheld.ConfiscationRules.Lot;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityTeleportEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Confiscation suite in the world (Withheld Index S2): things taken off creatures (core.withheld.ConfiscationRules),
 * what a taken trait stops doing while it's gone, the reissues worn by the bearer or an ally, the returns hurled back,
 * the impound cage, the claim tickets.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ConfiscationFx {
    private ConfiscationFx() {}

    /** Traits taken off creatures, by creature: which, and until when (game time). */
    private static final Map<UUID, Map<Kind, Long>> DENIED = new ConcurrentHashMap<>();
    /** Reissued climbing and fuse punches, by wearer: until when. */
    private static final Map<UUID, Long> CLIMBERS = new ConcurrentHashMap<>(), FUSES = new ConcurrentHashMap<>();
    /** Claim tickets, by ticketed creature. */
    private static final Map<UUID, Ticket> TICKETS = new ConcurrentHashMap<>();
    /** Items in the impound cage, by owner creature: the item and when it's handed back. */
    private static final Map<UUID, Impounded> IMPOUND = new ConcurrentHashMap<>();

    record Ticket(CastContext ctx, LivingEntity target, long until) {}

    record Impounded(ItemStack stack, long until) {}

    // --- taking ------------------------------------------------------------------------------------------

    /** Whether a take on {@code target} by {@code caster} may land (not on a stranger without a fight). */
    static boolean may(LivingEntity caster, LivingEntity target) {
        if (target == caster || !target.isAlive()) return false;
        return !(target instanceof Player) || Allies.pvp(caster, target);
    }

    /**
     * Takes one thing off {@code target} (ConfiscationRules#pick) for {@code ticks}, and returns it as a lot (null if it
     * had nothing to take). A potion effect is removed outright; a trait stops working for the time.
     */
    @Nullable
    public static Lot take(CastContext ctx, LivingEntity target, int ticks) {
        if (!may(ctx.caster(), target)) return null;
        ServerLevel level = ctx.level();
        MobEffectInstance best = bestGood(target);
        String type = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(target.getType()));
        boolean boss = EffectPrimitives.boss(target);
        Kind kind = ConfiscationRules.pick(best != null, boss ? "" : type, !target.getMainHandItem().isEmpty());
        if (kind == null) return null;
        String effect = "";
        int amp = 0;
        long now = level.getGameTime();
        if (kind == Kind.EFFECT) {
            ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(best.getEffect());
            effect = id == null ? "" : id.toString();
            amp = best.getAmplifier();
            target.removeEffect(best.getEffect());
        } else if (kind == Kind.HELD) {
            target.addEffect(new MobEffectInstance(ModEffects.DISARMED.get(), boss ? ticks / 4 : ticks, 0, false, true), ctx.caster());
        } else {
            DENIED.computeIfAbsent(target.getUUID(), k -> new EnumMap<>(Kind.class)).merge(kind, now + ticks, Math::max);
        }
        SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PAPER, new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ()), 0.45f, 3); // was ENCHANTED_HIT
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 0.6f);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 0.6f, 1.4f);
        return new Lot(kind, effect, amp, type, now + ConfiscationRules.AUCTION);
    }

    /** {@link #take} for the time a plain take lasts (a payload's, a pat-down's), with nothing shelved. */
    public static void takeOne(CastContext ctx, LivingEntity target) {
        take(ctx, target, ConfiscationRules.heldTicks(0));
    }

    /** Its best beneficial potion effect, or null. */
    @Nullable
    static MobEffectInstance bestGood(LivingEntity e) {
        MobEffectInstance best = null;
        for (MobEffectInstance i : e.getActiveEffects()) {
            if (!i.getEffect().isBeneficial() || i.isAmbient() && !i.isVisible()) continue;
            if (best == null || i.getAmplifier() > best.getAmplifier() || i.getAmplifier() == best.getAmplifier() && i.getDuration() > best.getDuration()) best = i;
        }
        return best;
    }

    /** Whether {@code e}'s {@code kind} is taken from it right now. */
    static boolean denied(LivingEntity e, Kind kind) {
        Map<Kind, Long> m = DENIED.get(e.getUUID());
        Long until = m == null ? null : m.get(kind);
        return until != null && until > e.level().getGameTime();
    }

    // --- reissue and return ------------------------------------------------------------------------------

    /** {@code lot} worn by {@code to} for {@code ticks}. */
    public static void reissue(LivingEntity to, Lot lot, int ticks) {
        long now = to.level().getGameTime();
        switch (lot.kind()) {
            case EFFECT -> {
                MobEffect e = effect(lot.effect());
                if (e != null) to.addEffect(new MobEffectInstance(e, ticks, lot.amplifier(), false, true));
            }
            case FIRE -> to.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, ticks, 0, false, true));
            case CLIMB -> CLIMBERS.merge(to.getUUID(), now + ticks, Math::max);
            case FLIGHT -> {
                to.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, ticks, 0, false, true));
                to.addEffect(new MobEffectInstance(MobEffects.JUMP, ticks, 2, false, true));
            }
            case FUSE -> FUSES.merge(to.getUUID(), now + ticks, Math::max);
            case BLINK -> blink(to, 8);
            case HELD -> to.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, 0, false, true));
        }
        if (to.level() instanceof ServerLevel level) {
            SceneFx.play(level, SceneVerb.RISE, SceneLook.PAPER, new Vec3(to.getX(), to.getY() + 1, to.getZ()), 0.6f, 3); // was HAPPY_VILLAGER
            RelicSounds.play(level, to.getX(), to.getY(), to.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 0.8f, 1f);
        }
    }

    /** {@code lot} hurled back at {@code target} as a hurtful version of itself, with {@code share} of the relic's hit. */
    public static void returnTo(CastContext ctx, LivingEntity target, Lot lot, double share) {
        if (!may(ctx.caster(), target)) return;
        ServerLevel level = ctx.level();
        AfflictionService.damage(ctx, target, ctx.profile().damage() * share * ctx.intensity());
        boolean boss = EffectPrimitives.boss(target);
        switch (lot.kind()) {
            case EFFECT -> {
                String h = ConfiscationRules.harmful(lot.effect());
                MobEffect e = h == null ? null : effect(h);
                if (e != null) target.addEffect(new MobEffectInstance(e, 160, lot.amplifier(), false, true), ctx.caster());
            }
            case FIRE -> target.setSecondsOnFire(8);
            case CLIMB -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2, false, true), ctx.caster());
            case FLIGHT -> {
                if (!boss) {
                    target.setDeltaMovement(target.getDeltaMovement().add(0, 1.1, 0));
                    target.hurtMarked = true;
                }
            }
            case FUSE -> level.explode(ctx.caster(), target.getX(), target.getY() + 0.5, target.getZ(), 2f, Level.ExplosionInteraction.NONE);
            case BLINK -> {
                if (!boss) blink(target, -6);
            }
            case HELD -> target.addEffect(new MobEffectInstance(ModEffects.DISARMED.get(), 120, 0, false, true), ctx.caster());
        }
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.5f, 1.6f);
    }

    @Nullable
    static MobEffect effect(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(rl);
    }

    /** A blink {@code blocks} along its look (backwards if negative), stopping short of a wall. */
    static void blink(LivingEntity e, double blocks) {
        Vec3 dir = e.getLookAngle().multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize().scale(blocks);
        Vec3 eye = e.getEyePosition();
        var hit = e.level().clip(new ClipContext(eye, eye.add(dir), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        Vec3 to = hit.getType() == HitResult.Type.MISS ? eye.add(dir) : hit.getLocation().subtract(dir.normalize().scale(0.6));
        to = new Vec3(to.x, e.getY(), to.z);
        if (e.level() instanceof ServerLevel level) {
            SceneFx.play(level, SceneVerb.SWIRL, SceneLook.PAPER, new Vec3(e.getX(), e.getY() + 1, e.getZ()), 0.45f, 7); // was PORTAL
            RelicSounds.play(level, e.getX(), e.getY(), e.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
        e.teleportTo(to.x, to.y, to.z);
    }

    // --- the payloads and motifs -------------------------------------------------------------------------

    /** Impound: its held item is locked away for {@code ticks}, then handed back (a player's isn't taken: they're disarmed). */
    public static void impound(CastContext ctx, LivingEntity target, int ticks) {
        if (!may(ctx.caster(), target)) return;
        ServerLevel level = ctx.level();
        if (target instanceof Player || EffectPrimitives.boss(target) || target.getMainHandItem().isEmpty() || IMPOUND.containsKey(target.getUUID())) {
            target.addEffect(new MobEffectInstance(ModEffects.DISARMED.get(), ticks / 2, 0, false, true), ctx.caster());
        } else {
            ItemStack held = target.getMainHandItem().copy();
            target.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            IMPOUND.put(target.getUUID(), new Impounded(held, level.getGameTime() + ticks));
            RelicScheduler.later(ticks, () -> handBack(target));
        }
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BARS.defaultBlockState()), target.getX(), target.getY() + 1,
                target.getZ(), 24, 0.4, 0.6, 0.4, 0.05);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    static void handBack(LivingEntity target) {
        Impounded i = IMPOUND.remove(target.getUUID());
        if (i == null || target.isRemoved()) return;
        if (target.getMainHandItem().isEmpty()) target.setItemInHand(InteractionHand.MAIN_HAND, i.stack());
        else target.spawnAtLocation(i.stack());
    }

    /** Dispossess: its best effect moves to the caster. */
    public static void dispossess(CastContext ctx, LivingEntity target) {
        if (!may(ctx.caster(), target)) return;
        MobEffectInstance best = bestGood(target);
        if (best == null) return;
        target.removeEffect(best.getEffect());
        ctx.caster().addEffect(new MobEffectInstance(best.getEffect(), Math.min(best.getDuration(), 20 * 60), best.getAmplifier(), false, true));
        RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    /** Out of service: no special for {@code ticks}: no fuse, no blink, no climbing, no flight. */
    public static void outOfService(CastContext ctx, LivingEntity target, int ticks) {
        if (!may(ctx.caster(), target)) return;
        long until = ctx.level().getGameTime() + ticks;
        Map<Kind, Long> m = DENIED.computeIfAbsent(target.getUUID(), k -> new EnumMap<>(Kind.class));
        for (Kind k : new Kind[]{Kind.FUSE, Kind.BLINK, Kind.CLIMB, Kind.FLIGHT}) m.merge(k, until, Math::max);
    }

    /** Finders keepers: what it held drops (a kill rule). */
    public static void findersKeepers(LivingEntity target) {
        if (!(target instanceof Mob mob) || target instanceof Player) return;
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = mob.getItemInHand(h);
            if (s.isEmpty()) continue;
            mob.spawnAtLocation(s.copy());
            mob.setItemInHand(h, ItemStack.EMPTY);
        }
    }

    /** Unattended: a hit on something not looking at the caster takes one thing too. */
    public static void unattended(CastContext ctx, LivingEntity target) {
        Vec3 toCaster = ctx.caster().getEyePosition().subtract(target.getEyePosition());
        if (toCaster.lengthSqr() < 1e-4 || target.getLookAngle().dot(toCaster.normalize()) > 0.3) return;
        take(ctx, target, ConfiscationRules.heldTicks(0) / 2);
    }

    /** A claim ticket on {@code target}: when it dies or gets far off, its thing comes to the caster. */
    public static void ticket(CastContext ctx, LivingEntity target) {
        if (!may(ctx.caster(), target)) return;
        TICKETS.put(target.getUUID(), new Ticket(ctx, target, ctx.level().getGameTime() + ConfiscationRules.TICKET_TICKS));
        SceneFx.play(ctx.level(), SceneVerb.FLICKER, SceneLook.PAPER, new Vec3(target.getX(), target.getY() + target.getBbHeight(), target.getZ()), 0.3f, 2); // was WAX_ON
        RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    static void claim(Ticket t) {
        Lot lot = take(t.ctx(), t.target(), ConfiscationRules.heldTicks(0));
        if (lot != null && t.ctx().caster().isAlive()) reissue(t.ctx().caster(), lot, ConfiscationRules.REISSUE_TICKS / 2);
    }

    // --- ticks and events --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        long now = e.level().getGameTime();
        Map<Kind, Long> m = DENIED.get(e.getUUID());
        if (m != null) {
            m.values().removeIf(until -> until <= now);
            if (m.isEmpty()) DENIED.remove(e.getUUID());
            else {
                if (m.containsKey(Kind.CLIMB) && e instanceof Spider s) s.setClimbing(false);
                if (m.containsKey(Kind.FUSE) && e instanceof Creeper c) c.setSwellDir(-1);
                if (m.containsKey(Kind.FLIGHT) && !e.onGround()) {
                    e.setDeltaMovement(e.getDeltaMovement().add(0, -0.08, 0));
                    e.hurtMarked = true;
                }
                if (m.containsKey(Kind.FIRE) && (e.isOnFire() || e.isInLava()) && e.tickCount % 10 == 0)
                    e.hurt(e.damageSources().magic(), e.isInLava() ? 3 : 1);
            }
        }
        Long climb = CLIMBERS.get(e.getUUID());
        if (climb != null) {
            if (climb <= now) CLIMBERS.remove(e.getUUID());
            else if (e.horizontalCollision) {
                Vec3 v = e.getDeltaMovement();
                e.setDeltaMovement(v.x, e.isShiftKeyDown() ? 0 : 0.2, v.z);
                e.fallDistance = 0;
                e.hurtMarked = true;
            }
        }
        Ticket t = TICKETS.get(e.getUUID());
        if (t != null) {
            if (now > t.until() || t.ctx().caster().isRemoved()) TICKETS.remove(e.getUUID());
            else if (t.ctx().caster().level() != e.level() || t.ctx().caster().distanceTo(e) > ConfiscationRules.TICKET_REACH) {
                TICKETS.remove(e.getUUID());
                claim(t);
            }
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        Ticket t = TICKETS.remove(e.getUUID());
        if (t != null) claim(t);
        Impounded i = IMPOUND.remove(e.getUUID());
        if (i != null && !e.level().isClientSide()) e.spawnAtLocation(i.stack());
        DENIED.remove(e.getUUID());
    }

    /** A reissued fuse goes off in the wearer's next melee hit. */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker) || attacker.level().isClientSide()) return;
        Long fuse = FUSES.get(attacker.getUUID());
        if (fuse == null || fuse <= attacker.level().getGameTime()) return;
        FUSES.remove(attacker.getUUID());
        LivingEntity target = event.getEntity();
        attacker.level().explode(attacker, target.getX(), target.getY() + 0.5, target.getZ(), 1.6f, Level.ExplosionInteraction.NONE);
    }

    /** A taken blink: it can't teleport. */
    @SubscribeEvent
    public static void onTeleport(EntityTeleportEvent.EnderEntity event) {
        if (denied(event.getEntityLiving(), Kind.BLINK)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        // Hand back what's still caged, so a restart loses nothing.
        for (UUID id : java.util.List.copyOf(IMPOUND.keySet())) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                if (level.getEntity(id) instanceof LivingEntity e) {
                    handBack(e);
                    break;
                }
            }
        }
        DENIED.clear();
        CLIMBERS.clear();
        FUSES.clear();
        TICKETS.clear();
        IMPOUND.clear();
    }

    /** For the Clerk: whether {@code p}'s best effect could be taken. */
    static boolean hasGood(ServerPlayer p) {
        return bestGood(p) != null;
    }
}
