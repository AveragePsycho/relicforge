package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.signature.SignatureParts;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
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
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SignatureEvents {
    private SignatureEvents() {}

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
        }
        if (aa != null) {
            raise += SignatureService.total(aa.blessings, "fervor");
            weaken += SignatureService.total(aa.marks, "weaken");
        }
        double mult = (1 + Math.min(SignatureService.MAX_RAISE, raise)) * (1 - Math.min(SignatureService.MAX_WARD, ward))
                * (1 - Math.min(SignatureService.MAX_WEAKEN, weaken));
        // Unleash on melee blows (relic hits spend it in PayloadApplier).
        if (melee && aa != null && !aa.blessings.isEmpty()) mult *= SignatureService.unleash(attacker);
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
        if (va == null) return;

        // Spite: attackers take a share back (as thorns, so two spiteful bearers can't bounce it forever).
        double spite = SignatureService.total(va.blessings, "spite");
        if (spite > 0 && attacker != null && !thorns && attacker.isAlive() && amount > 0) {
            attacker.hurt(victim.damageSources().thorns(victim), (float) (amount * spite));
        }
        // Leech: whoever laid it heals from what this creature takes.
        if (!va.marks.isEmpty() && victim.level() instanceof net.minecraft.server.level.ServerLevel level) {
            for (Afflictions.SignatureStacks s : va.marks.values()) {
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

        // Stacks earned by this hit come after it, so the hit that fills a guard isn't the one it guards.
        if (attacker != null && !thorns) SignatureService.gainBlessing(victim, "struck");
        if (melee) SignatureService.gainBlessing(attacker, "strike");
    }

    /** Sour: healing on an afflicted creature is cut. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void heal(LivingHealEvent event) {
        LivingEntity who = event.getEntity();
        if (who.level().isClientSide()) return;
        Afflictions.get(who).ifPresent(a -> {
            if (a.marks.isEmpty()) return;
            double sour = Math.min(0.9, SignatureService.total(a.marks, "sour"));
            if (sour > 0) event.setAmount((float) (event.getAmount() * (1 - sour)));
        });
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        Afflictions.get(dead).ifPresent(a -> {
            if (!a.marks.isEmpty()) SignatureService.onDeath(dead, a);
        });
        if (event.getSource().getEntity() instanceof LivingEntity killer && killer != dead) SignatureService.gainBlessing(killer, "kill");
    }

    @SubscribeEvent
    public static void block(ShieldBlockEvent event) {
        if (!event.getEntity().level().isClientSide()) SignatureService.gainBlessing(event.getEntity(), "block");
    }
}
