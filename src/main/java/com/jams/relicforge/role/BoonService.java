package com.jams.relicforge.role;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.enchantment.FrostWalkerEnchantment;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;

import java.util.UUID;

/**
 * The server half of passive relics: Mana and Stamina reserves, the always-on boons that are
 * attribute modifiers or effects, magnetism, the lantern, the element riders, and the Stamina that
 * gliding and clinging burn. Movement itself runs on the client ({@code client.BoonInput}).
 *
 * <p>Everything here is a transient attribute modifier (never saved; rebuilt from the core when it
 * changes) or an effect refreshed every second, so unequipping a relic undoes it within a second and
 * nothing lingers in the player's save.
 */
public final class BoonService {
    private BoonService() {}

    // One modifier id per purpose, so they replace rather than pile up.
    private static final UUID RESERVE_MANA = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c01");
    private static final UUID RESERVE_STAMINA = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c02");
    private static final UUID SWIFTNESS = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c03");
    private static final UUID STRIDE = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c04");
    private static final UUID REACH_BLOCK = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c05");
    private static final UUID REACH_ENTITY = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c06");
    private static final UUID BULWARK_KNOCKBACK = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c07");
    private static final UUID BULWARK_ARMOR = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c08");
    private static final UUID EARTH_RIDER = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c09");
    private static final UUID LIGHTNING_RIDER = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0c0a");

    /** Effects are given this long and topped up every second (night vision flickers under 10 s). */
    private static final int EFFECT_TICKS = 260;
    private static final double EARTH_KNOCKBACK = 0.1;
    private static final double LIGHTNING_SPEED = 0.05;
    private static final double PSYCHIC_RADIUS = 32;
    private static final double MAGNET_PULL = 0.35;

    public static void tick(ServerPlayer player, SpatialCore core) {
        RoleLoadout l = core.loadout();
        // What Reliquary Choirs lend (rf413): a boon you already wear keeps the stronger of the two.
        RoleLoadout choir = com.jams.relicforge.rune.Choirs.loadout(player);
        if (core.consumeRolesDirty() || player.tickCount % 20 == 0) applyModifiers(player, core, l, choir);
        core.trackMovement(player.getX(), player.getZ(), player.tickCount);

        com.jams.relicforge.flight.FlightService.tick(player, core);
        // Gliding and clinging burn Stamina while the client says they're on.
        if (core.gliding() || core.clinging()) {
            String boon = core.gliding() ? "glide" : "wall_cling";
            RoleLoadout.Boon b = l.boon(boon);
            boolean grounded = player.onGround() || player.isInWater() || player.isPassenger();
            if (b == null || grounded || !core.pool(ResourceKind.STAMINA).trySpend(b.profile().costPerSecond() / 20.0)) {
                core.setGliding(false);
                core.setClinging(false);
                core.markStateDirty();
            } else {
                player.resetFallDistance(); // only once this tick is paid for
                // Everyone else sees the wisps or the scrape (the glider's own client draws its own).
                if (player.tickCount % 4 == 0) {
                    Vec3 dir = core.gliding() ? player.getLookAngle().multiply(1, 0, 1) : core.clingNormal();
                    show(player, core, b, core.gliding() ? BoonCue.GLIDE : BoonCue.CLING, player.position(), dir, player);
                }
            }
        }

        if (player.tickCount % 20 == 0) {
            effect(player, l.has("night_sight") || choir.has("night_sight"), MobEffects.NIGHT_VISION);
            effect(player, l.has("gills") || l.rider("water") || choir.has("gills") || choir.rider("water"), MobEffects.WATER_BREATHING);
            effect(player, l.has("fireproof") || l.rider("fire") || choir.has("fireproof") || choir.rider("fire"), MobEffects.FIRE_RESISTANCE);
            if (l.rider("psychic")) markHunters(player);
        }
        DataBoonService.tick(player, core, l); // boons written as data (rf213)
        ElementRiders.tick(player, core, l); // data elements' own riders (rf255)
        if (l.isEmpty() && l.riders().isEmpty() && choir.isEmpty()) {
            Lantern.clear(player);
            return;
        }
        if ((l.has("magnetism") || choir.has("magnetism")) && player.tickCount % 2 == 0 && !player.isShiftKeyDown() && !player.isSpectator()) {
            Vec3 pulled = magnetise(player, best(l, choir, "magnetism"));
            if (pulled != null && player.tickCount % 10 == 0 && l.has("magnetism")) {
                show(player, core, l.boon("magnetism"), BoonCue.MAGNET, player.position().add(0, 1, 0), pulled, null);
            }
        }
        idle(player, core, l);
        // Ice rider: water freezes under you, as Frost Walker I.
        if ((l.rider("ice") || choir.rider("ice")) && player.onGround()) {
            FrostWalkerEnchantment.onEntityMoved(player, player.level(), player.blockPosition(), 1);
        }
        if (l.has("lantern") || choir.has("lantern")) Lantern.follow(player, (int) Math.round(best(l, choir, "lantern")));
        else Lantern.clear(player);
    }

    /** Reserves and stat boons, rebuilt whenever the core changes (and once a second, in case another mod cleared them). */
    private static void applyModifiers(ServerPlayer player, SpatialCore core, RoleLoadout l, RoleLoadout choir) {
        modifier(player, ModAttributes.MAX_MANA.get(), RESERVE_MANA, "relic reserve",
                -l.reserve(ResourceKind.MANA), AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(player, ModAttributes.MAX_STAMINA.get(), RESERVE_STAMINA, "relic reserve",
                -l.reserve(ResourceKind.STAMINA), AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(player, Attributes.MOVEMENT_SPEED, SWIFTNESS, "relic swiftness",
                best(l, choir, "swiftness"), AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(player, Attributes.MOVEMENT_SPEED, LIGHTNING_RIDER, "relic lightning",
                l.rider("lightning") || choir.rider("lightning") ? LIGHTNING_SPEED : 0, AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(player, ForgeMod.STEP_HEIGHT_ADDITION.get(), STRIDE, "relic stride",
                best(l, choir, "stride"), AttributeModifier.Operation.ADDITION);
        modifier(player, ForgeMod.BLOCK_REACH.get(), REACH_BLOCK, "relic reach",
                best(l, choir, "long_reach"), AttributeModifier.Operation.ADDITION);
        modifier(player, ForgeMod.ENTITY_REACH.get(), REACH_ENTITY, "relic reach",
                best(l, choir, "long_reach"), AttributeModifier.Operation.ADDITION);
        modifier(player, Attributes.KNOCKBACK_RESISTANCE, BULWARK_KNOCKBACK, "relic bulwark",
                best(l, choir, "bulwark"), AttributeModifier.Operation.ADDITION);
        modifier(player, Attributes.KNOCKBACK_RESISTANCE, EARTH_RIDER, "relic earth",
                l.rider("earth") || choir.rider("earth") ? EARTH_KNOCKBACK : 0, AttributeModifier.Operation.ADDITION);
        double armor = 0;
        RoleLoadout.Boon bulwark = l.boon("bulwark");
        if (bulwark != null) {
            RelicGenome g = core.genome(bulwark.slot());
            if (g != null) armor = Boons.bulwarkArmor(g.rarity());
        }
        RoleLoadout.Boon lent = choir.boon("bulwark");
        if (lent != null && lent.magnitude() > l.magnitude("bulwark")) {
            RelicGenome g = com.jams.relicforge.rune.Choirs.genome(player, lent.slot());
            if (g != null) armor = Boons.bulwarkArmor(g.rarity());
        }
        modifier(player, Attributes.ARMOR, BULWARK_ARMOR, "relic bulwark", armor, AttributeModifier.Operation.ADDITION);

        // A smaller maximum takes effect at once.
        for (ResourceKind k : ResourceKind.values()) {
            double max = SpatialCore.max(player, k);
            if (core.pool(k).current() > max) {
                core.pool(k).set(max, max);
                core.markStateDirty();
            }
        }
    }

    /** A boon's magnitude, worn or lent by a choir, whichever is stronger (they never stack). */
    private static double best(RoleLoadout worn, RoleLoadout choir, String boon) {
        return Math.max(worn.magnitude(boon), choir.magnitude(boon));
    }

    /** Sets (or with amount 0 removes) one transient modifier, touching the attribute only when it changes. */
    private static void modifier(ServerPlayer player, Attribute attribute, UUID id, String name, double amount,
                                 AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-9) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, name, amount, op));
    }

    /**
     * Tops up a quiet effect (no particles, no icon) while the boon is on, and takes it away when it
     * isn't. Only the copy this method gave is removed (a tag on the player says it did): a potion's effect, and the
     * same quiet effect held by a data boon or a data rider (DataBoonService, ElementRiders), are left alone. Before
     * rf387 those held copies looked like ours and were taken away every second, so radiance's night vision pulsed.
     */
    private static void effect(ServerPlayer player, boolean on, MobEffect effect) {
        MobEffectInstance have = player.getEffect(effect);
        String tag = "relicforge.boon_effect." + effect.getDescriptionId();
        if (!on) {
            if (!player.getPersistentData().getBoolean(tag)) return;
            player.getPersistentData().remove(tag);
            if (have != null && have.isAmbient() && !have.isVisible() && !have.showIcon() && have.getDuration() <= EFFECT_TICKS) {
                player.removeEffect(effect);
            }
            return;
        }
        player.getPersistentData().putBoolean(tag, true);
        if (have != null && (have.getDuration() > EFFECT_TICKS - 40 || have.getAmplifier() > 0 || have.isInfiniteDuration())) return;
        player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, true, false, false));
    }

    /** Pulls loose items and experience towards you. Freshly dropped items wait out their pickup delay first. */
    /** Returns where one of the pulled things is (for the shimmer), or null if nothing was pulled. */
    private static Vec3 magnetise(ServerPlayer player, double radius) {
        AABB box = player.getBoundingBox().inflate(radius);
        Vec3 to = player.position().add(0, player.getBbHeight() * 0.5, 0);
        Vec3 some = null;
        for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, box,
                i -> i.isAlive() && !i.hasPickUpDelay() && i.distanceToSqr(player) <= radius * radius)) {
            if (pull(item, to)) some = item.position();
        }
        for (ExperienceOrb orb : player.level().getEntitiesOfClass(ExperienceOrb.class, box,
                o -> o.isAlive() && o.distanceToSqr(player) <= radius * radius)) {
            if (pull(orb, to)) some = orb.position();
        }
        return some;
    }

    /**
     * The faint idle shimmer of boons that are simply on, every half second: embers where a fire
     * relic walks, frost under an ice relic, the lantern's mote.
     */
    private static void idle(ServerPlayer player, SpatialCore core, RoleLoadout l) {
        if (player.tickCount % 10 != 0 || player.isSpectator() || player.isInvisible()) return;
        boolean moving = player.tickCount - core.lastMovedTick() <= 2;
        if (l.rider("fire") && moving && player.onGround()) {
            show(player, core, riderBoon(l, "fire"), BoonCue.EMBERS, player.position(), Vec3.ZERO, null);
        }
        if (l.rider("ice") && player.onGround()) {
            show(player, core, riderBoon(l, "ice"), BoonCue.FROST, player.position(), Vec3.ZERO, null);
        }
        if (l.has("lantern")) show(player, core, l.boon("lantern"), BoonCue.LANTERN, player.position(), Vec3.ZERO, null);
    }

    /** The working boon whose relic carries this element (its relic gives a rider its colours). */
    static RoleLoadout.Boon riderBoon(RoleLoadout l, String element) {
        for (RoleLoadout.Boon b : l.boons().values()) {
            // the relic that rides as this element: itself, or a data element like it without a rider of its own (rf255)
            for (String e : b.elements()) if (ElementBook.ridesAs(e).equals(element)) return b;
        }
        return null;
    }

    /** Sends a boon cue in the colours of the boon's relic. */
    static void show(ServerPlayer player, SpatialCore core, RoleLoadout.Boon b, BoonCue cue, Vec3 a, Vec3 dir,
                     @javax.annotation.Nullable ServerPlayer except) {
        if (b == null || player.isInvisible()) return;
        RelicGenome g = core.genome(b.slot());
        if (g != null) Visuals.boon(player.serverLevel(), g, cue, a, dir, (float) b.magnitude(), except);
    }

    private static boolean pull(net.minecraft.world.entity.Entity e, Vec3 to) {
        Vec3 d = to.subtract(e.position());
        double len = d.length();
        if (len < 0.6) return false;
        Vec3 v = d.scale(Math.min(MAGNET_PULL, len) / len);
        e.setDeltaMovement(e.getDeltaMovement().scale(0.5).add(v));
        e.hasImpulse = true;
        return true;
    }

    /** Psychic rider: anything hunting you glows faintly for a couple of seconds. */
    private static void markHunters(ServerPlayer player) {
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(PSYCHIC_RADIUS),
                m -> m.getTarget() == player)) {
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 50, 0, true, false, false));
        }
    }

    /** Called on logout, death and dimension change: nothing of the boons is left in the world. */
    public static void cleanUp(ServerPlayer player) {
        Lantern.clear(player);
        SpatialCore.get(player).ifPresent(core -> {
            core.setGliding(false);
            core.setClinging(false);
        });
    }
}
