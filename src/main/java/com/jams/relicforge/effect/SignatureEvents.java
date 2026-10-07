package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.signature.SignatureParts;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Relic signatures' hooks into damage, healing, deaths and shield blocks (rf50): expose, weaken, ward
 * and fervor change the hit; guard and unleash spend full blessings on it; spite strikes back; leech
 * feeds the relic's owner; rescue saves a bearer near death; sour cuts healing; contagion spreads on
 * death; and being struck, landing a blow, a kill or a block earn blessing stacks.
 *
 * <p>rf71 adds falter (its blows miss), keen (your blows sometimes land harder), thirst (you heal from
 * what you deal), doom (what it takes is stored to be dealt again), the blow trigger (melee blows lay
 * afflictions) and the sprint trigger.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SignatureEvents {
    private SignatureEvents() {}

    /** Falter (rf71): an afflicted creature's blows sometimes miss outright. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void attack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        Afflictions aa = Afflictions.get(attacker).orElse(null);
        if (aa == null || aa.marks.isEmpty()) return;
        double falter = Math.min(SignatureService.MAX_FALTER, SignatureService.total(aa.marks, "falter"));
        if (falter <= 0 || attacker.getRandom().nextDouble() >= falter) return;
        event.setCanceled(true);
        RelicSounds.play(victim.level(), victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
                SoundSource.HOSTILE, 1f, 0.8f);
        if (victim.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SMOKE, attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.8, attacker.getZ(),
                    5, 0.2, 0.1, 0.2, 0.01);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || event.getAmount() <= 0) return;
        DamageSource source = event.getSource();
        LivingEntity attacker = source.getEntity() instanceof LivingEntity l && l != victim ? l : null;
        boolean thorns = source.is(DamageTypes.THORNS);
        boolean melee = attacker != null && source.getDirectEntity() == attacker
                && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK));
        Afflictions va = Afflictions.get(victim).orElse(null);
        Afflictions aa = attacker == null ? null : Afflictions.get(attacker).orElse(null);

        double raise = 0, ward = 0, weaken = 0;
        if (va != null) {
            raise += SignatureService.total(va.marks, "expose");
            ward += SignatureService.total(va.blessings, "ward");
            // rf119: a brand the attacker laid exposes it to them; vows, shelter and hide ward; a brittle price raises.
            raise += TenetService.exposedTo(va, attacker) + va.tenetBrittle;
            ward += va.tenetWard;
        }
        boolean keen = false;
        if (aa != null) {
            raise += SignatureService.total(aa.blessings, "fervor");
            weaken += SignatureService.total(aa.marks, "weaken") + TenetService.brandTotal(aa, "sapped");
            raise += aa.tenetMight; // rf119: a kept vow of might
            double chance = Math.min(SignatureService.MAX_KEEN, SignatureService.total(aa.blessings, "keen"));
            keen = !thorns && chance > 0 && attacker.getRandom().nextDouble() < chance;
        }
        double mult = (1 + Math.min(SignatureService.MAX_RAISE, raise)) * (1 - Math.min(SignatureService.MAX_WARD, ward))
                * (1 - Math.min(SignatureService.MAX_WEAKEN, weaken));
        // Unleash on melee blows (relic hits spend it in PayloadApplier).
        if (melee && aa != null && !aa.blessings.isEmpty()) mult *= SignatureService.unleash(attacker);
        if (keen) {
            mult *= 1 + SignatureParts.KEEN_BONUS;
            if (victim.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(),
                        12, 0.3, 0.3, 0.3, 0.3);
            }
            RelicSounds.play(victim.level(), victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS, 1f, 1.2f);
        }
        // Guard: the first full guard blessing takes the edge off a hit from something.
        if (va != null && source.getEntity() != null && !thorns) {
            for (Afflictions.SignatureStacks s : List.copyOf(va.blessings.values())) {
                if (s.sig.consume().equals("guard") && s.state.full(s.sig)) {
                    mult *= 1 - s.sig.consumePower();
                    SignatureService.spend(victim, s);
                    break;
                }
            }
        }
        float amount = (float) (event.getAmount() * mult);
        event.setAmount(amount);
        // Thirst (rf71): the attacker heals from what it deals.
        if (aa != null && !aa.blessings.isEmpty() && amount > 0 && attacker.isAlive()) {
            double thirst = Math.min(SignatureService.MAX_THIRST, SignatureService.total(aa.blessings, "thirst"));
            if (thirst > 0) attacker.heal((float) (Math.min(amount, victim.getHealth()) * thirst));
        }
        if (va == null) return;

        // Spite: attackers take a share back (as thorns, so two spiteful bearers can't bounce it forever).
        double spite = SignatureService.total(va.blessings, "spite");
        if (spite > 0 && attacker != null && !thorns && attacker.isAlive() && amount > 0) {
            attacker.hurt(victim.damageSources().thorns(victim), (float) (amount * spite));
        }
        // Leech: whoever laid it heals from what this creature takes. Doom (rf71) stores a share to deal again.
        if (!va.marks.isEmpty() && victim.level() instanceof ServerLevel level) {
            for (Afflictions.SignatureStacks s : va.marks.values()) {
                if (s.sig.has("doom")) {
                    s.doomStored += Math.min(amount, victim.getHealth()) * VariantHealth.density(victim) * s.sig.value("doom", s.state.stacks());
                }
                if (!s.sig.has("leech")) continue;
                LivingEntity owner = SignatureService.entity(level, s.owner);
                if (owner != null && owner.isAlive() && owner != victim) {
                    owner.heal((float) (Math.min(amount, victim.getHealth()) * s.sig.value("leech", s.state.stacks())));
                }
            }
        }
        // Rescue: a blow that would leave the bearer under 30% health spends it to heal first.
        if (victim.getHealth() - amount < victim.getMaxHealth() * SignatureParts.RESCUE_HEALTH) {
            for (Afflictions.SignatureStacks s : List.copyOf(va.blessings.values())) {
                if (!s.sig.consume().equals("rescue") || s.state.stacks() <= 0) continue;
                victim.heal((float) (s.sig.consumePower() * victim.getMaxHealth() * s.state.stacks() / s.sig.maxStacks()));
                SignatureService.spend(victim, s);
                break;
            }
        }

        TenetService.onHurt(victim, thorns ? null : attacker, amount); // rf119: vows note the hit, an endurer counts it

        // Stacks earned by this hit come after it, so the hit that fills a guard isn't the one it guards.
        if (attacker != null && !thorns) SignatureService.gainBlessing(victim, "struck");
        if (melee) {
            SignatureService.gainBlessing(attacker, "strike");
            SignatureService.onBlow(attacker, victim);
        }
    }

    /** The sprint trigger (rf71). */
    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        Player p = event.player;
        if (event.phase != TickEvent.Phase.END || p.level().isClientSide() || !p.isSprinting()) return;
        if (p.tickCount % SignatureParts.SPRINT_TICKS == 0) SignatureService.gainBlessing(p, "sprint");
    }

    /** Sour: healing on an afflicted creature is cut. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void heal(LivingHealEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide()) return;
        Afflictions.get(who).ifPresent(a -> {
            if (a.marks.isEmpty() && a.brands.isEmpty() && a.tenetScarred <= 0) return;
            // rf119: a blighting brand cuts healing as sour does, and so does a scarred vow's price.
            double sour = Math.min(0.9, SignatureService.total(a.marks, "sour") + TenetService.brandTotal(a, "blighted") + a.tenetScarred);
            if (sour > 0) event.setAmount((float) (event.getAmount() * (1 - sour)));
        });
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        Afflictions.get(dead).ifPresent(a -> {
            if (!a.marks.isEmpty()) SignatureService.onDeath(dead, a);
            TenetService.onDeath(dead, a); // rf119: what brands pay
        });
        if (event.getSource().getEntity() instanceof LivingEntity killer && killer != dead) {
            SignatureService.gainBlessing(killer, "kill");
            TenetService.onKill(killer, dead);
        }
    }

    @SubscribeEvent
    public static void block(ShieldBlockEvent event) {
        if (!event.getEntity().level().isClientSide()) SignatureService.gainBlessing(event.getEntity(), "block");
    }
}
