package com.jams.relicforge.blight;

import net.minecraft.core.BlockPos;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Mutation;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.network.BlightPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.tags.BiomeTags;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/**
 * The Blight on a creature (step 1 of project files blight/blight-design.md): whether it's infected or blighted,
 * its strain, its Hive (colour and beat) and its mutations. Kept in the creature's persistent data, so it saves
 * with the creature and survives other mods' handling of it; its numbers go on as permanent attribute modifiers,
 * so health bars and other mods see them. The look is drawn by {@code client.blight.BlightLayer} on any creature.
 *
 * <p>What blighted creatures do (hunting, mutations, the Hive's alert, spreading by wounds) is
 * {@link BlightBehaviour} and {@link HiveMind} (step 3). Not yet: Hives and territory (step 4).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Blight {
    private Blight() {}

    static final String TAG = "relicforge_blight";
    /** Ticks an infection takes to turn (the convulsing stage). */
    public static final int INCUBATION = 100;

    /**
     * On the client: the Hive a blighted creature steps to (its feet on the Hive's counts), or Long.MIN_VALUE. Set by
     * client.blight.ClientBlight once it has a look; the server never asks.
     */
    public static java.util.function.ToLongFunction<net.minecraft.world.entity.Entity> clientHive = e -> Long.MIN_VALUE;
    /** Creatures the Blight never takes. */
    /** Whether wounds from blighted creatures spread the Blight (game rule {@code relicforgeBlightSpread}, on). */
    public static final net.minecraft.world.level.GameRules.Key<net.minecraft.world.level.GameRules.BooleanValue> SPREAD =
            net.minecraft.world.level.GameRules.register("relicforgeBlightSpread", net.minecraft.world.level.GameRules.Category.MOBS,
                    net.minecraft.world.level.GameRules.BooleanValue.create(true));

    /** Loads the game rule (called once from mod construction so it's registered before worlds load). */
    public static void init() {
        Hives.NATURAL.getId(); // and the Hives' rules
    }

    public static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("blight_immune"));

    private static final UUID HEALTH = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000001");
    private static final UUID DAMAGE = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000002");
    private static final UUID ARMOUR = UUID.fromString("5c0a7e2e-3b5e-4d8f-9a61-b1197e000003");

    /** A creature's blight. {@code hive} sets its colour's beat; {@code colour} is 0xRRGGBB. */
    public record State(int stage, int strain, long seed, long hive, int colour, String aspect, int timer) {
        public List<Mutation> mutations() {
            return Mutation.roll(seed, Strain.mutations(strain));
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Stage", stage);
            t.putInt("Strain", strain);
            t.putLong("Seed", seed);
            t.putLong("Hive", hive);
            t.putInt("Colour", colour);
            t.putString("Aspect", aspect);
            t.putInt("Timer", timer);
            return t;
        }

        static State load(CompoundTag t) {
            return new State(t.getInt("Stage"), t.getInt("Strain"), t.getLong("Seed"), t.getLong("Hive"),
                    t.getInt("Colour"), t.getString("Aspect"), t.getInt("Timer"));
        }
    }

    public static State get(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        if (!data.contains(TAG)) return null;
        CompoundTag t = data.getCompound(TAG);
        if (e.level().isClientSide) return State.load(t);
        // Read every tick by several handlers for every blighted creature: kept, and read again only when its tag is
        // replaced (a state is always written as a new tag) (rf212).
        Cached c = STATES.get(e);
        if (c != null && c.tag == t) return c.state;
        State s = State.load(t);
        STATES.put(e, new Cached(t, s));
        return s;
    }

    private record Cached(CompoundTag tag, State state) {}

    private static final java.util.Map<LivingEntity, Cached> STATES = new java.util.WeakHashMap<>();

    /** Things that only look like creatures (armor stands, target dummies, mannequins); the pack can add more. */
    public static final TagKey<EntityType<?>> INERT = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("blight_inert"));
    private static final String[] INERT_NAMES = {"dummy", "armor_stand", "armorstand", "mannequin", "statue"};

    public static boolean canTake(LivingEntity e) {
        return e instanceof Mob m && !e.getType().is(IMMUNE) && e.canChangeDimensions() && !inert(m)
                && !m.isNoAi() && !m.isInvulnerable();
    }

    /**
     * Not really a creature: a dummy, stand or prop (often from another mod) that never moves or dies. The Blight
     * never takes one, nor crowns one Lord (rf545). Our own creatures are always real.
     */
    public static boolean inert(LivingEntity e) {
        if (!(e instanceof Mob)) return true;
        if (inertType(e.getType())) return true;
        if (RelicForge.MODID.equals(EntityType.getKey(e.getType()).getNamespace())) return false;
        AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.getBaseValue() <= 0) return true;
        String cls = e.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        return cls.contains("dummy") || cls.contains("armorstand") || cls.contains("mannequin");
    }

    /** {@link #inert} by type alone: the tag, or an id that names a dummy, stand, mannequin or statue. */
    public static boolean inertType(EntityType<?> type) {
        if (type.is(INERT)) return true;
        net.minecraft.resources.ResourceLocation id = EntityType.getKey(type);
        if (RelicForge.MODID.equals(id.getNamespace())) return false;
        for (String n : INERT_NAMES) if (id.getPath().contains(n)) return true;
        return false;
    }

    /** {@link #inertType} for a stored type id; unknown ids count as inert. */
    public static boolean inertType(String id) {
        return EntityType.byString(id).map(Blight::inertType).orElse(true);
    }

    /** The aspect of where a creature stands. */
    public static Aspect aspectAt(LivingEntity e) {
        boolean water = e.isEyeInFluid(FluidTags.WATER);
        if (!water) {
            net.minecraft.core.Holder<Biome> biome = e.level().getBiome(e.blockPosition());
            water = biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER);
            water &= e.getY() < e.level().getSeaLevel() + 2;
        }
        return Aspect.of(e.level().dimension().location().toString(), e.getY(), water);
    }

    /**
     * The Hive a creature turning here joins: the Hive whose territory it stands in, otherwise the loose Blight of the
     * dimension (one Hive, pulsing and alerting together, whatever colour each took from where it turned).
     */
    public static long hiveOf(LivingEntity e, Aspect aspect) {
        if (e.level() instanceof net.minecraft.server.level.ServerLevel level) {
            Hives.Hive h = Hives.of(level).at(e.getX(), e.getY(), e.getZ());
            if (h != null) return h.id;
        }
        return Seeds.ofString(e.level().dimension().location().toString());
    }

    /** The colour and aspect a creature of {@code hive} shows: its Hive's, when it has one. */
    private static Aspect aspectOf(LivingEntity e, long hive, Aspect fallback) {
        if (e.level() instanceof net.minecraft.server.level.ServerLevel level) {
            Hives.Hive h = Hives.of(level).byId(hive);
            if (h != null) return h.aspect;
        }
        return fallback;
    }

    /** Starts an infection: it convulses for {@link #INCUBATION} ticks, then turns at {@code strain}. */
    public static void infect(Mob mob, int strain, Aspect aspect) {
        infect(mob, strain, aspect, hiveOf(mob, aspect));
    }

    /** Starts an infection that turns into {@code hive}. */
    public static void infect(Mob mob, int strain, Aspect aspect, long hive) {
        State old = get(mob);
        long seed = old != null ? old.seed() : mob.getUUID().getLeastSignificantBits() ^ mob.getUUID().getMostSignificantBits();
        aspect = aspectOf(mob, hive, aspect);
        put(mob, new State(Strain.INFECTED, Math.max(0, strain), seed, hive, aspect.colour, aspect.id(), INCUBATION));
        attributes(mob, null);
    }

    /** Blights a creature now, at {@code strain}. */
    public static void blight(Mob mob, int strain, Aspect aspect) {
        blight(mob, strain, aspect, hiveOf(mob, aspect));
    }

    /** Blights a creature now, into {@code hive}. */
    public static void blight(Mob mob, int strain, Aspect aspect, long hive) {
        State old = get(mob);
        long seed = old != null ? old.seed() : mob.getUUID().getLeastSignificantBits() ^ mob.getUUID().getMostSignificantBits();
        aspect = aspectOf(mob, hive, aspect);
        State s = new State(Strain.stage(strain), Math.max(0, strain), seed, hive, aspect.colour, aspect.id(), 0);
        put(mob, s);
        attributes(mob, s);
        mob.setHealth(mob.getMaxHealth());
        BlightBehaviour.turned(mob, s);
        BlightRewards.turned(mob, s);
        BlightForms.turned(mob, s);
    }

    /**
     * Marks a Sovereign as the Blight's (its Hive, colour and strain, for kinship and its look) without giving it the
     * ordinary creature's goals, attacks or forms: it has its own brain.
     */
    public static void sovereign(Mob mob, int strain, Aspect aspect, long hive) {
        long seed = mob.getUUID().getLeastSignificantBits() ^ mob.getUUID().getMostSignificantBits();
        put(mob, new State(Strain.stage(strain), Math.max(0, strain), seed, hive, aspect.colour, aspect.id(), 0));
    }

    /** A blighted creature's strain rises with its Hive (its share of health kept, its mutations added to). */
    public static void restrain(Mob mob, int strain) {
        State old = get(mob);
        if (old == null || old.stage() < Strain.BLIGHTED) return;
        float share = mob.getHealth() / Math.max(1e-3f, mob.getMaxHealth());
        State s = new State(Strain.stage(strain), Math.max(0, strain), old.seed(), old.hive(), old.colour(), old.aspect(), 0);
        put(mob, s);
        attributes(mob, s);
        BlightBehaviour.turned(mob, s);
        BlightForms.turned(mob, s);
        mob.setHealth(mob.getMaxHealth() * share);
    }

    /** Takes the Blight off (debug, and later the Heart's death). */
    public static void clear(Mob mob) {
        mob.getPersistentData().remove(TAG);
        mob.getPersistentData().remove(BlightBehaviour.CELLS);
        BlightForms.clear(mob);
        attributes(mob, null);
        BlightBehaviour.goals(mob, false);
        mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
        sync(mob, null);
    }

    private static void put(Mob mob, State s) {
        mob.getPersistentData().put(TAG, s.save());
        sync(mob, s);
    }

    private static void attributes(LivingEntity e, State s) {
        boolean on = s != null && s.stage() >= Strain.BLIGHTED;
        if (on) com.jams.relicforge.bearer.MobLevels.clear(e); // rf382: strain already keeps pace with players
        modifier(e, Attributes.MAX_HEALTH, HEALTH, "Blight health", on ? Strain.health(s.strain()) - 1 : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(e, Attributes.ATTACK_DAMAGE, DAMAGE, "Blight damage", on ? Strain.damage(s.strain()) - 1 : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(e, Attributes.ARMOR, ARMOUR, "Blight chitin", on ? Strain.armour(s.strain())
                + (s.mutations().contains(Mutation.COMB) ? com.jams.relicforge.core.blight.Behaviour.COMB_ARMOUR : 0) : 0, AttributeModifier.Operation.ADDITION);
    }

    private static void modifier(LivingEntity e, Attribute attribute, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = e.getAttribute(attribute);
        if (inst == null) return;
        inst.removeModifier(id);
        if (amount != 0) inst.addPermanentModifier(new AttributeModifier(id, name, amount, op));
    }

    static void sync(LivingEntity e, State s) {
        if (e.level().isClientSide) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), BlightPacket.of(e.getId(), s));
    }

    // --- events -------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide || !(e instanceof Mob mob)) return;
        CompoundTag data = e.getPersistentData();
        if (!data.contains(TAG)) return;
        // Dummies and stands taken before the Blight learned better are let go.
        if (mob.tickCount % 100 == 0 && inert(mob)) { clear(mob); return; }
        // The Blight's undead don't burn in the sun (rf212). Their sun burn (re)sets 8 seconds of fire each tick in
        // their aiStep, after this event; cleared here, before the fire's damage, it never hurts or shows. Fire from a
        // fire block, lava, or a recent attacker (Fire Aspect, flame arrows) is left alone.
        if (mob.getRemainingFireTicks() == 160 && mob.getMobType() == MobType.UNDEAD && sunBurn(mob)) mob.clearFire();
        State s = get(e);
        // A blighted sheep's wool goes (rf212): the fleece is drawn on vanilla's pose and can't follow the Blight's
        // reshaping, so it was left floating where the sheep had been. Nor does it grow back.
        if (s.stage() != Strain.INFECTED && mob instanceof net.minecraft.world.entity.animal.Sheep sheep && !sheep.isSheared()) sheep.setSheared(true);
        if (s.stage() != Strain.INFECTED) return;
        if (s.timer() > 1) {
            data.put(TAG, new State(s.stage(), s.strain(), s.seed(), s.hive(), s.colour(), s.aspect(), s.timer() - 1).save());
            return;
        }
        blight(mob, s.strain(), Aspect.byId(s.aspect()), s.hive());
    }

    private static boolean sunBurn(Mob mob) {
        if (!mob.level().isDay() || mob.isInLava() || mob.isInWaterRainOrBubble()) return false;
        if (mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < 200) return false;
        if (!mob.level().canSeeSky(BlockPos.containing(mob.getX(), mob.getEyeY(), mob.getZ()))) return false;
        return mob.level().getBlockStatesIfLoaded(mob.getBoundingBox().deflate(1.0E-6)).noneMatch(b -> b.is(net.minecraft.tags.BlockTags.FIRE));
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof LivingEntity e) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        State s = get(e);
        if (s != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), BlightPacket.of(e.getId(), s));
    }
}
