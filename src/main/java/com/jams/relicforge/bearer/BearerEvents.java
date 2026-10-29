package com.jams.relicforge.bearer;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.ConjuredForms;
import com.jams.relicforge.cast.Infusions;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.bearer.BearerConfig;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Wires relic bearers into the game: attaches the capability to every mob, rolls a spawning mob's
 * relics once, gives bearers their casting goal, ticks them, lets a hard hit break a wind-up,
 * delivers a bearer's conjured-weapon blows, and drops its relics when a player kills it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BearerEvents {
    private BearerEvents() {}

    private static final ResourceLocation ID = RelicForge.id("relic_bearer");
    /** Creatures whose relics never drop, and who get no extra relic or shard drops (bosses with loot of their own). */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> KEEPS_RELICS =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, RelicForge.id("keeps_relics"));

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void registerCapabilities(RegisterCapabilitiesEvent event) {
            event.register(RelicBearer.class);
        }
    }

    @SubscribeEvent
    public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Mob) {
            RelicBearerProvider provider = new RelicBearerProvider();
            event.addCapability(ID, provider);
            event.addListener(provider::invalidate);
        }
    }

    // --- spawning ---------------------------------------------------------------------------------

    /** The one roll a mob ever gets: on its first spawn, by the odds in the bearers datapack. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        Mob mob = event.getEntity();
        if (event.isSpawnCancelled()) return;
        RelicBearer b = RelicBearer.get(mob).orElse(null);
        if (b == null || b.rolled()) return;
        b.markRolled();
        if (mob instanceof com.jams.relicforge.entity.Facsimile) return; // it arms itself, from its body
        BearerConfig cfg = BearerData.config();
        if (!cfg.spawnReasons().contains(event.getSpawnType().name().toLowerCase(Locale.ROOT))) return;
        if (cfg.hostileOnly() && !(mob instanceof Enemy)) return;

        ServerLevel level = event.getLevel().getLevel();
        Predicate<String> match = BearerData.matcher(mob.getType());
        double multiplier = cfg.entityMultiplier(match)
                * cfg.dimensions().getOrDefault(level.dimension().location().toString(), 1.0)
                * com.jams.relicforge.config.ServerConfig.bearerSpawnMultiplier() // the server admin's dial
                * com.jams.relicforge.loot.ChunkRelicBudget.share(level, mob.blockPosition()) // rf374: farmed chunks arm fewer
                * com.jams.relicforge.core.bearer.MobScaling.bearerOdds(MobLevels.level(mob)); // rf382: a little more near stronger players
        if (multiplier <= 0) return;
        BlockPos spawn = level.getSharedSpawnPos();
        double dx = mob.getX() - spawn.getX(), dz = mob.getZ() - spawn.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        double depth = Math.max(0, level.getSeaLevel() - mob.getY());
        BearerRules.Situation at = new BearerRules.Situation(level.getDifficulty().getId(),
                event.getDifficulty().getSpecialMultiplier(), distance, depth, multiplier);
        SeededRandom rng = new SeededRandom(mob.getRandom().nextLong() ^ mob.getUUID().getMostSignificantBits());
        if (!rng.chance(BearerRules.spawnChance(cfg.settings(), at))) return;
        arm(mob, b, rng, cfg.settings(), distance, cfg.affinityOf(match), null);
        if (b.bears()) com.jams.relicforge.loot.ChunkRelicBudget.markHome(mob);
    }

    /**
     * Gives a mob its relics: rolled from the loadout (or all of {@code rarity}), each one
     * re-rolled if this mob couldn't use it (a skeleton gets no conjured blade).
     */
    public static void arm(Mob mob, RelicBearer b, SeededRandom rng, BearerRules.Settings s, double distance,
                           Set<String> affinity, Rarity rarity) {
        arm(mob, b, rng, s, distance, affinity, rarity, null);
    }

    /**
     * As above, on a Backrooms floor (rf281, core.backrooms.FloorStock): each relic may be built around one of the floor's
     * entries (90A), and the floor's lean joins the mob's.
     */
    public static void arm(Mob mob, RelicBearer b, SeededRandom rng, BearerRules.Settings s, double distance,
                           Set<String> affinity, Rarity rarity, @javax.annotation.Nullable FloorStock.Floor floor) {
        BearerRules.Loadout loadout = BearerRules.loadout(rng, s, MobLevels.baseMaxHealth(mob), distance, MobLevels.level(mob));
        if (floor != null) {
            affinity = new java.util.TreeSet<>(affinity);
            affinity.addAll(floor.affinity());
        }
        double floorChance = floor == null ? 0 : loadout.elite() ? FloorStock.ELITE_CHANCE : FloorStock.CHANCE;
        for (Rarity r : loadout.rarities()) {
            Rarity want = rarity != null ? rarity : r;
            RelicGenome g = null;
            AxisEntry stock = floorChance > 0 && rng.chance(floorChance)
                    ? FloorStock.pick(FloorStock.stock(RelicContent.pool(), floor, want), rng) : null;
            for (int tries = 0; tries < 6 && g == null; tries++) {
                // A floor entry that this mob can't use gives way to an ordinary relic for the last tries.
                RelicGenome candidate = stock != null && tries < 3
                        ? RelicContent.generator().generateWith(want, rng.nextLong(), affinity, stock)
                        : RelicContent.generator().generate(want, rng.nextLong(), affinity);
                if (BearerService.usable(mob, candidate)) g = candidate;
            }
            if (g == null) continue;
            if (loadout.level() > 1) g = g.withLevel(loadout.level());
            b.add(RelicNbt.toStack(g));
        }
        b.setElite(loadout.elite() && b.count() > 1);
        if (b.elite() && !mob.hasCustomName()) {
            mob.setCustomName(Component.translatable("bearer.relicforge.elite", mob.getType().getDescription(), b.genome(0).name()));
        }
        if (mob.isAddedToWorld()) armed(mob, b);
    }

    /** Takes a mob's relics away cleanly: back goes what it held, off goes any infusion, then the shimmer. */
    public static void disarm(Mob mob, RelicBearer b) {
        BearerArms.restore(mob, b);
        Infusions.forget(mob);
        MobRoles.clear(mob);
        b.clear();
        armed(mob, b);
    }

    /** After a live mob's relics change: give it the casting goal and tell watchers (an empty list clears the shimmer). */
    public static void armed(Mob mob, RelicBearer b) {
        if (b.bears()) addGoal(mob);
        BearerService.sync(mob, b);
    }

    private static void addGoal(Mob mob) {
        boolean has = mob.goalSelector.getAvailableGoals().stream().anyMatch(w -> w.getGoal() instanceof CastRelicGoal);
        if (!has) mob.goalSelector.addGoal(CastRelicGoal.PRIORITY, new CastRelicGoal(mob));
    }

    /** Goals aren't saved: a bearer gets its casting goal back whenever it enters a level. */
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) return;
        RelicBearer.get(mob).filter(RelicBearer::bears).ifPresent(b -> addGoal(mob));
    }

    /** Unloading, dying or despawning: drop whatever per-caster bookkeeping the runtime kept for it. */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) return;
        if (Infusions.isInfused(mob)) Infusions.forget(mob);
        ConjuredForms.forget(mob.getUUID());
        com.jams.relicforge.cast.EffectPrimitives.forget(mob.getUUID());
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof Mob mob && event.getEntity() instanceof ServerPlayer watcher) {
            BearerService.bearer(mob).ifPresent(b -> BearerService.syncTo(watcher, mob, b));
        }
    }

    // --- living ---------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        RelicBearer.get(mob).filter(RelicBearer::bears).ifPresent(b -> BearerService.tick(mob, b));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        // A hard hit during the wind-up breaks the cast.
        BearerService.bearer(victim).ifPresent(b -> {
            // rf557 (audit P11 G): measured on its health before level scaling, so a strong mob is as interruptible as a weak one
            if ((b.windingUp() || b.pressing()) && event.getAmount() >= MobLevels.baseMaxHealth(victim) * BearerRules.INTERRUPT_SHARE) {
                BearerService.interrupt((Mob) victim, b);
            }
        });
        // A bearer's blow with its own conjured weapon delivers the relic, as a player's does.
        DamageSource source = event.getSource();
        if (source.getEntity() instanceof Mob attacker && source.getDirectEntity() == attacker
                && (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))
                && BearerArms.holdsOwn(attacker)) {
            ConjuredForms.meleeHit(attacker, attacker.getMainHandItem(), victim);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) return;
        BearerService.bearer(mob).ifPresent(b -> {
            BearerArms.restore(mob, b);
            b.windupSlot = b.toggled = b.channeling = b.kitSlot = b.markSlot = -1;
            Infusions.forget(mob);
            if (event.getSource().getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/bearer");
        });
    }

    /**
     * A player's kill frees the relics: the first usually drops, the others less often. rf374: the
     * odds shrink with the chunk's relic budget, and the kill spends from it (one charge for the whole kill, rf396).
     */
    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !event.isRecentlyHit()) return;
        if (mob.getType().is(KEEPS_RELICS)) return; // a boss's relics stay with it
        BearerService.bearer(mob).ifPresent(b -> {
            BearerRules.Settings s = BearerData.config().settings();
            double share = com.jams.relicforge.loot.ChunkRelicBudget.killShare(mob);
            com.jams.relicforge.loot.ChunkRelicBudget.bearerKilled(level, mob);
            // rf473: in the Backrooms they keep hold of their relics far more often.
            boolean backrooms = com.jams.relicforge.backrooms.Backrooms.inside(level);
            double first = backrooms ? com.jams.relicforge.core.backrooms.Overtime.FIRST_DROP : s.dropChance();
            double extra = backrooms ? com.jams.relicforge.core.backrooms.Overtime.EXTRA_DROP : s.extraDropChance();
            // New Leaf, Smith-Born: a walker's kill frees shards, never the relic itself.
            boolean smith = com.jams.relicforge.leaf.LeafPaths.walks(event.getSource().getEntity(), com.jams.relicforge.core.leaf.Path.SMITH_BORN);
            for (int i = 0; i < b.count(); i++) {
                double chance = (i == 0 ? first : extra) * share;
                if (mob.getRandom().nextDouble() >= chance) continue;
                net.minecraft.world.item.ItemStack freed = b.relic(i).copy();
                if (smith) freed = com.jams.relicforge.item.RelicShardItem.create(com.jams.relicforge.item.RelicNbt.fromStack(freed)
                        .map(com.jams.relicforge.core.relic.RelicGenome::rarity).orElse(com.jams.relicforge.core.relic.Rarity.COMMON),
                        java.util.Set.of(), com.jams.relicforge.core.leaf.PathRules.SMITH_SHARDS_PER_RELIC
                                + com.jams.relicforge.leaf.ascend.AscendSmith.shards(event.getSource().getEntity()));
                ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY() + 0.5, mob.getZ(), freed);
                drop.setDefaultPickUpDelay();
                event.getDrops().add(drop);
            }
        });
    }
}
