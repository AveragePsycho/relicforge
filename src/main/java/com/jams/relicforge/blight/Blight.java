package com.jams.relicforge.blight;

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
    public static void init() {}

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
        return data.contains(TAG) ? State.load(data.getCompound(TAG)) : null;
    }

    public static boolean canTake(LivingEntity e) {
        return e instanceof Mob && !e.getType().is(IMMUNE) && e.canChangeDimensions();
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

    /** A Hive's beat seed for the place: every creature of one aspect in one dimension pulses together (until Hives). */
    public static long hiveOf(LivingEntity e, Aspect aspect) {
        return Seeds.combine(Seeds.ofString(e.level().dimension().location().toString()), aspect.ordinal());
    }

    /** Starts an infection: it convulses for {@link #INCUBATION} ticks, then turns at {@code strain}. */
    public static void infect(Mob mob, int strain, Aspect aspect) {
        State old = get(mob);
        long seed = old != null ? old.seed() : mob.getUUID().getLeastSignificantBits() ^ mob.getUUID().getMostSignificantBits();
        put(mob, new State(Strain.INFECTED, Math.max(0, strain), seed, hiveOf(mob, aspect), aspect.colour, aspect.id(), INCUBATION));
        attributes(mob, null);
    }

    /** Blights a creature now, at {@code strain}. */
    public static void blight(Mob mob, int strain, Aspect aspect) {
        State old = get(mob);
        long seed = old != null ? old.seed() : mob.getUUID().getLeastSignificantBits() ^ mob.getUUID().getMostSignificantBits();
        State s = new State(Strain.stage(strain), Math.max(0, strain), seed, hiveOf(mob, aspect), aspect.colour, aspect.id(), 0);
        put(mob, s);
        attributes(mob, s);
        mob.setHealth(mob.getMaxHealth());
        BlightBehaviour.turned(mob, s);
    }

    /** Takes the Blight off (debug, and later the Heart's death). */
    public static void clear(Mob mob) {
        mob.getPersistentData().remove(TAG);
        mob.getPersistentData().remove(BlightBehaviour.CELLS);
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
        State s = State.load(data.getCompound(TAG));
        if (s.stage() != Strain.INFECTED) return;
        if (s.timer() > 1) {
            data.put(TAG, new State(s.stage(), s.strain(), s.seed(), s.hive(), s.colour(), s.aspect(), s.timer() - 1).save());
            return;
        }
        blight(mob, s.strain(), Aspect.byId(s.aspect()));
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof LivingEntity e) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        State s = get(e);
        if (s != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), BlightPacket.of(e.getId(), s));
    }
}
