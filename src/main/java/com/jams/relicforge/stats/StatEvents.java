package com.jams.relicforge.stats;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.StatBook;
import com.jams.relicforge.core.stats.XpRules;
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

    /**
     * Kills pay Assimilation XP (relic bearers, Facsimiles, vanilla hostiles and bosses; none spawned by another, nor
     * anyone's thrall or summon). Audit 2026-10-25 (P1, Q3 A): to everyone who struck it (a pet's or thrall's blow counts
     * for its owner), split evenly with a catch-up for a player well behind their Crew (stats.KillPay); a boss pays each
     * of them in full. An ordinary kill in a farmed chunk pays as little as its loot does (rf374 share, never under a
     * quarter). XP balancing pass (2026-10-29, core.stats.XpRules): Facsimiles and vanilla hostiles pay by the striker's
     * level, a boss pays levels at each fighter's level (half for a kind they've killed before), and the first kill of
     * each hostile kind pays a fifth of a level.
     */
    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || victim instanceof net.minecraft.world.entity.player.Player) return;
        ServerPlayer player = com.jams.relicforge.pvp.PvpZones.playerBehind(event.getSource().getEntity());
        if (player == null && victim.getKillCredit() instanceof ServerPlayer credit) player = credit;
        if (player == null) return;
        // rf298: nothing for a brood spawn, a boss's shed, a thrall or a power's summon: those come by the dozen (a farm).
        if (victim instanceof com.jams.relicforge.entity.Facsimile f && (f.isMinion() || f.isThrall())) return;
        if (com.jams.relicforge.effect.Summons.summoned(victim)) return;
        XpRules.Boss boss = null;
        String bossKind = null;
        if (victim instanceof com.jams.relicforge.entity.DepartmentHead h) {
            boss = XpRules.Boss.DEPARTMENT_HEAD;
            bossKind = "head:" + h.levelId(); // each Head is its own kind
        } else if (victim instanceof com.jams.relicforge.entity.MutantFacsimile) boss = XpRules.Boss.MUTANT; // an Effigy's too
        else if (victim instanceof com.jams.relicforge.entity.Leviathan) boss = XpRules.Boss.LEVIATHAN;
        else if (victim instanceof com.jams.relicforge.entity.Doppelganger && com.jams.relicforge.rune.Reflections.known(victim.getUUID()))
            boss = XpRules.Boss.REFLECTION;
        long bearer = 0;
        RelicBearer b = RelicBearer.get(victim).filter(RelicBearer::bears).orElse(null);
        if (b != null) {
            List<Rarity> rarities = new ArrayList<>();
            for (int i = 0; i < b.count(); i++) rarities.add(b.genome(i).rarity());
            bearer = Assimilation.bearerKill(rarities, b.elite());
        }
        if (boss != null) {
            KillPay.boss(KillPay.fought(victim, player), boss, bossKind, bearer);
            return;
        }
        boolean facsimile = victim instanceof com.jams.relicforge.entity.Facsimile;
        boolean vanilla = !facsimile && vanillaHostile(victim);
        List<ServerPlayer> strikers = KillPay.strikers(victim, player);
        if (victim instanceof net.minecraft.world.entity.monster.Enemy) KillPay.bestiary(strikers, victim.getType());
        if (!facsimile && !vanilla && bearer == 0) return;
        double share = com.jams.relicforge.loot.ChunkRelicBudget.killShare(victim);
        // rf473: the Backrooms pays less for everything killed in it (core.backrooms.Overtime).
        double overtime = com.jams.relicforge.backrooms.Backrooms.inside(victim.level()) ? com.jams.relicforge.core.backrooms.Overtime.XP : 1;
        int mobLevel = com.jams.relicforge.bearer.MobLevels.level(victim);
        long flat = bearer;
        KillPay.split(strikers, p -> {
            int level = StatService.level(p);
            long xp = flat + (facsimile ? XpRules.facsimile(level) : 0) + (vanilla ? XpRules.vanilla(mobLevel, level) : 0);
            return Math.round(com.jams.relicforge.core.stats.KillXp.farmed(xp, share) * overtime);
        });
    }

    /**
     * X2: a Relic Forge advancement pays a share of a level by its frame (a task a tenth, a goal a fifth, a challenge two
     * fifths), never a recipe's nor a level's own. Silent but for the usual XP line.
     */
    @SubscribeEvent
    public static void advancement(net.minecraftforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var adv = event.getAdvancement();
        if (adv.getDisplay() == null || !XpRules.advancementPays(adv.getId().toString())) return;
        StatService.award(p, XpRules.advancement(adv.getDisplay().getFrame().getName(), StatService.level(p)));
    }

    /** Marks a mob a spawner made: it pays no kill XP of its own (X1: a mob farm is not a source). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void spawned(net.minecraftforge.event.entity.living.MobSpawnEvent.FinalizeSpawn event) {
        if (!event.isSpawnCancelled() && event.getSpawnType() == net.minecraft.world.entity.MobSpawnType.SPAWNER)
            event.getEntity().getPersistentData().putBoolean(SPAWNER_BORN, true);
    }

    private static final String SPAWNER_BORN = "relicforge:spawner_born";

    /**
     * X1: a hostile that isn't the mod's own (those pay by their own rules), not born of a spawner, and not blighted
     * (the Blight pays for those, blight.BlightRewards).
     */
    static boolean vanillaHostile(LivingEntity e) {
        if (!(e instanceof net.minecraft.world.entity.monster.Enemy)) return false;
        var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        if (key == null || key.getNamespace().equals(RelicForge.MODID)) return false;
        if (e.getPersistentData().getBoolean(SPAWNER_BORN)) return false;
        return com.jams.relicforge.blight.Blight.get(e) == null;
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
            boolean crit = com.jams.relicforge.leaf.margin.MarginKeys.mayCrit(attacker) && StatEffects.crit(attacker, victim);
            double critMultiplier = com.jams.relicforge.leaf.margin.MarginKeys.critMultiplier(attacker, StatBook.critMultiplier(StatValues.derived(attacker)));
            if (crit) {
                amount *= (float) critMultiplier;
                StatEffects.critFlourish(attacker.serverLevel(), victim);
            }
            // The Margin's Rubrics and Seals on a melee blow (Plain Strokes, Bare Knuckle, Wild Swing, Spellblade Pommel).
            amount = com.jams.relicforge.leaf.margin.MarginKeys.melee(attacker, victim, amount, crit, critMultiplier);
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

    /**
     * A death costs a tenth of the way made toward the next level (Jams 2026-11-03, core.stats.XpRules.deathLoss): some
     * weight to throwing yourself at a boss again and again. Silent, and never a level. Taken from the dying body's
     * core before the respawned one copies it.
     */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void playerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return;
        SpatialCore.get(p).ifPresent(core -> core.stats().loseXp(XpRules.deathLoss(core.stats().xp())));
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> core.stats().markDirty());
    }
}
