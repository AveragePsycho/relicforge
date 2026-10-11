package com.jams.relicforge.bearer;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.role.BoonMotion;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.role.Loadouts;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Reactive and passive relics on relic-bearing mobs (phase 3 of the role axis). Mobs carry only the
 * boons that make sense for a creature ({@link BearerRules#MOB_BOONS}): swiftness and bulwark are
 * attribute modifiers, fireproof an effect, glide slows its fall, and thorns, bloodthirst, evasion and
 * slow fall run through the same events as a player's ({@code role.BoonEvents}). Mob boons are free
 * (their small pools are for casting) and carry no element riders.
 *
 * <p>Reactive relics fire on the same triggers as a player's, at a bearer's power and from its pool;
 * sprinting and shield blocks don't apply to mobs.
 */
public final class MobRoles {
    private MobRoles() {}

    private static final UUID SWIFTNESS = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0d01");
    private static final UUID BULWARK_KNOCKBACK = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0d02");
    private static final UUID BULWARK_ARMOR = UUID.fromString("6f3b3c1e-55a1-4f0e-9d61-1a5d0b7e0d03");

    static void tick(Mob mob, RelicBearer b) {
        RoleLoadout l = b.loadout();
        if (mob.tickCount % 20 == 0) {
            modifier(mob, Attributes.MOVEMENT_SPEED, SWIFTNESS, l.magnitude("swiftness"), AttributeModifier.Operation.MULTIPLY_BASE);
            modifier(mob, Attributes.KNOCKBACK_RESISTANCE, BULWARK_KNOCKBACK, l.magnitude("bulwark"), AttributeModifier.Operation.ADDITION);
            RoleLoadout.Boon bulwark = l.boon("bulwark");
            modifier(mob, Attributes.ARMOR, BULWARK_ARMOR, bulwark == null ? 0 : Boons.bulwarkArmor(b.genome(bulwark.slot()).rarity()),
                    AttributeModifier.Operation.ADDITION);
            if (l.has("fireproof")) mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 260, 0, true, false, false));
        }
        if (l.isEmpty()) return;
        com.jams.relicforge.role.DataBoonService.tickMob(mob, b); // rf259: boons written as data, on creatures too
        // Flyers aren't gliding or landing: they fly.
        boolean flies = mob.isNoGravity() || mob instanceof net.minecraft.world.entity.FlyingMob
                || mob instanceof net.minecraft.world.entity.animal.FlyingAnimal;
        // Glide: a mob falls no faster than its glide allows.
        RoleLoadout.Boon glide = l.boon("glide");
        if (glide != null && !flies && !mob.onGround() && !mob.isInWater()) {
            Vec3 v = mob.getDeltaMovement();
            double fall = BoonMotion.glideFall(glide.magnitude());
            if (v.y < -fall) {
                mob.setDeltaMovement(v.x, -fall, v.z);
                mob.resetFallDistance();
                if (mob.tickCount % 4 == 0) Loadouts.show(mob, glide, BoonCue.GLIDE, mob.position(), v.multiply(1, 0, 1), null);
            }
        }
        if (l.reactives().isEmpty() || !mob.isAlive()) return;

        // Landing and low health, as for players.
        double fell = 0;
        if (flies || mob.isInWater() || mob.isPassenger()) b.airPeak = Double.NaN;
        else if (!mob.onGround()) b.airPeak = Double.isNaN(b.airPeak) ? mob.getY() : Math.max(b.airPeak, mob.getY());
        else {
            if (!Double.isNaN(b.airPeak)) fell = b.airPeak - mob.getY();
            b.airPeak = Double.NaN;
        }
        double health = mob.getHealth() / Math.max(1f, mob.getMaxHealth());
        for (RoleLoadout.Reactive r : l.reactives()) {
            Triggers.Spec t = com.jams.relicforge.role.ReactiveService.spec(r);
            switch (t.event()) {
                case "low_health" -> { if (health < t.health() && mob.hurtTime > 0) fire(mob, b, r, null, null); }
                case "landing" -> { if (fell >= t.fall()) fire(mob, b, r, null, null); }
                // rf241: a pulse, but only with a fight on (a mob idling in the dark doesn't pulse at nothing).
                case "interval" -> {
                    if (com.jams.relicforge.role.ReactiveService.pulseDue(mob, r.slot(), t.every(),
                            mob.getTarget() != null && r.slot() < b.count() && b.reactiveCooldown(r.slot()) <= 0)) fire(mob, b, r, null, null);
                }
                default -> { }
            }
        }
    }

    /** A bearer's reactive slot answering its trigger, if ready and affordable. */
    public static void fire(Mob mob, RelicBearer b, RoleLoadout.Reactive r, @Nullable Entity source, @Nullable Vec3 at) {
        int slot = r.slot();
        if (slot >= b.count() || b.reactiveCooldown(slot) > 0) return;
        RelicGenome g = b.genome(slot);
        Triggers.Spec t = com.jams.relicforge.role.ReactiveService.spec(r);
        if (!com.jams.relicforge.role.ReactiveService.holds(t, mob, source, g.seed())) return;
        LivingEntity nearest = t.aim() == Triggers.Aim.NEAREST ? com.jams.relicforge.support.Allies.nearestFoe(mob, Triggers.NEAREST_RANGE) : null;
        if (t.aim() == Triggers.Aim.NEAREST && nearest == null) return; // rf259: nothing to aim at, nothing spent
        CastProfile p = b.profile(slot);
        ResourcePool pool = b.pool(r.profile().triggerResource());
        if (!pool.trySpend(r.profile().triggerCost() * BearerRules.COST_SCALE)) return;
        // Mobs wait longer, as they do between casts.
        b.setReactiveCooldown(slot, (int) (r.profile().triggerCooldownTicks() * BearerRules.COOLDOWN_SCALE));

        CastContext ctx = CastContext.of(mob, g, p, BearerService.power(mob), false, 0);
        Vec3 look = mob.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).lengthSqr() < 1e-6 ? look : new Vec3(look.x, 0, look.z).normalize();
        switch (t.aim()) {
            case SOURCE -> {
                if (source instanceof LivingEntity target && target.isAlive()) ctx = ctx.aimed(BearerService.aim(mob, target, g, p));
                else if (at != null) ctx = ctx.aimed(at.subtract(mob.getEyePosition()));
            }
            case SELF -> ctx = ctx.aimed(new Vec3(0, -1, 0));
            case AHEAD -> ctx = ctx.aimed(flat);
            case VICTIM -> { if (at != null) ctx = ctx.from(at, flat); }
            case NEAREST -> ctx = ctx.aimed(BearerService.aim(mob, nearest, g, p));
        }
        Visuals.boon(ctx.level(), g, BoonCue.TRIGGER, mob.position(), Visuals.triggerTheme(t), Triggers.ids().indexOf(t.event()), null);
        final CastContext firing = ctx;
        RelicScheduler.later(1, () -> {
            if (mob.isAlive() && !mob.isRemoved() && mob.level() == firing.level()) EffectRunner.fire(firing);
        });
    }

    /** Takes a mob's boon modifiers off (it lost its relics). */
    public static void clear(Mob mob) {
        modifier(mob, Attributes.MOVEMENT_SPEED, SWIFTNESS, 0, AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(mob, Attributes.KNOCKBACK_RESISTANCE, BULWARK_KNOCKBACK, 0, AttributeModifier.Operation.ADDITION);
        modifier(mob, Attributes.ARMOR, BULWARK_ARMOR, 0, AttributeModifier.Operation.ADDITION);
    }

    private static void modifier(Mob mob, Attribute attribute, UUID id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = mob.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier current = inst.getModifier(id);
        if (current != null && Math.abs(current.getAmount() - amount) < 1e-9) return;
        if (current != null) inst.removeModifier(id);
        if (Math.abs(amount) > 1e-9) inst.addTransientModifier(new AttributeModifier(id, "relic boon", amount, op));
    }
}
