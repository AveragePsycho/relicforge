package com.jams.relicforge.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.form.BodyScale;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.ScalePacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Shrink and Grow on the server (rf88). A creature's wanted size comes from its Shrunk and Grown statuses
 * and, for a player, a toggled {@code resize} relic; its body eases there ({@link BodyScale#ease}),
 * never growing into a space it doesn't fit. The size scales the body box and eye height (both sides,
 * in {@link #size}), speed, melee damage, reach, step height, knockback resistance and fall damage, and a
 * giant tramples small things it walks over. Watchers get the size with {@link ScalePacket}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BodyScales {
    private BodyScales() {}

    /** Sizes now, by entity id: one map per side (the integrated server shares the JVM). */
    private static final Map<Integer, Double> SERVER = new ConcurrentHashMap<>();
    private static final Map<Integer, Double> CLIENT = new ConcurrentHashMap<>();
    private static final Map<Integer, Long> LAST_TRAMPLE = new ConcurrentHashMap<>();

    private record Scaled(UUID id, Supplier<Attribute> attribute, AttributeModifier.Operation op) {}

    private static final Scaled SPEED = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0001"), () -> Attributes.MOVEMENT_SPEED,
            AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Scaled DAMAGE = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0002"), () -> Attributes.ATTACK_DAMAGE,
            AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final Scaled KNOCKBACK = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0003"), () -> Attributes.KNOCKBACK_RESISTANCE,
            AttributeModifier.Operation.ADDITION);
    private static final Scaled STEP = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0004"), () -> ForgeMod.STEP_HEIGHT_ADDITION.get(),
            AttributeModifier.Operation.ADDITION);
    private static final Scaled REACH = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0005"), () -> ForgeMod.ENTITY_REACH.get(),
            AttributeModifier.Operation.ADDITION);
    private static final Scaled BLOCK_REACH = new Scaled(UUID.fromString("0b6a3f52-8e1d-4c7a-9f20-5d1e7a3c0006"), () -> ForgeMod.BLOCK_REACH.get(),
            AttributeModifier.Operation.ADDITION);

    /** How big {@code e} is now (1 = normal), on whichever side it lives. */
    public static double scale(Entity e) {
        if (e == null || e.level() == null) return 1;
        Map<Integer, Double> map = e.level().isClientSide() ? CLIENT : SERVER;
        return map.getOrDefault(e.getId(), 1.0);
    }

    /** The client's sizes, kept by {@code client.form.ClientScales}. */
    public static void setClient(int id, double scale) {
        if (Math.abs(scale - 1) < 1e-4) CLIENT.remove(id);
        else CLIENT.put(id, scale);
    }

    public static void clearClient() {
        CLIENT.clear();
    }

    // --- the body box (both sides) -------------------------------------------------------------

    /** After the forms' box (FormShapes runs at normal priority): scale whatever size the body has. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void size(EntityEvent.Size event) {
        Entity e = event.getEntity();
        double s = scale(e);
        if (Math.abs(s - 1) < 1e-4) return;
        event.setNewSize(event.getNewSize().scale((float) s), false);
        event.setNewEyeHeight(event.getNewEyeHeight() * (float) s);
    }

    // --- following the wanted size ---------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide()) return;
        if (e instanceof Player p) dropEndless(p);
        double now = SERVER.getOrDefault(e.getId(), 1.0);
        double want = wanted(e);
        if (want == now && now == 1.0) return;
        double next = BodyScale.ease(now, want);
        if (next > now && !fits(e, now, next)) next = now;   // no room to grow: hold
        if (next != now) {
            if (next == 1.0) SERVER.remove(e.getId());
            else SERVER.put(e.getId(), next);
            e.refreshDimensions();
            attributes(e, next);
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new ScalePacket(e.getId(), (float) next));
            if (Math.abs(now - 1) < 1e-4 && Math.abs(want - 1) > 0.05) {
                e.level().playSound(null, e.getX(), e.getY(), e.getZ(), want > 1 ? SoundEvents.RAVAGER_STEP : SoundEvents.PUFFER_FISH_BLOW_OUT,
                        SoundSource.NEUTRAL, 0.8f, want > 1 ? 0.6f : 1.6f);
                // Leaving normal size by your own toggled resize relic: Shrink or Grow yourself.
                if (e instanceof ServerPlayer p) SpatialCore.get(p).ifPresent(core -> {
                    for (int i = 0; i < SpatialCore.SEATS; i++) {
                        RelicGenome g = core.genome(i);
                        if (g == null || !core.isToggled(i) || !g.delivery().equals("resize")) continue;
                        com.jams.relicforge.advancement.CodeAdvancements.award(p, BodyScale.grows(g.elements()) ? "relics/grow" : "relics/shrink");
                        break;
                    }
                });
            }
        }
        if (next >= BodyScale.QUAKE_FROM) trample(e, next);
    }

    // --- endless sizes are for Blight bosses only ----------------------------------------------

    /**
     * rf552: a Hive Lord's and a Hold Warden's Grown never runs out (BlightForms.crown), and it could reach a player:
     * a crowned creeper's blast leaves a cloud carrying every effect it had, endless ones too. A player's Shrunk or
     * Grown always runs out, so an endless one is refused.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        MobEffectInstance i = event.getEffectInstance();
        if (event.getEntity() instanceof Player && i.isInfiniteDuration() && sized(i.getEffect())) event.setResult(Event.Result.DENY);
    }

    /** And one already on a player (from before rf552) comes off, so a stuck size heals itself. */
    private static void dropEndless(Player p) {
        for (MobEffect fx : new MobEffect[] {ModEffects.GROWN.get(), ModEffects.SHRUNK.get()}) {
            MobEffectInstance i = p.getEffect(fx);
            if (i != null && i.isInfiniteDuration()) p.removeEffect(fx);
        }
    }

    private static boolean sized(MobEffect fx) {
        return fx == ModEffects.GROWN.get() || fx == ModEffects.SHRUNK.get();
    }

    /** The size {@code e} should be: its statuses, times a player's toggled resize relic. */
    public static double wanted(LivingEntity e) {
        double s = BodyScale.target(level(e, ModEffects.GROWN.get()), level(e, ModEffects.SHRUNK.get()));
        if (e instanceof ServerPlayer p) {
            s *= com.jams.relicforge.shape.ShapeService.scale(p); // rf122: the full body stands as tall as its Facsimile
            SpatialCore core = SpatialCore.get(p).orElse(null);
            if (core != null) {
                for (int i = 0; i < SpatialCore.SEATS; i++) {
                    RelicGenome g = core.genome(i);
                    if (g == null || !core.isToggled(i) || !g.delivery().equals("resize")) continue;
                    int tier = g.rarity().ordinal();
                    s *= BodyScale.grows(g.elements()) ? BodyScale.grown(tier) : BodyScale.shrunk(tier);
                    break;
                }
            }
        }
        return Math.max(BodyScale.SHRINK[BodyScale.SHRINK.length - 1], Math.min(BodyScale.GROW[BodyScale.GROW.length - 1], s));
    }

    private static int level(LivingEntity e, MobEffect effect) {
        MobEffectInstance i = e.getEffect(effect);
        return i == null ? -1 : i.getAmplifier();
    }

    /** Whether the body, grown from {@code from} to {@code to}, still fits where it stands. */
    private static boolean fits(LivingEntity e, double from, double to) {
        AABB box = e.getBoundingBox();
        double k = to / from;
        double w = box.getXsize() * k / 2, h = box.getYsize() * k;
        AABB grown = new AABB(e.getX() - w, e.getY(), e.getZ() - w, e.getX() + w, e.getY() + h, e.getZ() + w);
        return e.level().noCollision(e, grown);
    }

    private static void attributes(LivingEntity e, double s) {
        set(e, SPEED, BodyScale.speed(s) - 1);
        set(e, DAMAGE, BodyScale.damage(s) - 1);
        set(e, KNOCKBACK, BodyScale.knockbackResist(s));
        set(e, STEP, BodyScale.step(s));
        if (e instanceof Player) {
            set(e, REACH, BodyScale.reach(s));
            set(e, BLOCK_REACH, BodyScale.reach(s));
        }
    }

    private static void set(LivingEntity e, Scaled m, double amount) {
        AttributeInstance inst = e.getAttribute(m.attribute.get());
        if (inst == null) return;
        inst.removeModifier(m.id);
        if (Math.abs(amount) > 1e-4) inst.addTransientModifier(new AttributeModifier(m.id, "relicforge size", amount, m.op));
    }

    /** A giant walking over small creatures hurts them and shoves them aside. */
    private static void trample(LivingEntity e, double s) {
        Vec3 v = e.getDeltaMovement();
        if (v.x * v.x + v.z * v.z < 0.003 || !e.onGround()) return;
        long now = e.level().getGameTime();
        AABB feet = e.getBoundingBox().setMaxY(e.getY() + e.getBbHeight() * 0.3).inflate(0.2, 0, 0.2);
        double attack = e.getAttribute(Attributes.ATTACK_DAMAGE) != null ? e.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2;
        for (LivingEntity small : e.level().getEntitiesOfClass(LivingEntity.class, feet, o -> o != e && o.isAlive()
                && BodyScale.tramples(s, o.getBbHeight(), e.getBbHeight()) && !e.isAlliedTo(o))) {
            Long last = LAST_TRAMPLE.get(small.getId());
            if (last != null && now - last < BodyScale.TRAMPLE_EVERY) continue;
            LAST_TRAMPLE.put(small.getId(), now);
            var source = e instanceof Player p ? e.damageSources().playerAttack(p) : e.damageSources().mobAttack(e);
            small.hurt(source, (float) (attack * BodyScale.TRAMPLE_SHARE));
            Vec3 away = small.position().subtract(e.position()).multiply(1, 0, 1);
            if (away.lengthSqr() > 1e-4) small.knockback(0.5, -away.x, -away.z);
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        double s = scale(event.getEntity());
        if (s < 1) event.setDamageMultiplier(event.getDamageMultiplier() * (float) BodyScale.fall(s));
    }

    // --- watchers and cleanup ----------------------------------------------------------------------

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        Double s = SERVER.get(event.getTarget().getId());
        if (s != null && event.getEntity() instanceof ServerPlayer watcher) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new ScalePacket(event.getTarget().getId(), s.floatValue()));
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel) {
            // A player changing dimension keeps their size: their statuses and relic come with them.
            if (SERVER.remove(event.getEntity().getId()) != null && event.getEntity() instanceof LivingEntity e) attributes(e, 1);
            LAST_TRAMPLE.remove(event.getEntity().getId());
        } else {
            CLIENT.remove(event.getEntity().getId());
        }
    }

    public static void clear() {
        SERVER.clear();
        LAST_TRAMPLE.clear();
    }
}
