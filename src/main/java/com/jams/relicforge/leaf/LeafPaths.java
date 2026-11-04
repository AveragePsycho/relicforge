package com.jams.relicforge.leaf;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * New Leaf: what each Path does to a run, game side. The numbers are {@link PathRules}; cast costs bend in
 * {@code SpatialCore.profile} and Few Relics' dark seats in {@code SpatialCore.leafMask}. Everything here is rebuilt
 * from the Path each second (transient modifiers), so changing Path or logging out leaves nothing behind.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LeafPaths {
    private LeafPaths() {}

    /** Bloodcaster: the Mana each walker's pool was left at last tick (what a cast spends shows as a drop). */
    private static final Map<UUID, Double> BLOOD = new HashMap<>();
    /** Duelist: the last creature each walker struck. */
    private static final Map<UUID, UUID> MARKED = new HashMap<>();
    /** Blightborn: when each walker last struck a creature of the Blight (it remembers them a while). */
    private static final Map<UUID, Long> STRUCK_BLIGHT = new HashMap<>();
    /** Lost: walkers who died and wake in the Lobby on their next tick. */
    private static final Set<UUID> WAKE_LOST = new HashSet<>();
    /** Alchemist: until when each walker's casts are strengthened by a dose (game time). */
    private static final Map<UUID, Long> EMPOWERED = new HashMap<>();
    /** Blightborn: how long the Blight remembers a blow (ticks). */
    static final int BLIGHT_GRUDGE = 600;

    /** {@code p} just turned a page onto {@code path}. */
    static void turned(ServerPlayer p, Path path) {
        BLOOD.remove(p.getUUID());
        MARKED.remove(p.getUUID());
        SpatialCore.get(p).ifPresent(core -> {
            core.refreshLoadout(); // Few Relics darkens seats; any other Path lights them again
            apply(p, core, path);
            core.refill(p);
        });
        if (path == Path.BLIGHTBORN) com.jams.relicforge.blight.spine.SpineThreads.awakenNow(p);
        com.jams.relicforge.research.Research.titlesChanged(p); // Hollow, Many Names: the titles' pieces follow
    }

    // --- every tick ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        SpatialCore.get(p).ifPresent(core -> tick(p, core));
    }

    private static void tick(ServerPlayer p, SpatialCore core) {
        Path path = core.stats().leaf().path();
        boolean wet = com.jams.relicforge.leaf.ascend.AscendTide.wet(p); // the Ascendancy's Downpour counts rain
        core.leafWet(path == Path.TIDEBOUND && wet);
        if (p.tickCount % 20 == 0) apply(p, core, path);
        if (path == null) return;
        if (WAKE_LOST.remove(p.getUUID()) && path == Path.LOST && p.isAlive())
            com.jams.relicforge.backrooms.Backrooms.drop(p, com.jams.relicforge.backrooms.Backrooms.Cause.LOST);
        switch (path) {
            case BLOODCASTER -> blood(p, core);
            case TIDEBOUND -> {
                if (wet && p.getAirSupply() < p.getMaxAirSupply()) p.setAirSupply(p.getMaxAirSupply());
            }
            case BARE_SOUL -> bareSoul(p, core);
            case FERAL -> {
                if (p.tickCount % 10 == 0 && !p.isCreative()) feral(p);
            }
            case WARDEN_OF_BEASTS -> {
                if (p.tickCount % 40 == 0) warden(p, core);   // audit 2026-11-04 finding 12: every 2 s, not every second
            }
            default -> { }
        }
    }

    /**
     * Bloodcaster: the Mana pool is the walker's health ({@link PathRules#BLOOD_MANA_PER_HEALTH} a point, all but the
     * last point of health). Whatever a cast spends from it since last tick comes off their health.
     */
    private static void blood(ServerPlayer p, SpatialCore core) {
        var pool = core.pool(ResourceKind.MANA);
        Double was = BLOOD.get(p.getUUID());
        if (was != null && pool.current() < was - 1e-6 && p.isAlive()) {
            // The Ascendancy's Thin Blood, Clot and Red Tithe take their share off it.
            float cost = com.jams.relicforge.leaf.ascend.AscendBlood.paid(p, (float) ((was - pool.current()) / PathRules.BLOOD_MANA_PER_HEALTH));
            float before = p.getHealth();
            p.setHealth(Math.max(1f, before - cost));
            // Pain: no velocity resync (it stalled you mid-move) and a heartbeat in place of the hurt tilt.
            com.jams.relicforge.juice.Pain.spent(p, (before - p.getHealth()) / Math.max(1f, p.getMaxHealth()));
        }
        double mirror = Math.max(0, (p.getHealth() - 1) * PathRules.BLOOD_MANA_PER_HEALTH);
        double max = bloodMax(p);
        pool.set(Math.min(mirror, max), max);
        BLOOD.put(p.getUUID(), pool.current());
        core.markResourcesDirty();
    }

    /**
     * Bloodcaster: puts the Mana max exactly on the walker's health ({@link PathRules#bloodPool}) and answers it. The
     * Path's modifier is solved against whatever else bends Mana: a Title's share of Mana multiplies every flat modifier,
     * this one included, so a flat "health minus everything else" fell further short with each point of Intellect, and
     * a relic reserve or a Mana gear piece moved the cap off health too. Intellect's Mana is now simply cancelled (its
     * element power stays); the cost gate is the health left. Re-solved only when the max has drifted (no churn).
     */
    static double bloodMax(ServerPlayer p) {
        net.minecraft.world.entity.ai.attributes.Attribute attr = ModAttributes.MAX_MANA.get();
        double target = PathRules.bloodPool(p.getMaxHealth());
        double now = SpatialCore.max(p, ResourceKind.MANA);
        if (Math.abs(now - target) < 1e-4) return now;
        set(p, attr, MANA_MAX, 0, AttributeModifier.Operation.ADDITION);
        double at0 = SpatialCore.max(p, ResourceKind.MANA);
        set(p, attr, MANA_MAX, 1, AttributeModifier.Operation.ADDITION);
        double at1 = SpatialCore.max(p, ResourceKind.MANA);
        set(p, attr, MANA_MAX, PathRules.bloodOffset(target, at0, at1), AttributeModifier.Operation.ADDITION);
        return SpatialCore.max(p, ResourceKind.MANA);
    }

    /** Bare Soul: armour won't stay on; a ward of Resolve and Vitality regrows (as absorption) once out of the fight. */
    private static void bareSoul(ServerPlayer p, SpatialCore core) {
        if (p.tickCount % 10 == 0 && !p.isCreative()) {
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack worn = p.getItemBySlot(slot);
                if (worn.isEmpty()) continue;
                p.setItemSlot(slot, ItemStack.EMPTY);
                if (!p.getInventory().add(worn)) p.drop(worn, false);
                p.playNotifySound(SoundEvents.ARMOR_EQUIP_GENERIC, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 0.6f);
            }
        }
        if (p.tickCount % 20 != 0) return;
        double ward = bareWard(p, core);
        long now = p.level().getGameTime();
        // The Ascendancy's Breathe In regrows it mid-fight; Second Hide twice as fast.
        boolean regrow = core.stats().outOfCombat(now) || com.jams.relicforge.leaf.ascend.AscendBare.breathes(p, core.stats(), now);
        if (regrow && p.getAbsorptionAmount() < ward) {
            p.setAbsorptionAmount((float) Math.min(ward, p.getAbsorptionAmount() + PathRules.WARD_REGROW_PER_SECOND
                    * com.jams.relicforge.leaf.ascend.AscendBare.regrowBy(p)));
            if (p.getAbsorptionAmount() >= ward) com.jams.relicforge.leaf.ascend.AscendBare.regrown(p);
        }
    }

    /** Bare Soul: the ward {@code p} carries (the Ascendancy's Wardstone makes it bigger). */
    public static double bareWard(ServerPlayer p, SpatialCore core) {
        return PathRules.ward(core.stats().spent(Attribute.RESOLVE), core.stats().spent(Attribute.VITALITY))
                * com.jams.relicforge.leaf.ascend.AscendBare.wardBy(p);
    }

    /** Feral: a weapon or tool in either hand slips into the pack (or to the ground, if the pack is full). */
    private static void feral(ServerPlayer p) {
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            ItemStack held = p.getItemInHand(hand);
            if (!gear(held)) continue;
            p.setItemInHand(hand, ItemStack.EMPTY);
            var items = p.getInventory().items;
            boolean put = false;
            for (int i = 9; i < items.size() && !put; i++) {
                if (items.get(i).isEmpty()) {
                    items.set(i, held);
                    put = true;
                }
            }
            if (!put) p.drop(held, false);
            p.playNotifySound(SoundEvents.ITEM_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.6f);
        }
    }

    /** Feral: what slips from a walker's grip (made weapons and tools; a relic's conjured weapon is part of them). */
    public static boolean gear(ItemStack s) {
        if (s.isEmpty()) return false;
        var item = s.getItem();
        if (item instanceof com.jams.relicforge.artifact.ArtifactItem a)
            return a.kind().category == com.jams.relicforge.core.artifact.ArtifactCategory.WEAPON
                    || a.kind().category == com.jams.relicforge.core.artifact.ArtifactCategory.TOOL;
        return item instanceof net.minecraft.world.item.TieredItem || item instanceof net.minecraft.world.item.ProjectileWeaponItem
                || item instanceof net.minecraft.world.item.TridentItem;
    }

    /** Feral: hands count as bare unless the main hand holds a weapon or tool (blocks, food and the like don't get in the way). */
    public static boolean bareHanded(Player p) {
        return !gear(p.getMainHandItem());
    }

    /** Feral, either side: whether {@code p} walks it (client side from what the server last sent, for digging). */
    public static boolean feral(Player p) {
        if (p instanceof ServerPlayer sp) return NewLeaf.walks(sp, Path.FERAL);
        return p.level().isClientSide && net.minecraftforge.fml.DistExecutor.unsafeCallWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> Path.FERAL.id().equals(com.jams.relicforge.client.ClientStats.path)) == Boolean.TRUE;
    }

    /** Feral: bare hands (or ones holding a block, food...) dig what an iron pickaxe digs, at its speed. */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player p = event.getEntity();
        if (!bareHanded(p) || !feral(p)) return;
        if (net.minecraftforge.common.TierSortingRegistry.isCorrectTierForDrops(net.minecraft.world.item.Tiers.IRON, event.getState()))
            event.setNewSpeed(Math.max(event.getNewSpeed(), (float) PathRules.FERAL_DIG_SPEED));
    }

    @SubscribeEvent
    public static void onHarvest(PlayerEvent.HarvestCheck event) {
        Player p = event.getEntity();
        if (event.canHarvest() || !bareHanded(p) || !feral(p)) return;
        if (net.minecraftforge.common.TierSortingRegistry.isCorrectTierForDrops(net.minecraft.world.item.Tiers.IRON, event.getTargetBlock()))
            event.setCanHarvest(true);
    }

    /**
     * Warden of Beasts: tamed creatures and conjured allies close by grow with the walker's level (health and damage,
     * rebuilt each second like every other Path modifier; one that wanders off goes back to its own size).
     */
    private static void warden(ServerPlayer p, SpatialCore core) {
        double scale = PathRules.allyScale(core.stats().level()) - 1;
        // Only the walker's own allies and creatures still wearing a Warden's growth are looked at (the rest are left in the search).
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(PathRules.WARDEN_RANGE * 1.5),
                m -> m.isAlive() && (serves(m, p) || grown(m)))) {
            boolean near = m.distanceToSqr(p) <= PathRules.WARDEN_RANGE * PathRules.WARDEN_RANGE;
            boolean ours = serves(m, p);
            if (!ours && anotherWarden(m, p)) continue;
            double k = ours && near ? scale : 0;
            float was = m.getMaxHealth();
            set(m, Attributes.MAX_HEALTH, ALLY_HEALTH, k, AttributeModifier.Operation.MULTIPLY_TOTAL);
            set(m, Attributes.ATTACK_DAMAGE, ALLY_DAMAGE, k, AttributeModifier.Operation.MULTIPLY_TOTAL);
            if (m.getMaxHealth() > was) m.heal(m.getMaxHealth() - was);
            else if (m.getHealth() > m.getMaxHealth()) m.setHealth(m.getMaxHealth());
        }
    }

    /** Whether {@code m} wears a Warden's growth now. */
    private static boolean grown(Mob m) {
        var h = m.getAttribute(Attributes.MAX_HEALTH);
        return h != null && h.getModifier(ALLY_HEALTH) != null;
    }

    /** Whether some other Warden walker close by keeps {@code m} (so this walker leaves its growth alone). */
    private static boolean anotherWarden(Mob m, ServerPlayer not) {
        for (ServerPlayer o : not.serverLevel().getPlayers(o -> o != not && o.distanceToSqr(m) <= PathRules.WARDEN_RANGE * PathRules.WARDEN_RANGE))
            if (NewLeaf.walks(o, Path.WARDEN_OF_BEASTS) && serves(m, o)) return true;
        return false;
    }

    /** Warden of Beasts: whether {@code e} is one of the walker's tamed creatures or conjured allies. */
    public static boolean serves(LivingEntity e, ServerPlayer p) {
        if (e instanceof net.minecraft.world.entity.TamableAnimal pet) return pet.isOwnedBy(p);
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) return true;
        if (e instanceof com.jams.relicforge.entity.Facsimile f && p.getUUID().equals(f.thrallOwner())) return true;
        return com.jams.relicforge.effect.Summons.serves(e, p) || com.jams.relicforge.manifest.ManifestService.serves(e, p)
                || com.jams.relicforge.warband.WarbandService.serves(e, p);
    }

    // --- modifiers, once a second ---------------------------------------------------------------------------------

    private static final UUID MANA_MAX = uuid("leaf/mana_max"), MANA_REGEN = uuid("leaf/mana_regen"), STAMINA_MAX = uuid("leaf/stamina_max"),
            STAMINA_REGEN = uuid("leaf/stamina_regen"), SPEED = uuid("leaf/speed"), SWIM = uuid("leaf/swim"),
            ELEMENT = uuid("leaf/element_power"), PHYSICAL = uuid("leaf/physical_power"), FIST = uuid("leaf/feral_fist"),
            ALLY_HEALTH = uuid("leaf/warden_health"), ALLY_DAMAGE = uuid("leaf/warden_damage");

    /** Rebuilds the Path's attribute modifiers (none for no Path, or a Path that changes none). */
    private static void apply(ServerPlayer p, SpatialCore core, Path path) {
        // Pools: read with this Path's own modifiers off, then bent.
        boolean blood = path == Path.BLOODCASTER;
        if (!blood) set(p, ModAttributes.MAX_MANA.get(), MANA_MAX, 0, AttributeModifier.Operation.ADDITION);
        set(p, ModAttributes.MAX_STAMINA.get(), STAMINA_MAX, 0, AttributeModifier.Operation.ADDITION);
        double mana = SpatialCore.max(p, ResourceKind.MANA);
        double manaMax = 0, staminaMax = 0, manaRegen = 0, staminaRegen = 0;
        if (blood) {
            bloodMax(p); // sets its own modifier
            manaRegen = -1;
        } else if (path == Path.IRON_HANDS) {
            manaMax = -mana;
            staminaMax = mana;
        } else if (path == Path.ALCHEMIST) {
            manaRegen = staminaRegen = PathRules.ALCHEMIST_REGEN - 1;
        }
        if (!blood) set(p, ModAttributes.MAX_MANA.get(), MANA_MAX, manaMax, AttributeModifier.Operation.ADDITION);
        set(p, ModAttributes.MAX_STAMINA.get(), STAMINA_MAX, staminaMax, AttributeModifier.Operation.ADDITION);
        set(p, ModAttributes.MANA_REGEN.get(), MANA_REGEN, manaRegen, AttributeModifier.Operation.MULTIPLY_TOTAL);
        set(p, ModAttributes.STAMINA_REGEN.get(), STAMINA_REGEN, staminaRegen, AttributeModifier.Operation.MULTIPLY_TOTAL);
        Long until = EMPOWERED.get(p.getUUID());
        boolean empowered = path == Path.ALCHEMIST && until != null && p.level().getGameTime() < until;
        if (until != null && !empowered) EMPOWERED.remove(p.getUUID());
        stat(p, com.jams.relicforge.core.stats.Stats.ELEMENT_POWER, ELEMENT, empowered ? PathRules.ALCHEMIST_EMPOWER : 0);
        stat(p, com.jams.relicforge.core.stats.Stats.PHYSICAL_POWER, PHYSICAL, empowered ? PathRules.ALCHEMIST_EMPOWER : 0);
        boolean tide = path == Path.TIDEBOUND, wet = com.jams.relicforge.leaf.ascend.AscendTide.wet(p);
        set(p, Attributes.MOVEMENT_SPEED, SPEED, tide && !wet ? PathRules.TIDE_LAND_SPEED : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        set(p, ForgeMod.SWIM_SPEED.get(), SWIM, tide ? PathRules.TIDE_SWIM_SPEED : 0, AttributeModifier.Operation.MULTIPLY_BASE);
        // Feral: bare hands hit harder as the walker grows.
        set(p, Attributes.ATTACK_DAMAGE, FIST, path == Path.FERAL && bareHanded(p) ? PathRules.feralFist(core.stats().level()) : 0,
                AttributeModifier.Operation.ADDITION);
        // A pool past its new top comes down to it.
        for (ResourceKind k : ResourceKind.values()) {
            var pool = core.pool(k);
            double max = SpatialCore.max(p, k);
            if (pool.current() > max) pool.set(max, max);
        }
    }

    private static void set(LivingEntity p, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount,
                            AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-9 && current.getOperation() == op) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, "new_leaf", amount, op));
    }

    /** A transient New Leaf modifier set to {@code amount} (0 takes it off), for the Paths whose rules live elsewhere. */
    public static void modifier(LivingEntity p, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount,
                                AttributeModifier.Operation op) {
        set(p, attribute, id, amount, op);
    }

    /** A modifier id of the New Leaf's own. */
    public static UUID modifierId(String name) {
        return uuid(name);
    }

    private static void stat(ServerPlayer p, String stat, UUID id, double amount) {
        net.minecraft.world.entity.ai.attributes.Attribute a = ModAttributes.statAttribute(stat);
        if (a != null) set(p, a, id, amount, AttributeModifier.Operation.ADDITION);
    }

    /** Duelist: the last creature {@code p} struck (null for none). */
    public static UUID marked(ServerPlayer p) {
        return MARKED.get(p.getUUID());
    }

    /** Alchemist: whether a dose's strength is still on {@code p}. */
    public static boolean empowered(ServerPlayer p) {
        Long until = EMPOWERED.get(p.getUUID());
        return until != null && p.level().getGameTime() < until;
    }

    /** Alchemist: a dose drunk gives back a share of each pool and strengthens the next casts a while. */
    public static void dosed(LivingEntity drinker) {
        if (!(drinker instanceof ServerPlayer p) || !NewLeaf.walks(p, Path.ALCHEMIST)) return;
        SpatialCore.get(p).ifPresent(core -> {
            for (ResourceKind k : ResourceKind.values()) {
                var pool = core.pool(k);
                double max = SpatialCore.max(p, k);
                pool.set(Math.min(max, pool.current() + max * com.jams.relicforge.leaf.ascend.AscendAlch.refill(p)), max);
            }
            core.markResourcesDirty();
            EMPOWERED.put(p.getUUID(), p.level().getGameTime() + com.jams.relicforge.leaf.ascend.AscendAlch.empowerTicks(p));
            apply(p, core, Path.ALCHEMIST);
        });
    }

    private static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("relicforge:" + name).getBytes(StandardCharsets.UTF_8));
    }

    // --- events ----------------------------------------------------------------------------------------------------

    /** Bloodcaster: every heal lands twice. */
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && NewLeaf.walks(p, Path.BLOODCASTER))
            event.setAmount(event.getAmount() * (float) com.jams.relicforge.leaf.ascend.AscendBlood.healFactor(p)); // Thin Blood: 1.5
    }

    /** Warden of Beasts: which seat's relic the walker's allies carry next (turn about). */
    private static final Map<UUID, Integer> WARDEN_SEAT = new HashMap<>();

    /** Warden of Beasts: an ally's blow lays a stack of the walker's relics' afflictions and wakes their signatures. */
    @SubscribeEvent
    public static void onAllyHit(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide || !(event.getSource().getEntity() instanceof Mob ally)) return;
        if (event.getSource().getDirectEntity() != ally) return;
        if (!(ally.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        LivingEntity target = event.getEntity();
        for (ServerPlayer p : level.getPlayers(o -> o.distanceToSqr(ally) <= PathRules.WARDEN_RANGE * PathRules.WARDEN_RANGE)) {
            if (!NewLeaf.walks(p, Path.WARDEN_OF_BEASTS) || !serves(ally, p) || !com.jams.relicforge.support.Allies.foe(p, target)) continue;
            SpatialCore core = SpatialCore.get(p).orElse(null);
            if (core == null) return;
            int from = WARDEN_SEAT.getOrDefault(p.getUUID(), 0);
            // The Ascendancy's Venom Fang lays two stacks; Pack Law lays every relic's, not one in turn.
            int stacks = com.jams.relicforge.leaf.ascend.AscendWarden.stacks(p);
            boolean every = com.jams.relicforge.leaf.ascend.AscendWarden.packLaw(p);
            for (int k = 0; k < SpatialCore.SEATS; k++) {
                int seat = (from + k) % SpatialCore.SEATS;
                com.jams.relicforge.core.relic.RelicGenome g = core.genome(seat);
                if (g == null || g.isPassive() || core.leafDark(seat)) continue;
                WARDEN_SEAT.put(p.getUUID(), seat + 1);
                com.jams.relicforge.cast.CastContext ctx = com.jams.relicforge.cast.CastContext.of(p, g, 1.0);
                com.jams.relicforge.effect.AfflictionService.addStacks(ctx, target, stacks);
                com.jams.relicforge.effect.SignatureService.onRelicHit(ctx, target);
                if (!every) return;
            }
            return;
        }
    }

    /** Warden of Beasts and Duelist bend blows dealt; Duelist the blows taken; Blightborn remembers striking the Blight. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim) {
            Path path = NewLeaf.path(p);
            if (path == Path.WARDEN_OF_BEASTS) event.setAmount(event.getAmount() * (float) PathRules.WARDEN_DIRECT);
            else if (path == Path.DUELIST) {
                boolean marked = victim.getUUID().equals(MARKED.get(p.getUUID()));
                event.setAmount(event.getAmount() * (float) com.jams.relicforge.leaf.ascend.AscendDuel.dealt(p, marked, foes(p)));
                MARKED.put(p.getUUID(), victim.getUUID());
            } else if (path == Path.BLIGHTBORN && com.jams.relicforge.blight.Blight.get(victim) != null)
                STRUCK_BLIGHT.put(p.getUUID(), p.level().getGameTime());
        }
        if (victim instanceof ServerPlayer p && NewLeaf.walks(p, Path.DUELIST))
            event.setAmount(event.getAmount() * (float) com.jams.relicforge.leaf.ascend.AscendDuel.taken(p, foes(p)));
    }

    /** Duelist: hostile creatures close by. */
    public static int foes(ServerPlayer p) {
        return p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(PathRules.DUEL_CROWD_RANGE),
                m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == p)).size();
    }

    /** Blightborn: the Blight's creatures leave the walker be until they strike one. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer p) || !(event.getEntity() instanceof Mob mob)) return;
        if (!NewLeaf.walks(p, Path.BLIGHTBORN) || com.jams.relicforge.blight.Blight.get(mob) == null) return;
        Long struck = STRUCK_BLIGHT.get(p.getUUID());
        if (struck == null || p.level().getGameTime() - struck > BLIGHT_GRUDGE * com.jams.relicforge.leaf.ascend.AscendBlight.grudge(p)) event.setCanceled(true);
    }

    /** Blightborn: villagers want nothing to do with the walker. */
    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof AbstractVillager v)) return;
        if (!NewLeaf.walks(p, Path.BLIGHTBORN)) return;
        if (v instanceof net.minecraft.world.entity.npc.Villager villager) villager.setUnhappyCounter(40);
        v.playSound(SoundEvents.VILLAGER_NO, 1f, 1f);
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    /** Lost: a death wakes the walker in the Lobby. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer p)) return;
        BLOOD.remove(p.getUUID());
        if (NewLeaf.walks(p, Path.LOST)) WAKE_LOST.add(p.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        BLOOD.remove(id);
        MARKED.remove(id);
        STRUCK_BLIGHT.remove(id);
        WAKE_LOST.remove(id);
        EMPOWERED.remove(id);
        WARDEN_SEAT.remove(id);
    }

    /** Whether {@code e} is a player walking {@code path}. */
    public static boolean walks(Entity e, Path path) {
        return e instanceof ServerPlayer p && NewLeaf.walks(p, path);
    }

    /** Whether {@code p} is a player walking any Path (and not creative). */
    static boolean walking(Player p) {
        return p instanceof ServerPlayer sp && NewLeaf.path(sp) != null;
    }
}
