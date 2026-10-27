package com.jams.relicforge.bearer;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.config.ServerConfig;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.bearer.MobScaling;
import com.jams.relicforge.core.blight.HiveGrowth;
import com.jams.relicforge.core.drop.ChunkBudget;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.loot.ChunkRelicBudget;
import com.jams.relicforge.stats.StatService;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * rf382: hostile mobs grow with the players near where they spawn (the numbers, and why they trail the players, are in
 * core.bearer.MobScaling). A mob is measured once, as it spawns, before it is armed with relics (so its bearer roll
 * sees its level); the body changes and any artifact armour go on as it joins the world, after vanilla has dressed it.
 * The Blight scales its own creatures to players already, so a creature that turns sheds this ({@link #clear}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MobLevels {
    private MobLevels() {}

    /** Mobs that never scale (bosses with sheets of their own). */
    public static final TagKey<EntityType<?>> NO_SCALING = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("no_level_scaling"));
    /** Mobs that can spawn in artifact armour. */
    public static final TagKey<EntityType<?>> WEARS_ARTIFACTS = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("wears_artifacts"));

    /** In persistent data: {"Level": its level, "Pending": body and armour still to put on, "Armoured": wears artifacts}. */
    public static final String TAG = "relicforge_mob_level";

    /** Spawns that scale: the world's own, not eggs, commands, summons or worldgen (no players to measure there). */
    private static final Set<MobSpawnType> SCALED = EnumSet.of(MobSpawnType.NATURAL, MobSpawnType.SPAWNER, MobSpawnType.PATROL,
            MobSpawnType.REINFORCEMENT, MobSpawnType.JOCKEY);

    private static final UUID HEALTH = UUID.fromString("6d2f3b1a-8c4e-4a7d-9b25-31f0a5e0c381");
    private static final UUID ARMOUR = UUID.fromString("6d2f3b1a-8c4e-4a7d-9b25-31f0a5e0c382");
    private static final UUID TOUGHNESS = UUID.fromString("6d2f3b1a-8c4e-4a7d-9b25-31f0a5e0c383");
    private static final UUID KNOCKBACK = UUID.fromString("6d2f3b1a-8c4e-4a7d-9b25-31f0a5e0c384");

    /** A mob's scaled level (0 for one that never scaled). */
    public static int level(LivingEntity e) {
        CompoundTag d = e.getPersistentData();
        return d.contains(TAG) ? d.getCompound(TAG).getInt("Level") : 0;
    }

    /** The level mobs spawning at {@code mob}'s spot would take: the players within range, the nearest counting most. */
    public static int measure(ServerLevel level, Mob mob) {
        return measure(level, mob, MobScaling.RANGE);
    }

    /** {@link #measure} over the players within {@code range} (a Dragon's whole island). */
    public static int measure(ServerLevel level, Mob mob, double range) {
        List<Integer> levels = new ArrayList<>();
        List<Double> distances = new ArrayList<>();
        double r2 = range * range;
        for (ServerPlayer p : level.players()) {
            double d2 = p.distanceToSqr(mob);
            if (p.isSpectator() || p.isCreative() || d2 > r2) continue;
            levels.add(HiveGrowth.level(StatService.xp(p)));
            distances.add(Math.sqrt(d2));
        }
        if (levels.isEmpty()) return -1;
        return MobScaling.level(MobScaling.meets(levels.stream().mapToInt(Integer::intValue).toArray(),
                distances.stream().mapToDouble(Double::doubleValue).toArray()), ServerConfig.mobLevelScaling());
    }

    /** Max health without the scaling's share (what drop rarity and bearer loadouts read, so scaling can't lift them). */
    public static double baseMaxHealth(LivingEntity e) {
        AttributeInstance inst = e.getAttribute(Attributes.MAX_HEALTH);
        AttributeModifier m = inst == null ? null : inst.getModifier(HEALTH);
        return m == null ? e.getMaxHealth() : e.getMaxHealth() / (1 + m.getAmount());
    }

    /** Measures a spawning mob (before BearerEvents arms it, at LOW). */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (event.isSpawnCancelled()) return;
        Mob mob = event.getEntity();
        if (!(mob instanceof Enemy) || mob.getType().is(NO_SCALING) || !SCALED.contains(event.getSpawnType())) return;
        ServerLevel level = event.getLevel().getLevel();
        if (level.getDifficulty() == Difficulty.PEACEFUL || mob.getPersistentData().contains(TAG)) return;
        int scaled = measure(level, mob);
        if (scaled < 0) return; // nobody near: as it always was
        CompoundTag t = new CompoundTag();
        t.putInt("Level", scaled);
        t.putBoolean("Pending", true);
        mob.getPersistentData().put(TAG, t);
    }

    /**
     * rf473: sets the level a mob not yet in the world will take (a Backrooms Facsimile made for one player's Overtime
     * shift, which skips Forge's spawn event): put on as it joins, as a measured one's is. Before it's armed, so its
     * relics read it too.
     */
    public static void preset(Mob mob, int level) {
        CompoundTag t = new CompoundTag();
        t.putInt("Level", Math.max(0, level));
        t.putBoolean("Pending", true);
        mob.getPersistentData().put(TAG, t);
    }

    /** rf511: a boss that skips Forge's spawn event (a Mutant taking a deep Facsimile's place, an effigy's) takes the level of the players round it. */
    public static void presetBoss(ServerLevel level, Mob mob) {
        if (!mob.getPersistentData().contains(TAG)) preset(mob, Math.max(0, measure(level, mob)));
    }

    /** Puts the body changes and any armour on, once, as the measured mob first joins the world. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) return;
        CompoundTag d = mob.getPersistentData();
        if (!d.contains(TAG) || !d.getCompound(TAG).getBoolean("Pending")) return;
        CompoundTag t = d.getCompound(TAG);
        t.remove("Pending");
        int level = t.getInt("Level");
        attributes(mob, level);
        mob.setHealth(mob.getMaxHealth());
        if (event.getLevel() instanceof ServerLevel sl && dress(sl, mob, level)) t.putBoolean("Armoured", true);
        d.put(TAG, t);
    }

    /**
     * Nether/End step 8: sets a boss's level again where it stands (the Dragon, measured from the island's middle before
     * anyone was near, is measured once more as it's first struck), keeping the share of its health it has.
     */
    public static void rescale(Mob mob, int level) {
        CompoundTag d = mob.getPersistentData();
        CompoundTag t = d.getCompound(TAG);
        float share = mob.getHealth() / Math.max(1, mob.getMaxHealth());
        t.putInt("Level", Math.max(0, level));
        t.remove("Pending");
        d.put(TAG, t);
        attributes(mob, Math.max(0, level));
        mob.setHealth(Math.max(1, mob.getMaxHealth() * share));
    }

    /** At or above this level, a mob's first player target can have it measured again (rf557). */
    static final int REMEASURE_FROM = 10;

    /**
     * rf557 (audit P11 G, 10-16 item 12's remainder): a mob keeps the level it spawned with, so one that spawned beside a
     * veteran and then chased a new player out of a shared base kept the veteran's. The first time a scaled mob of level
     * {@link #REMEASURE_FROM}+ turns on a player who would meet it at less than half that, it is measured again where it
     * stands, once, and can only come down.
     */
    @SubscribeEvent
    public static void onTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(event.getNewTarget() instanceof ServerPlayer p)
                || !(mob.level() instanceof ServerLevel sl)) return;
        CompoundTag d = mob.getPersistentData();
        if (!d.contains(TAG)) return;
        CompoundTag t = d.getCompound(TAG);
        int was = t.getInt("Level");
        if (was < REMEASURE_FROM || t.getBoolean("Pending") || t.getBoolean("Remeasured")) return;
        int theirs = MobScaling.level(MobScaling.meets(new int[]{HiveGrowth.level(StatService.xp(p))}, new double[]{Math.max(1, p.distanceTo(mob))}),
                ServerConfig.mobLevelScaling());
        if (theirs * 2 >= was) return;
        t.putBoolean("Remeasured", true);
        int now = measure(sl, mob);
        if (now >= 0 && now < was) {
            float share = mob.getHealth() / Math.max(1, mob.getMaxHealth());
            t.putInt("Level", now);
            attributes(mob, now);
            mob.setHealth(Math.max(1, mob.getMaxHealth() * share));
        }
        d.put(TAG, t);
    }

    private static void attributes(Mob mob, int level) {
        boolean boss = mob instanceof com.jams.relicforge.entity.MutantFacsimile m ? !m.isMount()
                : mob instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon || mob instanceof net.minecraft.world.entity.boss.wither.WitherBoss;
        double health = boss ? MobScaling.bossHealth(level) : MobScaling.health(level);
        modifier(mob, Attributes.MAX_HEALTH, HEALTH, "Scaled to players", health - 1, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(mob, Attributes.ARMOR, ARMOUR, "Scaled to players", MobScaling.armour(level), AttributeModifier.Operation.ADDITION);
        modifier(mob, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, "Scaled to players", MobScaling.toughness(level), AttributeModifier.Operation.ADDITION);
        modifier(mob, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, "Scaled to players", MobScaling.knockback(level), AttributeModifier.Operation.ADDITION);
    }

    private static void modifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        inst.removeModifier(id);
        if (amount != 0) inst.addPermanentModifier(new AttributeModifier(id, name, amount, op));
    }

    /** Takes the scaling off (the Blight has taken the creature and scales it its own way). */
    public static void clear(LivingEntity e) {
        if (!e.getPersistentData().contains(TAG)) return;
        CompoundTag t = e.getPersistentData().getCompound(TAG);
        t.putInt("Level", 0);
        t.remove("Pending");
        e.getPersistentData().put(TAG, t); // kept (Armoured still counts its drops), so it is never measured again
        modifier(e, Attributes.MAX_HEALTH, HEALTH, "", 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(e, Attributes.ARMOR, ARMOUR, "", 0, AttributeModifier.Operation.ADDITION);
        modifier(e, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, "", 0, AttributeModifier.Operation.ADDITION);
        modifier(e, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, "", 0, AttributeModifier.Operation.ADDITION);
        if (e.getHealth() > e.getMaxHealth()) e.setHealth(e.getMaxHealth());
    }

    // --- artifact armour -----------------------------------------------------------------------------------

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final ArtifactKind[] KINDS = {ArtifactKind.HELMET, ArtifactKind.CHESTPLATE, ArtifactKind.LEGGINGS, ArtifactKind.BOOTS};

    /** Maybe dresses an armour-wearing mob in artifact pieces (Common or Uncommon) in place of what vanilla gave it. */
    private static boolean dress(ServerLevel sl, Mob mob, int level) {
        if (!mob.getType().is(WEARS_ARTIFACTS)) return false;
        SeededRandom rng = new SeededRandom(mob.getRandom().nextLong() ^ mob.getUUID().getLeastSignificantBits());
        double chance = MobScaling.armourChance(level) * ServerConfig.mobArtifactArmourMultiplier()
                * ChunkRelicBudget.share(sl, mob.blockPosition()); // farmed chunks dress fewer
        if (!rng.chance(chance)) return false;
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
        for (int i = order.size() - 1; i > 0; i--) java.util.Collections.swap(order, i, rng.nextInt(i + 1));
        int pieces = MobScaling.armourPieces(rng, level);
        boolean any = false;
        for (int i = 0; i < pieces; i++) {
            int s = order.get(i);
            ArtifactGenerator.Request req = ArtifactGenerator.Request.of(MobScaling.armourRarity(rng, level), ArtifactGenerator.Source.BEARER)
                    .kind(KINDS[s]);
            var genome = RelicContent.artifactGenerator().generate(rng.nextLong(), req);
            if (genome.isEmpty()) continue;
            mob.setItemSlot(SLOTS[s], ArtifactNbt.toStack(genome.get()));
            mob.setDropChance(SLOTS[s], MobScaling.ARMOUR_DROP);
            any = true;
        }
        return any;
    }

    // --- in a fight ----------------------------------------------------------------------------------------

    /** The damage cut: a share of every blow shrugged off (not /kill or the void). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        int level = level(e);
        if (level > 0) event.setAmount((float) (event.getAmount() * (1 - MobScaling.resistance(level))));
    }

    /** A worn artifact that drops spends the chunk's relic budget like any other artifact drop (rf374), within the kill's one charge. */
    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || !e.getPersistentData().getCompound(TAG).getBoolean("Armoured")) return;
        for (ItemEntity drop : event.getDrops()) {
            ItemStack stack = drop.getItem();
            if (stack.getItem() instanceof ArtifactItem) ChunkRelicBudget.spendKill(e, ChunkBudget.ARTIFACT); // the kill's one charge (rf396)
        }
    }
}
