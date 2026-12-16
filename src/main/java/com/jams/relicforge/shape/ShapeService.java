package com.jams.relicforge.shape;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.CastingService;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.shape.ApexBody;
import com.jams.relicforge.core.shape.Shape;
import com.jams.relicforge.core.shape.ShapeRoll;
import com.jams.relicforge.core.shape.ShapeRules;
import com.jams.relicforge.core.shape.Worn;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ShapeFxPacket;
import com.jams.relicforge.network.ShapePacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Metamorph on the server (rf122, designed with Jams 2026-10-07): a toggled {@code metamorph} relic grows the shapes
 * its owner picked on the wheel ({@link Worn}) out of their body. Every tick the wanted state is worked out from the
 * core and the body follows it, so the shapes end however the relic ends (switched off, run dry, unequipped, death).
 *
 * <p>Arms shapes are the weapon while the main hand is empty: they set damage, speed and reach, every blow carries the
 * relic's payloads at the arms' share, and each arms shape does something of its own on a hit (claws bleed, a blade
 * sweeps, a hammerfist staggers). Sneak-cast is the arms' move ({@link #special}). Hides and senses are worn whatever
 * you hold. Sneak-attacking a weakened creature devours it ({@link ShapeRules#consumable}) for health and Biomass;
 * Biomass pays the toggle's upkeep first, and a Mythic relic spends it to let the whole body go for a while
 * ({@link Shape#APEX}): a Facsimile body drawn in your place, that tears apart in a Devastator when it ends and leaves
 * every relic you carry burnt out.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ShapeService {
    private ShapeService() {}

    private static final String BIOMASS_TAG = "relicforge_biomass";
    private static final String WORN_TAG = "relicforge_shapes";

    private record Mod(UUID id, Supplier<Attribute> attribute, AttributeModifier.Operation op) {}

    private static final Mod ARMS_DAMAGE = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0001"), () -> Attributes.ATTACK_DAMAGE, AttributeModifier.Operation.ADDITION);
    private static final Mod ARMS_SPEED = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0002"), () -> Attributes.ATTACK_SPEED, AttributeModifier.Operation.ADDITION);
    private static final Mod ARMS_REACH = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0003"), () -> ForgeMod.ENTITY_REACH.get(), AttributeModifier.Operation.ADDITION);
    private static final Mod HIDE_ARMOR = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0004"), () -> Attributes.ARMOR, AttributeModifier.Operation.ADDITION);
    private static final Mod HIDE_TOUGHNESS = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0005"), () -> Attributes.ARMOR_TOUGHNESS, AttributeModifier.Operation.ADDITION);
    private static final Mod HIDE_KNOCKBACK = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0006"), () -> Attributes.KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADDITION);
    private static final Mod HIDE_SPEED = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0007"), () -> Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Mod MUSCLE_DAMAGE = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0008"), () -> Attributes.ATTACK_DAMAGE, AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Mod APEX_ARMOR = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b0009"), () -> Attributes.ARMOR, AttributeModifier.Operation.ADDITION);
    private static final Mod APEX_DAMAGE = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b000a"), () -> Attributes.ATTACK_DAMAGE, AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Mod LEGS_SPEED = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b000b"), () -> Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Mod LEGS_STEP = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b000c"), () -> ForgeMod.STEP_HEIGHT_ADDITION.get(), AttributeModifier.Operation.ADDITION);
    private static final Mod LEGS_KNOCKBACK = new Mod(UUID.fromString("5e2c7a10-3b9d-4f1e-8a6c-1d0f9e7b000d"), () -> Attributes.KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADDITION);
    private static final List<Mod> ALL_MODS = List.of(ARMS_DAMAGE, ARMS_SPEED, ARMS_REACH, HIDE_ARMOR, HIDE_TOUGHNESS, HIDE_KNOCKBACK,
            HIDE_SPEED, MUSCLE_DAMAGE, APEX_ARMOR, APEX_DAMAGE, LEGS_SPEED, LEGS_STEP, LEGS_KNOCKBACK);

    /** What a player has grown, from which relic. */
    private static final class State {
        final int slot;
        final RelicGenome genome;
        final List<Shape> carried;
        final int tint;
        Worn worn;
        boolean armsOut;
        long apexUntil;
        @Nullable BodyGenome apexBody;
        long sneakStart = Long.MIN_VALUE;
        boolean sneaking;
        long moveReady, consumeReady;
        // Moves in flight.
        long pounceUntil;
        boolean pounced;
        long slamUntil;
        double slamFrom;
        @Nullable Held held;
        boolean nightVision;

        State(int slot, RelicGenome genome, List<Shape> carried, Worn worn) {
            this.slot = slot;
            this.genome = genome;
            this.carried = carried;
            this.worn = worn;
            this.tint = tint(genome);
        }

        boolean apex() {
            return apexUntil > 0;
        }

        /** The arms its blows and moves come from: the worn ones, or as the full body its first. */
        @Nullable
        Shape arms() {
            if (apex()) {
                for (Shape s : carried) if (s.slot == Shape.Slot.ARMS) return s;
                return null;
            }
            return armsOut ? worn.arms() : null;
        }

        boolean wears(Shape s) {
            return worn.has(s) || (apex() && carried.contains(s));
        }
    }

    /** A creature held by tendrils, until it's thrown. */
    private record Held(LivingEntity target, long until) {}

    /** A creature thrown by tendrils, flying until it hits something. */
    private record Thrown(LivingEntity target, ServerPlayer by, long since) {}

    /** Claws' bleeding on a creature. */
    private static final class Bleed {
        final LivingEntity target;
        @Nullable final UUID owner;
        int stacks;
        long until;

        Bleed(LivingEntity target, @Nullable UUID owner) {
            this.target = target;
            this.owner = owner;
        }
    }

    private static final Map<UUID, State> ACTIVE = new HashMap<>();
    private static final Map<Integer, Bleed> BLEEDS = new HashMap<>();
    private static final List<Thrown> THROWN = new ArrayList<>();
    /** Set while this service deals its own damage, so its blows don't set off its own on-hit effects again. */
    private static boolean dealing;

    // --- the questions others ask -------------------------------------------------------------------

    /** Whether {@code player} has a metamorph relic of {@code seed} switched on. */
    public static boolean on(Player player, long seed) {
        State s = ACTIVE.get(player.getUUID());
        return s != null && s.genome.seed() == seed;
    }

    /** Whether {@code player} has any metamorph relic switched on. */
    public static boolean active(Player player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    /** How much bigger the player's body is drawn and boxed: only while they are the full body. */
    public static double scale(Player player) {
        State s = ACTIVE.get(player.getUUID());
        return s != null && s.apex() ? ShapeRules.apexPlayerScale() : 1;
    }

    public static double biomass(Player player) {
        return player.getPersistentData().getDouble(BIOMASS_TAG);
    }

    private static void setBiomass(Player player, double value) {
        player.getPersistentData().putDouble(BIOMASS_TAG, Math.max(0, Math.min(ShapeRules.BIOMASS_MAX, value)));
    }

    /**
     * The toggle's upkeep this tick (CastingService): {@code drain} scaled for the shapes out, paid out of Biomass first.
     * Returns what is left for the relic's resource to pay.
     */
    public static double upkeep(ServerPlayer player, double drain) {
        // New Leaf, Feral: the shapes are the walker's own body, kept for nothing.
        if (com.jams.relicforge.leaf.NewLeaf.walks(player, com.jams.relicforge.core.leaf.Path.FERAL)) return 0;
        State s = ACTIVE.get(player.getUUID());
        drain *= ShapeRules.upkeepScale(s == null ? 1 : s.worn.count());
        double b = biomass(player);
        if (b <= 0) return drain;
        double take = Math.min(b, drain);
        setBiomass(player, b - take);
        if (player.tickCount % 10 == 0) syncSelf(player, s);
        return drain - take;
    }

    // --- following the relic --------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        SpatialCore core = SpatialCore.get(player).orElse(null);
        int slot = -1;
        RelicGenome g = null;
        if (core != null && player.isAlive() && !player.isSpectator()) {
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                RelicGenome r = core.genome(i);
                if (r != null && core.isToggled(i) && r.delivery().equals(ShapeRoll.DELIVERY)) {
                    slot = i;
                    g = r;
                    break;
                }
            }
        }
        State s = ACTIVE.get(player.getUUID());
        if (slot < 0) {
            if (s != null) end(player, s, core);
            return;
        }
        boolean dirty = false;
        if (s == null || s.slot != slot || s.genome.seed() != g.seed()) {
            if (s != null) end(player, s, core);
            s = start(player, slot, g);
            dirty = true;
        }
        long now = player.level().getGameTime();
        boolean armsOut = player.getMainHandItem().isEmpty();
        if (armsOut != s.armsOut) {
            s.armsOut = armsOut;
            dirty = true;
        }
        if (s.apex() && now >= s.apexUntil) {
            endApex(player, s, core, true);
            if (ACTIVE.get(player.getUUID()) != s) return;
            dirty = true;
        }
        if (dirty) {
            apply(player, s);
            sync(player, s);
        }
        boolean sneaking = player.isShiftKeyDown();
        if (sneaking && !s.sneaking) s.sneakStart = now;
        s.sneaking = sneaking;
        tickMoves(player, s, now);
        // Many eyes: the dark is no hindrance (the living show through walls on the client, ClientShapes).
        boolean seeing = s.wears(Shape.MANY_EYES) || s.wears(Shape.BLOOM_CROWN);
        if (seeing && player.tickCount % 20 == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, false, false, false));
            s.nightVision = true;
        } else if (!seeing && s.nightVision) {
            player.removeEffect(MobEffects.NIGHT_VISION);
            s.nightVision = false;
        }
        // The Bloom's crown: the dark is no hindrance at all, and what moves near you shows through walls.
        if (s.wears(Shape.BLOOM_CROWN)) {
            player.removeEffect(MobEffects.DARKNESS);
            player.removeEffect(MobEffects.BLINDNESS);
            if (player.tickCount % 20 == 0) crownHears(player);
        }
        if (s.slamUntil > 0 || s.pounceUntil > now || s.apex()) player.fallDistance = 0;
        // Clingers on a wall aren't falling, however they got up there (the client climbs; the server only sees it rise).
        if (s.worn.legs() == Shape.CLINGERS && player.getY() - player.yo > -0.2 && againstWall(player)) player.fallDistance = 0;
    }

    /** Whether a solid block is right beside the player, at their feet or their middle. */
    private static boolean againstWall(Player p) {
        AABB box = p.getBoundingBox().inflate(0.12, -0.1, 0.12);
        return !p.level().noCollision(p, box);
    }

    private static State start(ServerPlayer player, int slot, RelicGenome g) {
        List<Shape> carried = ShapeRoll.roll(g, RelicContent.bodies(), bloomShapes(g));
        Worn worn = saved(player, g.seed()).within(carried);
        if (worn.empty() && !player.getPersistentData().getCompound(WORN_TAG).contains(key(g.seed()))) worn = Worn.firstOfEach(carried);
        State s = new State(slot, g, carried, worn);
        s.armsOut = player.getMainHandItem().isEmpty();
        ACTIVE.put(player.getUUID(), s);
        fx(player, ShapeFxPacket.at(player.getId(), ShapeFxPacket.KNIT, player.getX(), player.getY() + 1, player.getZ(), 1));
        ShapeCues.play(player, ShapeCues.KNIT);
        return s;
    }

    private static void end(ServerPlayer player, State s, @Nullable SpatialCore core) {
        if (s.apex()) endApex(player, s, core, player.isAlive());
        ACTIVE.remove(player.getUUID());
        if (s.held != null) release(player, s, false);
        if (s.nightVision) player.removeEffect(MobEffects.NIGHT_VISION);
        for (Mod m : ALL_MODS) set(player, m, 0);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), ShapePacket.off(player.getId(), (float) biomass(player)));
        if (player.isAlive()) ShapeCues.play(player, ShapeCues.UNKNIT);
    }

    /** Attributes for what's worn now. */
    private static void apply(ServerPlayer player, State s) {
        Shape arms = s.arms();
        if (arms != null) com.jams.relicforge.advancement.CodeAdvancements.award(player, "field/metamorph");
        ShapeRules.Arms a = arms == null ? null : ShapeRules.arms(arms);
        set(player, ARMS_DAMAGE, a == null ? 0 : a.damage());
        set(player, ARMS_SPEED, a == null ? 0 : a.attackSpeed());
        set(player, ARMS_REACH, a == null ? 0 : a.reach());
        boolean carapace = s.wears(Shape.CARAPACE), muscle = s.wears(Shape.MUSCLEMASS);
        set(player, HIDE_ARMOR, carapace ? ShapeRules.CARAPACE_ARMOR : 0);
        set(player, HIDE_TOUGHNESS, carapace ? ShapeRules.CARAPACE_TOUGHNESS : 0);
        set(player, HIDE_KNOCKBACK, (carapace ? ShapeRules.CARAPACE_KNOCKBACK : 0) + (muscle ? ShapeRules.MUSCLE_KNOCKBACK : 0));
        set(player, HIDE_SPEED, s.apex() ? 0 : (carapace ? ShapeRules.CARAPACE_SPEED : 0)
                + (s.wears(Shape.BRACKET_SHELL) ? ShapeRules.SHELL_SPEED : 0));
        set(player, MUSCLE_DAMAGE, muscle ? ShapeRules.MUSCLE_DAMAGE : 0);
        set(player, APEX_ARMOR, s.apex() ? ShapeRules.APEX_ARMOR : 0);
        set(player, APEX_DAMAGE, s.apex() ? ShapeRules.APEX_DAMAGE : 0);
        // (rf147) Legs: hindlegs run and step up, pillars won't be moved, clingers are a little quicker.
        Shape legs = s.apex() ? null : s.worn.legs();
        set(player, LEGS_SPEED, legs == Shape.HINDLEGS ? ShapeRules.HIND_SPEED : legs == Shape.PILLARS ? ShapeRules.PILLAR_SPEED
                : legs == Shape.CLINGERS ? ShapeRules.CLINGER_SPEED : 0);
        set(player, LEGS_STEP, legs == Shape.HINDLEGS ? ShapeRules.HIND_STEP : 0);
        set(player, LEGS_KNOCKBACK, legs == Shape.PILLARS ? ShapeRules.PILLAR_KNOCKBACK : 0);
    }

    private static void set(LivingEntity e, Mod m, double amount) {
        AttributeInstance inst = e.getAttribute(m.attribute.get());
        if (inst == null) return;
        AttributeModifier had = inst.getModifier(m.id);
        if (had != null && Math.abs(had.getAmount() - amount) < 1e-6) return;
        inst.removeModifier(m.id);
        if (Math.abs(amount) > 1e-6) inst.addTransientModifier(new AttributeModifier(m.id, "relicforge metamorph", amount, m.op));
    }

    // --- the wheel -----------------------------------------------------------------------------------

    /** Picked {@code id} on the wheel of the metamorph relic in {@code slot}: a shape on or off, or the full body. */
    public static void select(ServerPlayer player, int slot, String id) {
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null || slot < 0 || slot >= SpatialCore.SEATS) return;
        RelicGenome g = core.genome(slot);
        if (g == null || !g.delivery().equals(ShapeRoll.DELIVERY)) return;
        State s = ACTIVE.get(player.getUUID());
        if (Shape.APEX.equals(id)) {
            if (s == null || s.genome.seed() != g.seed() || !ShapeRoll.hasApex(g)) return;
            if (s.apex()) endApex(player, s, core, true);
            else startApex(player, s);
            return;
        }
        Shape shape = Shape.byId(id).orElse(null);
        List<Shape> carried = s != null && s.genome.seed() == g.seed() ? s.carried : ShapeRoll.roll(g, RelicContent.bodies(), bloomShapes(g));
        if (shape == null || !carried.contains(shape)) return;
        if (s != null && s.genome.seed() == g.seed()) {
            if (s.apex()) return; // the body is whole: nothing to pick until it ends
            s.worn = s.worn.toggle(shape);
            save(player, g.seed(), s.worn);
            apply(player, s);
            sync(player, s);
            boolean grew = s.worn.has(shape);
            fx(player, ShapeFxPacket.at(player.getId(), ShapeFxPacket.KNIT, player.getX(), player.getY() + 1, player.getZ(), grew ? 1 : 0));
            ShapeCues.play(player, grew ? ShapeCues.GROW : ShapeCues.SHED);
            return;
        }
        // Off: picking a shape grows just it and switches the relic on.
        save(player, g.seed(), Worn.NONE.with(shape.slot, shape));
        if (!core.isToggled(slot)) CastingService.press(player, core, slot);
    }

    private static String key(long seed) {
        return Long.toHexString(seed);
    }

    private static Worn saved(Player player, long seed) {
        return Worn.decode(player.getPersistentData().getCompound(WORN_TAG).getString(key(seed)));
    }

    private static void save(Player player, long seed, Worn worn) {
        CompoundTag all = player.getPersistentData().getCompound(WORN_TAG);
        all.putString(key(seed), worn.encode());
        player.getPersistentData().put(WORN_TAG, all);
    }

    // --- the full body ----------------------------------------------------------------------------------

    private static void startApex(ServerPlayer player, State s) {
        double b = biomass(player);
        if (b < ShapeRules.APEX_BIOMASS) {
            player.displayClientMessage(Component.translatable("message.relicforge.shape.apex_hungry",
                    (int) Math.ceil(ShapeRules.APEX_BIOMASS - b)).withStyle(ChatFormatting.DARK_RED), true);
            return;
        }
        setBiomass(player, b - ShapeRules.APEX_BIOMASS);
        long now = player.level().getGameTime();
        s.apexUntil = now + ShapeRules.APEX_TICKS;
        s.apexBody = ApexBody.of(s.genome.seed(), s.carried, RelicContent.bodies(), s.tint);
        if (s.held != null) release(player, s, false);
        apply(player, s);
        sync(player, s);
        fx(player, ShapeFxPacket.at(player.getId(), ShapeFxPacket.APEX, player.getX(), player.getY(), player.getZ(), 1));
        ShapeCues.play(player, ShapeCues.APEX);
        player.displayClientMessage(Component.translatable("message.relicforge.shape.apex",
                ShapeRules.APEX_TICKS / 20).withStyle(ChatFormatting.DARK_RED), true);
    }

    /** The full body ends: it tears apart (the Devastator) unless its player died, and every relic burns out. */
    private static void endApex(ServerPlayer player, State s, @Nullable SpatialCore core, boolean devastate) {
        s.apexUntil = 0;
        s.apexBody = null;
        if (devastate) devastator(player, s, core);
        if (core != null) {
            if (core.isToggled(s.slot)) CastingService.switchOff(player, core, s.slot);
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                if (core.genome(i) != null) core.setCooldown(i, Math.max(core.cooldown(i), ShapeRules.APEX_BURNOUT));
            }
            core.markStateDirty();
        }
        player.displayClientMessage(Component.translatable("message.relicforge.shape.burnout", ShapeRules.APEX_BURNOUT / 20)
                .withStyle(ChatFormatting.GRAY), true);
    }

    private static void devastator(ServerPlayer player, State s, @Nullable SpatialCore core) {
        CastProfile profile = core == null ? null : core.profile(s.slot);
        if (profile == null) profile = CastProfile.of(s.genome, RelicContent.pool());
        CastContext ctx = CastContext.of(player, s.genome, profile, 1.0, false, 0);
        Vec3 c = player.position().add(0, 1, 0);
        float dmg = (float) ShapeRules.devastatorDamage(profile.damage());
        List<LivingEntity> hit = Targeting.around(ctx, c, ShapeRules.DEVASTATOR_RADIUS);
        for (LivingEntity e : hit) {
            deal(player, e, dmg);
            Vec3 away = e.position().subtract(player.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1e-4) away = away.normalize();
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(0.6)).add(0, 0.7, 0));
            e.hurtMarked = true;
        }
        payloads(ctx, hit);
        fx(player, ShapeFxPacket.at(player.getId(), ShapeFxPacket.DEVASTATOR, player.getX(), player.getY(), player.getZ(),
                (float) ShapeRules.DEVASTATOR_RADIUS));
        ShapeCues.play(player, ShapeCues.DEVASTATE);
    }

    // --- blows ----------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (ACTIVE.isEmpty()) return;
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        // Struck while shaped: a bone shield takes most of a blow from in front; spurs hurt what struck in melee.
        if (target instanceof ServerPlayer p && !dealing) {
            State s = ACTIVE.get(p.getUUID());
            if (s != null) {
                if (s.wears(Shape.BONE_SHIELD) && shielded(p, source)) {
                    event.setAmount(event.getAmount() * (float) ShapeRules.SHIELD_SHARE);
                    ShapeCues.play(p, ShapeCues.SHIELD);
                }
                if (s.wears(Shape.BRACKET_SHELL) && shelled(p, source)) event.setAmount(event.getAmount() * (float) ShapeRules.SHELL_SHARE);
                if (s.wears(Shape.CARAPACE) && source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker
                        && attacker != p && attacker.distanceTo(p) < 5 && !source.is(DamageTypes.THORNS)) {
                    float back = (float) ShapeRules.spurs(event.getAmount());
                    dealing = true;
                    try {
                        attacker.hurt(p.damageSources().thorns(p), back);
                    } finally {
                        dealing = false;
                    }
                }
            }
        }
        // A blow from shaped arms.
        if (dealing || !(source.getEntity() instanceof ServerPlayer p) || source.getDirectEntity() != p || !source.is(DamageTypes.PLAYER_ATTACK)) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null) return;
        Shape arms = s.arms();
        if (arms == null) return;
        CastContext ctx = context(p, s, ShapeRules.arms(arms).share());
        if (ctx == null || !Targeting.isValidTarget(ctx, target)) return;
        float amount = event.getAmount();
        // The blow lands: a spray along it and the arm recoiling (rf147), and each arm its own sound.
        Vec3 hitAt = target.position().add(0, target.getBbHeight() * 0.6, 0);
        Vec3 dir = target.position().subtract(p.position()).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-4 ? p.getLookAngle() : dir.normalize();
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.IMPACT, hitAt.x, hitAt.y, hitAt.z, dir.x, dir.y, dir.z, ShapeRules.impact(arms)));
        switch (arms) {
            case CLAWS -> ShapeCues.play(p, ShapeCues.CLAWS);
            case BLADE -> ShapeCues.play(p, ShapeCues.BLADE);
            case HAMMERFIST, CLUB_FISTS -> ShapeCues.play(p, ShapeCues.HAMMER);
            case WHIPFIST -> ShapeCues.play(p, ShapeCues.WHIP);
            default -> ShapeCues.play(p, ShapeCues.STRIKE);
        }
        switch (arms) {
            case CLAWS -> bleed(target, p);
            case BLADE -> sweep(p, s, target, amount);
            case HAMMERFIST, CLUB_FISTS -> stagger(target, ShapeRules.STAGGER_TICKS, p);
            case SPORE_BARREL -> com.jams.relicforge.bloom.relic.BloomRelicFx.spore(ctx, target);
            default -> {}
        }
        payloads(ctx, List.of(target));
    }

    /** Whether a relic's shapes may include the Bloom's: it carries one of a Bloom strain's entries. */
    public static boolean bloomShapes(com.jams.relicforge.core.relic.RelicGenome g) {
        for (String o : com.jams.relicforge.core.axis.Provenance.originsOf(g, RelicContent.pool())) {
            if (com.jams.relicforge.core.axis.Provenance.isBloom(o)) return true;
        }
        return false;
    }

    /** Bracket shell: whether the blow comes from behind you or from well above you. */
    private static boolean shelled(ServerPlayer p, DamageSource source) {
        Vec3 from = source.getSourcePosition();
        if (from == null) return false;
        if (from.y - p.getEyeY() > ShapeRules.SHELL_ABOVE) return true;
        Vec3 to = from.subtract(p.position()).multiply(1, 0, 1);
        Vec3 facing = Vec3.directionFromRotation(0, p.yBodyRot);
        return to.lengthSqr() > 1e-4 && to.normalize().dot(facing) < ShapeRules.SHELL_BEHIND_DOT;
    }

    /** Bloom crown: everything moving within range shows through walls for you a moment. */
    private static void crownHears(ServerPlayer p) {
        double r = ShapeRules.CROWN_RANGE;
        List<LivingEntity> moving = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r),
                e -> e != p && e.isAlive() && e.distanceToSqr(p) <= r * r && com.jams.relicforge.bloom.relic.BloomRelicFx.heard(e));
        com.jams.relicforge.effect.Illusions.mark(p, moving, 30, 0xE8DCC0);
    }

    /** Spore barrel: a cone of quills, then puffballs lobbed after them that burst into spores where they land. */
    private static boolean barrel(ServerPlayer p, State s) {
        CastContext ctx = context(p, s, ShapeRules.arms(Shape.SPORE_BARREL).share());
        if (ctx == null) return false;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double cos = Math.cos(Math.toRadians(ShapeRules.BARREL_CONE / 2));
        float dmg = (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * ShapeRules.BARREL_DAMAGE);
        List<LivingEntity> hit = new java.util.ArrayList<>();
        for (LivingEntity e : Targeting.around(ctx, eye, ShapeRules.BARREL_RANGE)) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            if (to.lengthSqr() < 1e-4 || to.normalize().dot(look) < cos || !p.hasLineOfSight(e)) continue;
            hit.add(e);
            if (hit.size() >= ShapeRules.BARREL_QUILLS) break;
        }
        for (LivingEntity e : hit) {
            deal(p, e, dmg);
            e.setArrowCount(e.getArrowCount() + 1);
            com.jams.relicforge.bloom.relic.BloomRelicFx.spore(ctx, e);
        }
        payloads(ctx, hit);
        ServerLevel level = p.serverLevel();
        for (int i = 0; i < ShapeRules.BARREL_QUILLS; i++) {
            Vec3 d = look.add((p.getRandom().nextDouble() - 0.5) * 0.4, (p.getRandom().nextDouble() - 0.5) * 0.3,
                    (p.getRandom().nextDouble() - 0.5) * 0.4).normalize();
            for (double t = 1; t < ShapeRules.BARREL_RANGE; t += 1.5) {
                Vec3 at = eye.add(d.scale(t));
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
        }
        Vec3 aim = Targeting.blockEnd(ctx, eye, look, ShapeRules.BARREL_RANGE);
        com.jams.relicforge.bloom.relic.BloomRelicFx.puffballs(ctx, aim, ShapeRules.BARREL_PUFFBALLS);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.CROSSBOW_SHOOT,
                net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.6f);
        return true;
    }

    /** Whether a bone shield, raised by sneaking, faces the blow. */
    private static boolean shielded(ServerPlayer p, DamageSource source) {
        if (!p.isShiftKeyDown() || source.is(DamageTypeTags.BYPASSES_SHIELD)) return false;
        Vec3 from = source.getSourcePosition();
        if (from == null) return false;
        Vec3 to = from.subtract(p.position()).multiply(1, 0, 1);
        Vec3 look = p.getLookAngle().multiply(1, 0, 1);
        if (to.lengthSqr() < 1e-4 || look.lengthSqr() < 1e-4) return false;
        return to.normalize().dot(look.normalize()) >= ShapeRules.SHIELD_COS;
    }

    /** A bone shield turns projectiles away entirely, and parries a blow caught as it's raised. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || dealing) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null || !s.wears(Shape.BONE_SHIELD) || !shielded(p, event.getSource())) return;
        DamageSource source = event.getSource();
        long now = p.level().getGameTime();
        boolean projectile = source.getDirectEntity() instanceof Projectile;
        boolean parry = now - s.sneakStart <= ShapeRules.PARRY_TICKS;
        if (!projectile && !parry) return;
        event.setCanceled(true);
        Vec3 at = source.getSourcePosition() == null ? p.getEyePosition() : p.getEyePosition().add(source.getSourcePosition()
                .subtract(p.getEyePosition()).normalize().scale(0.8));
        fx(p, ShapeFxPacket.at(p.getId(), ShapeFxPacket.PARRY, at.x, at.y, at.z, parry ? 1 : 0.5f));
        ShapeCues.play(p, parry ? ShapeCues.PARRY : ShapeCues.SHIELD, 0.75f);
        if (parry && !projectile && source.getEntity() instanceof LivingEntity attacker && attacker != p) {
            stagger(attacker, ShapeRules.STAGGER_TICKS * 2, p);
            Vec3 away = attacker.position().subtract(p.position());
            attacker.knockback(0.8, -away.x, -away.z);
        }
    }

    /** Musclemass: higher jumps. Hindlegs (rf147): a sprinting jump is a long bound forward. */
    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null) return;
        if (s.wears(Shape.MUSCLEMASS) || s.apex()) {
            p.setDeltaMovement(p.getDeltaMovement().add(0, 0.15, 0));
            p.hurtMarked = true;
        }
        if (!s.apex() && s.worn.legs() == Shape.HINDLEGS && p.isSprinting()) {
            Vec3 ahead = Vec3.directionFromRotation(0, p.getYRot()).scale(ShapeRules.LEAP_FORWARD);
            p.setDeltaMovement(p.getDeltaMovement().add(ahead.x, ShapeRules.LEAP_UP, ahead.z));
            p.hurtMarked = true;
            ShapeCues.play(p, ShapeCues.LEAP);
        }
    }

    /**
     * Legs and falls (rf147): hindlegs take a few blocks more before it hurts; pillars take nothing and turn a long
     * fall into a shockwave where they land; clingers catch themselves and take half.
     */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null || s.apex()) return;
        Shape legs = s.worn.legs();
        if (legs == null) return;
        switch (legs) {
            case HINDLEGS -> event.setDistance((float) Math.max(0, event.getDistance() - ShapeRules.HIND_SAFE_FALL));
            case PILLARS -> {
                double slam = ShapeRules.pillarSlam(event.getDistance());
                event.setDamageMultiplier(0);
                if (slam > 0) shockwave(p, s, slam);
                else if (event.getDistance() > 1.5f) ShapeCues.play(p, ShapeCues.LAND);
            }
            case CLINGERS -> event.setDamageMultiplier((float) (event.getDamageMultiplier() * ShapeRules.CLINGER_FALL));
            default -> {}
        }
    }

    private static void bleed(LivingEntity target, ServerPlayer by) {
        Bleed b = BLEEDS.computeIfAbsent(target.getId(), k -> new Bleed(target, by.getUUID()));
        b.stacks = Math.min(ShapeRules.BLEED_MAX, b.stacks + 1);
        b.until = target.level().getGameTime() + ShapeRules.BLEED_TICKS;
    }

    private static void sweep(ServerPlayer p, State s, LivingEntity struck, float amount) {
        CastContext ctx = context(p, s, ShapeRules.arms(Shape.BLADE).share() * ShapeRules.SWEEP_SHARE);
        if (ctx == null) return;
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        List<LivingEntity> cut = new ArrayList<>();
        for (LivingEntity e : Targeting.around(ctx, p.position().add(0, 1, 0), ShapeRules.SWEEP_RANGE)) {
            if (e == struck) continue;
            Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1);
            if (to.lengthSqr() < 1e-4 || to.normalize().dot(look) < ShapeRules.SWEEP_COS) continue;
            deal(p, e, amount * (float) ShapeRules.SWEEP_SHARE);
            cut.add(e);
        }
        payloads(ctx, cut);
        Vec3 at = p.position().add(look.scale(1.2)).add(0, p.getBbHeight() * 0.6, 0);
        p.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0, 0, 0, 0);
    }

    private static void stagger(LivingEntity e, int ticks, ServerPlayer by) {
        if (e.getType().is(Tags.EntityTypes.BOSSES)) return;
        e.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), ticks, 0, false, true), by);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tickBleeds();
        tickThrown();
    }

    private static void tickBleeds() {
        if (BLEEDS.isEmpty()) return;
        for (Iterator<Bleed> it = BLEEDS.values().iterator(); it.hasNext(); ) {
            Bleed b = it.next();
            LivingEntity t = b.target;
            long now = t.level().getGameTime();
            if (!t.isAlive() || t.isRemoved() || now > b.until) {
                it.remove();
                continue;
            }
            if (now % 20 != 0) continue;
            Player owner = b.owner == null ? null : t.level().getPlayerByUUID(b.owner);
            DamageSource src = owner != null ? t.damageSources().playerAttack(owner) : t.damageSources().magic();
            dealing = true;
            try {
                t.invulnerableTime = 0;
                com.jams.relicforge.role.ReactiveService.relicBlow(() -> t.hurt(src, (float) (b.stacks * ShapeRules.BLEED_PER_STACK)));
            } finally {
                dealing = false;
            }
            if (t.level() instanceof ServerLevel level) {
                level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.55f, 0.02f, 0.04f), 1.2f),
                        t.getX(), t.getY() + t.getBbHeight() * 0.6, t.getZ(), 3 + b.stacks * 2, t.getBbWidth() * 0.3, t.getBbHeight() * 0.25,
                        t.getBbWidth() * 0.3, 0);
            }
        }
    }

    // --- moves (sneak-cast) ------------------------------------------------------------------------------

    /** Sneak-cast with a metamorph relic switched on: its arms' move (as the full body, a slam). */
    public static void special(ServerPlayer player, SpatialCore core, int slot) {
        State s = ACTIVE.get(player.getUUID());
        if (s == null || s.slot != slot) return;
        if (s.held != null) {
            release(player, s, true);
            return;
        }
        long now = player.level().getGameTime();
        Shape arms = s.arms();
        if (arms == null) {
            player.displayClientMessage(Component.translatable(s.worn.arms() != null ? "message.relicforge.shape.hands_full"
                    : "message.relicforge.shape.no_move").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (now < s.moveReady) {
            player.displayClientMessage(Component.translatable("message.relicforge.shape.move_cooldown",
                    String.format(java.util.Locale.ROOT, "%.1f", (s.moveReady - now) / 20.0)).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ShapeRules.Arms a = ShapeRules.arms(arms);
        String move = s.apex() ? "slam" : a.special();
        boolean done = switch (move) {
            case "pounce" -> pounce(player, s, now);
            case "whirl" -> whirl(player, s);
            case "slam" -> slam(player, s, now);
            case "lash" -> lash(player, s);
            case "seize" -> seize(player, s, now);
            case "barrel" -> barrel(player, s);
            default -> false;
        };
        if (done) s.moveReady = now + (s.apex() ? a.cooldown() / 2 : a.cooldown());
    }

    private static boolean pounce(ServerPlayer p, State s, long now) {
        Vec3 look = p.getLookAngle();
        Vec3 v = new Vec3(look.x, Math.max(0.2, look.y + 0.25), look.z).normalize().scale(ShapeRules.POUNCE_RANGE * 0.19);
        p.setDeltaMovement(v);
        p.hurtMarked = true;
        s.pounceUntil = now + 24;
        s.pounced = false;
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.POUNCE, p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, 1));
        ShapeCues.play(p, ShapeCues.POUNCE);
        return true;
    }

    private static boolean whirl(ServerPlayer p, State s) {
        CastContext ctx = context(p, s, ShapeRules.arms(Shape.BLADE).share());
        if (ctx == null) return false;
        float dmg = (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * ShapeRules.WHIRL_DAMAGE);
        List<LivingEntity> hit = Targeting.around(ctx, p.position().add(0, 1, 0), ShapeRules.WHIRL_RADIUS);
        for (LivingEntity e : hit) {
            deal(p, e, dmg);
            Vec3 away = e.position().subtract(p.position());
            e.knockback(0.5, -away.x, -away.z);
        }
        payloads(ctx, hit);
        fx(p, ShapeFxPacket.at(p.getId(), ShapeFxPacket.WHIRL, p.getX(), p.getY() + 1, p.getZ(), (float) ShapeRules.WHIRL_RADIUS));
        ShapeCues.play(p, ShapeCues.WHIRL);
        return true;
    }

    private static boolean slam(ServerPlayer p, State s, long now) {
        if (!p.onGround()) {
            // From the air, a falling slam: down hard, the shockwave as you land.
            s.slamFrom = p.getY();
            s.slamUntil = now + 80;
            p.setDeltaMovement(p.getDeltaMovement().multiply(0.3, 0, 0.3).add(0, -2.2, 0));
            p.hurtMarked = true;
            ShapeCues.play(p, ShapeCues.SLAM_RISE);
            return true;
        }
        shockwave(p, s, 1);
        return true;
    }

    private static void shockwave(ServerPlayer p, State s, double scale) {
        CastContext ctx = context(p, s, ShapeRules.arms(Shape.HAMMERFIST).share());
        if (ctx == null) return;
        double radius = ShapeRules.SLAM_RADIUS * (s.apex() ? 1.5 : 1) * Math.sqrt(scale);
        double base = p.getAttributeValue(Attributes.ATTACK_DAMAGE) * ShapeRules.SLAM_DAMAGE * scale;
        List<LivingEntity> hit = Targeting.inArea(ctx, p.position(), radius);
        for (LivingEntity e : hit) {
            double d = Math.sqrt(e.distanceToSqr(p));
            deal(p, e, (float) (base * (1 - 0.5 * Math.min(1, d / radius))));
            Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1e-4) away = away.normalize();
            e.setDeltaMovement(e.getDeltaMovement().add(away.scale(0.6)).add(0, 0.55, 0));
            e.hurtMarked = true;
        }
        payloads(ctx, hit);
        fx(p, ShapeFxPacket.at(p.getId(), ShapeFxPacket.SLAM, p.getX(), p.getY(), p.getZ(), (float) radius));
        ShapeCues.play(p, ShapeCues.SLAM, (float) Math.min(1.3, 0.8 + 0.2 * scale));
    }

    /** What's at the end of a lash or a grab: the creature looked at, else the block. */
    private static HitResult reach(ServerPlayer p, State s, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), end = eye.add(look.scale(range));
        BlockHitResult block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 limit = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        CastContext ctx = context(p, s, 1);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(p.level(), p, eye, limit,
                p.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0),
                e -> Targeting.body(e) instanceof LivingEntity l && (ctx == null || Targeting.isValidTarget(ctx, l)));
        // rf296: a lash or grab that meets a Facsimile's arm or head takes hold of the Facsimile.
        return entity != null ? new EntityHitResult(Targeting.body(entity.getEntity()), entity.getLocation()) : block;
    }

    private static boolean lash(ServerPlayer p, State s) {
        HitResult hit = reach(p, s, ShapeRules.LASH_RANGE);
        Vec3 hand = p.getEyePosition().add(0, -0.4, 0);
        Vec3 at = hit.getLocation();
        if (hit instanceof EntityHitResult eh && eh.getEntity() instanceof LivingEntity t) {
            // Hooked: reeled in, and the hook carries the relic.
            Vec3 pull = p.position().subtract(t.position());
            double d = pull.length();
            t.setDeltaMovement(pull.normalize().scale(Math.min(2.2, 0.4 + d * 0.14)).add(0, 0.35, 0));
            t.hurtMarked = true;
            deal(p, t, (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.6));
            CastContext ctx = context(p, s, ShapeRules.arms(Shape.WHIPFIST).share());
            if (ctx != null) payloads(ctx, List.of(t));
            at = t.position().add(0, t.getBbHeight() * 0.5, 0);
            ShapeCues.play(p, ShapeCues.REEL);
        } else if (hit.getType() == HitResult.Type.BLOCK) {
            // Bit into a wall: it pulls you there.
            Vec3 pull = at.subtract(p.getEyePosition());
            double d = pull.length();
            p.setDeltaMovement(pull.normalize().scale(Math.min(2.4, 0.5 + d * 0.15)).add(0, 0.3, 0));
            p.hurtMarked = true;
            s.pounceUntil = p.level().getGameTime() + 30; // no fall damage from the swing
            s.pounced = true;
            ShapeCues.play(p, ShapeCues.LASH_WALL);
        } else {
            ShapeCues.play(p, ShapeCues.LASH);
        }
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.LASH, hand.x, hand.y, hand.z, at.x, at.y, at.z, 1));
        return true;
    }

    private static boolean seize(ServerPlayer p, State s, long now) {
        HitResult hit = reach(p, s, ShapeRules.SEIZE_RANGE);
        if (!(hit instanceof EntityHitResult eh) || !(eh.getEntity() instanceof LivingEntity t) || t.getType().is(Tags.EntityTypes.BOSSES)) {
            ShapeCues.play(p, ShapeCues.SEIZE);
            return false;
        }
        s.held = new Held(t, now + ShapeRules.SEIZE_HOLD);
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.SEIZE, p.getX(), p.getY(), p.getZ(), t.getId(), 0, 0, 1));
        ShapeCues.play(p, ShapeCues.SQUEEZE);
        return true;
    }

    /** Lets go of what tendrils hold: thrown along your look, or just dropped. */
    private static void release(ServerPlayer p, State s, boolean thrown) {
        Held h = s.held;
        s.held = null;
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.SEIZE, p.getX(), p.getY(), p.getZ(), -1, 0, 0, 0));
        if (h == null || !h.target.isAlive() || !thrown) return;
        Vec3 look = p.getLookAngle();
        double speed = ShapeRules.THROW_SPEED * (s.wears(Shape.MUSCLEMASS) ? ShapeRules.MUSCLE_THROW : 1);
        h.target.setDeltaMovement(look.scale(speed).add(0, 0.25, 0));
        h.target.hurtMarked = true;
        THROWN.add(new Thrown(h.target, p, p.level().getGameTime()));
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.THROW, h.target.getX(), h.target.getY(), h.target.getZ(), look.x, look.y, look.z, 1));
        ShapeCues.play(p, ShapeCues.THROW);
    }

    private static void tickMoves(ServerPlayer p, State s, long now) {
        // A pounce rakes the first thing it lands on, three times.
        if (s.pounceUntil > now && !s.pounced) {
            CastContext ctx = context(p, s, ShapeRules.arms(Shape.CLAWS).share());
            if (ctx != null) {
                for (LivingEntity t : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(1.0),
                        e -> Targeting.isValidTarget(ctx, e))) {
                    s.pounced = true;
                    float dmg = (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.6);
                    for (int k = 0; k < ShapeRules.POUNCE_RAKES; k++) {
                        RelicScheduler.later(k * 4, () -> {
                            if (!t.isAlive() || !p.isAlive()) return;
                            deal(p, t, dmg);
                            bleed(t, p);
                            ShapeCues.play(p, ShapeCues.SWEEP);
                        });
                    }
                    payloads(ctx, List.of(t));
                    p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 0.5, 0.2));
                    p.hurtMarked = true;
                    break;
                }
            }
        }
        // A falling slam lands.
        if (s.slamUntil > 0) {
            if (p.onGround() || p.isInWater()) {
                double fell = Math.max(0, s.slamFrom - p.getY());
                s.slamUntil = 0;
                shockwave(p, s, ShapeRules.diveScale(fell));
            } else if (now > s.slamUntil) s.slamUntil = 0;
        }
        // Tendrils hold their catch out in front, squeezing; then throw it.
        if (s.held != null) {
            LivingEntity t = s.held.target;
            if (!t.isAlive() || t.level() != p.level()) {
                s.held = null;
            } else {
                Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(1.6 + t.getBbWidth())).add(0, -t.getBbHeight() * 0.5, 0);
                if (p.level().noCollision(t, t.getBoundingBox().move(at.subtract(t.position())))) {
                    if (t instanceof ServerPlayer tp) tp.teleportTo(at.x, at.y, at.z);
                    else t.moveTo(at.x, at.y, at.z, t.getYRot(), t.getXRot());
                }
                t.setDeltaMovement(Vec3.ZERO);
                t.hurtMarked = true;
                t.fallDistance = 0;
                if ((s.held.until - now) % 10 == 0) deal(p, t, (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.4));
                if (now >= s.held.until) release(p, s, true);
            }
        }
    }

    private static void tickThrown() {
        if (THROWN.isEmpty()) return;
        for (Iterator<Thrown> it = THROWN.iterator(); it.hasNext(); ) {
            Thrown th = it.next();
            LivingEntity t = th.target;
            long age = t.level().getGameTime() - th.since;
            if (!t.isAlive() || !th.by.isAlive() || age > 60) {
                it.remove();
                continue;
            }
            if (age < 3 || !(t.horizontalCollision || t.onGround() || t.verticalCollision)) continue;
            it.remove();
            double base = th.by.getAttributeValue(Attributes.ATTACK_DAMAGE);
            deal(th.by, t, (float) base);
            State s = ACTIVE.get(th.by.getUUID());
            CastContext ctx = s == null ? null : context(th.by, s, ShapeRules.arms(Shape.TENDRILS).share());
            if (ctx != null) {
                List<LivingEntity> near = Targeting.around(ctx, t.position(), 2.5);
                near.remove(t);
                for (LivingEntity e : near) deal(th.by, e, (float) (base * 0.5));
                List<LivingEntity> all = new ArrayList<>(near);
                all.add(t);
                payloads(ctx, all);
            }
            fx(th.by, ShapeFxPacket.at(th.by.getId(), ShapeFxPacket.SLAM, t.getX(), t.getY(), t.getZ(), 2.5f));
            ShapeCues.play(t, ShapeCues.THROWN_LAND);
        }
    }

    // --- consuming ----------------------------------------------------------------------------------------

    /** Sneak-attacking a weakened creature while shaped devours it: health back, Biomass in. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        State s = ACTIVE.get(p.getUUID());
        if (s == null || !(Targeting.body(event.getTarget()) instanceof LivingEntity t) || t instanceof Player || t.getType().is(Tags.EntityTypes.BOSSES)) return;
        if (!ShapeRules.consumable(t.getHealth(), t.getMaxHealth())) return;
        long now = p.level().getGameTime();
        if (now < s.consumeReady) return;
        CastContext ctx = context(p, s, 1);
        if (ctx != null && !Targeting.isValidTarget(ctx, t)) return;
        event.setCanceled(true);
        s.consumeReady = now + ShapeRules.CONSUME_COOLDOWN;
        double max = t.getMaxHealth();
        Vec3 at = t.position().add(0, t.getBbHeight() * 0.5, 0);
        deal(p, t, Float.MAX_VALUE);
        if (t.isAlive()) return;
        p.heal((float) ShapeRules.consumeHeal(max));
        setBiomass(p, biomass(p) + ShapeRules.consumeBiomass(max));
        p.getFoodData().eat(2, 0.3f);
        sync(p, s);
        fx(p, new ShapeFxPacket(p.getId(), ShapeFxPacket.CONSUME, at.x, at.y, at.z, p.getX(), p.getY() + 1, p.getZ(),
                Math.max(0.6f, t.getBbWidth())));
        ShapeCues.play(p, ShapeCues.CONSUME);
        p.displayClientMessage(Component.translatable("message.relicforge.shape.consumed", (int) biomass(p))
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    // --- helpers ---------------------------------------------------------------------------------------------

    @Nullable
    private static CastContext context(ServerPlayer p, State s, double share) {
        CastProfile profile = SpatialCore.get(p).map(c -> c.profile(s.slot)).orElse(null);
        if (profile == null) return null;
        return CastContext.of(p, s.genome, profile, share, false, 0);
    }

    /** The relic's payloads land on what was struck a tick later, past the blow's i-frames. */
    private static void payloads(CastContext ctx, List<LivingEntity> targets) {
        if (targets.isEmpty()) return;
        List<LivingEntity> list = List.copyOf(targets);
        RelicScheduler.later(1, () -> {
            List<LivingEntity> alive = new ArrayList<>();
            for (LivingEntity t : list) {
                if (!t.isAlive()) continue;
                t.invulnerableTime = 0;
                alive.add(t);
            }
            if (!alive.isEmpty() && ctx.caster().isAlive()) EffectRunner.resolve(ctx, alive, alive.get(0).position());
        });
    }

    private static void deal(ServerPlayer p, LivingEntity e, float amount) {
        dealing = true;
        try {
            e.invulnerableTime = 0;
            com.jams.relicforge.role.ReactiveService.relicBlow(() -> e.hurt(p.damageSources().playerAttack(p), amount));
        } finally {
            dealing = false;
        }
    }

    /** The skin's tint: the relic's first element, half washed into white (biomass is dark already). */
    private static int tint(RelicGenome g) {
        if (g.elements().isEmpty()) return 0xFFFFFF;
        int c = VisualProfile.elementColor(g.elements().get(0));
        int r = (255 + ((c >> 16) & 255)) / 2, gr = (255 + ((c >> 8) & 255)) / 2, b = (255 + (c & 255)) / 2;
        return (r << 16) | (gr << 8) | b;
    }

    private static ShapePacket packet(Player p, State s) {
        StringBuilder carried = new StringBuilder();
        for (Shape sh : s.carried) {
            if (!carried.isEmpty()) carried.append(',');
            carried.append(sh.id);
        }
        return new ShapePacket(p.getId(), s.worn.encode(), carried.toString(), s.tint, s.apexBody == null ? "" : s.apexBody.toJson(),
                (float) biomass(p), ShapeRoll.hasApex(s.genome));
    }

    private static void sync(ServerPlayer p, State s) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), packet(p, s));
    }

    private static void syncSelf(ServerPlayer p, @Nullable State s) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), s == null ? ShapePacket.off(p.getId(), (float) biomass(p)) : packet(p, s));
    }

    private static void fx(ServerPlayer p, ShapeFxPacket msg) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), msg);
    }

    // --- watchers and cleanup ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer watcher) {
            State s = ACTIVE.get(target.getUUID());
            if (s != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(target, s));
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) syncSelf(p, null);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            State s = ACTIVE.get(p.getUUID());
            if (s != null) {
                if (s.held != null) s.held = null;
                sync(p, s);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        State s = ACTIVE.remove(event.getEntity().getUUID());
        if (s != null && event.getEntity() instanceof ServerPlayer p) for (Mod m : ALL_MODS) set(p, m, 0);
    }

    public static void clear() {
        ACTIVE.clear();
        BLEEDS.clear();
        THROWN.clear();
    }
}
