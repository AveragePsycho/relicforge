package com.jams.relicforge.stats;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Assimilation XP for kills, melee crits, element resistance, and keeping the client in step. */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StatEvents {
    private StatEvents() {}

    /** Relic bearers, Facsimiles and the Mutant (none spawned by another, nor anyone's thrall or summon) pay Assimilation XP to whoever kills them. */
    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || !(event.getSource().getEntity() instanceof ServerPlayer player) || player == victim) return;
        // rf298: nothing for a brood spawn, a boss's shed, a thrall or a power's summon: those come by the dozen (a farm).
        if (victim instanceof com.jams.relicforge.entity.Facsimile f && (f.isMinion() || f.isThrall())) return;
        if (com.jams.relicforge.effect.Summons.summoned(victim)) return;
        long xp = 0;
        if (victim instanceof com.jams.relicforge.entity.MutantFacsimile) xp += Assimilation.MUTANT;
        else if (victim instanceof com.jams.relicforge.entity.Facsimile) xp += Assimilation.FACSIMILE;
        RelicBearer b = RelicBearer.get(victim).filter(RelicBearer::bears).orElse(null);
        if (b != null) {
            List<Rarity> rarities = new ArrayList<>();
            for (int i = 0; i < b.count(); i++) rarities.add(b.genome(i).rarity());
            xp += Assimilation.bearerKill(rarities, b.elite());
        }
        // rf473: the Backrooms pays less for everything killed in it (core.backrooms.Overtime).
        if (com.jams.relicforge.backrooms.Backrooms.inside(victim.level())) xp = Math.round(xp * com.jams.relicforge.core.backrooms.Overtime.XP);
        if (xp > 0) StatService.award(player, xp);
    }

    /** Players' melee blows can crit (on top of vanilla's jump crits); elemental damage taken is resisted. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        DamageSource source = event.getSource();
        float amount = event.getAmount();
        // A conjured weapon's blow is a relic hit, which rolls its own crit: don't roll twice.
        // rf270: a grown weapon's sweep is part of the blow that made it, so it neither crits nor fires blow rules again.
        if (source.getEntity() instanceof ServerPlayer attacker && attacker != victim
                && !com.jams.relicforge.sigil.SigilPowers.sweeping()
                && com.jams.relicforge.artifact.ArtifactRules.meleeBlow(source, attacker)) {
            boolean crit = StatEffects.crit(attacker, victim);
            if (crit) {
                amount *= (float) StatBook.critMultiplier(StatValues.derived(attacker));
                StatEffects.critFlourish(attacker.serverLevel(), victim);
            }
            // The wielded artifact's hit and crit rules (depth pass, step 3).
            com.jams.relicforge.artifact.ArtifactRules.blow(attacker, victim, crit);
            com.jams.relicforge.sigil.SigilPowers.melee(attacker, victim, amount); // rf270: a grown weapon's sweep
        }
        amount = StatEffects.resisted(victim, source, amount);
        if (victim instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> core.stats().hurtAt(p.level().getGameTime()));
        if (amount != event.getAmount()) event.setAmount(amount);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) rebase(p);
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> {
            core.stats().markDirty();
            StatService.sync(p, core);
        });
    }

    /**
     * rf383: a player's saved attributes keep the base they were made with, so one from before the rebalance
     * would still have 100 Mana and Stamina built in. Mana and Stamina bases are never set on purpose (gear,
     * stats and effects use modifiers), so they go back to the attribute's own default.
     */
    static void rebase(ServerPlayer p) {
        for (var attr : java.util.List.of(com.jams.relicforge.registry.ModAttributes.MAX_MANA, com.jams.relicforge.registry.ModAttributes.MANA_REGEN,
                com.jams.relicforge.registry.ModAttributes.MAX_STAMINA, com.jams.relicforge.registry.ModAttributes.STAMINA_REGEN)) {
            net.minecraft.world.entity.ai.attributes.AttributeInstance inst = p.getAttribute(attr.get());
            if (inst != null && inst.getBaseValue() != attr.get().getDefaultValue()) inst.setBaseValue(attr.get().getDefaultValue());
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> core.stats().markDirty());
    }
}
