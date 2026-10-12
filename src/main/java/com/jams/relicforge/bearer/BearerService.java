package com.jams.relicforge.bearer;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Infusions;
import com.jams.relicforge.cast.MotifRuntime;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.bearer.BearerRules;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.conjure.ConjuredSpec;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.effect.SecondaryKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.network.BearerPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How a relic-bearing mob casts. The casting AI goal ({@link CastRelicGoal}) picks a relic with
 * {@link BearerRules#choose} and calls {@link #begin}; from then on this ticks the wind-up (the
 * telegraph: the mob stops, gathers light in the relic's colours and makes a rising sound), fires
 * through the same runtime players use, and keeps channels and toggles going.
 */
public final class BearerService {
    private BearerService() {}

    private static final int CHANNEL_PULSE = 5;
    private static final int TOGGLE_PULSE = 20;
    private static final int ORBIT_PULSE = 10;
    private static final double FIGHT_RANGE = 32;

    // --- choosing -------------------------------------------------------------------------------

    /**
     * Whether the mob fights hand to hand: it has a melee goal (zombies, spiders, endermen, the
     * Facsimile) or melee brain AI (piglins, hoglins). Every monster has an attack-damage
     * attribute, so that alone would hand blades to creepers and witches.
     */
    public static boolean canMelee(Mob mob) {
        if (mob instanceof net.minecraft.world.entity.monster.RangedAttackMob || mob instanceof net.minecraft.world.entity.monster.Creeper) return false;
        if (mob instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin
                || mob instanceof net.minecraft.world.entity.monster.hoglin.HoglinBase) return true;
        return mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(w -> w.getGoal() instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
    }

    /**
     * Whether this mob may carry a relic with a provenance: a Department Head its level's (rf279), and a Facsimile on a
     * Backrooms floor one whose every origin entry is that floor's stock (rf281).
     */
    static boolean carriesOrigins(Mob mob, RelicGenome g) {
        if (mob instanceof com.jams.relicforge.entity.DepartmentHead) return true;
        if (!(mob instanceof com.jams.relicforge.entity.Facsimile)) return false;
        com.jams.relicforge.backrooms.BackroomsLevels.Def level = com.jams.relicforge.backrooms.BackroomsLevels.of(mob.level());
        com.jams.relicforge.core.backrooms.FloorStock.Floor floor = level == null ? null : com.jams.relicforge.core.backrooms.FloorStock.of(level.id());
        if (floor == null) return false;
        for (String o : com.jams.relicforge.core.axis.Provenance.originsOf(g, com.jams.relicforge.RelicContent.pool())) {
            if (!o.equals(floor.origin())) return false;
        }
        return true;
    }

    /** Whether this mob could ever use the relic (a skeleton can't swing a conjured blade). */
    public static boolean usable(Mob mob, RelicGenome g) {
        // Reactive and passive relics (phase 3): only the boons a creature can use, and nothing
        // that needs hands it doesn't have.
        if (!BearerRules.rolesSuitMob(g, com.jams.relicforge.RelicContent.pool())) return false;
        // rf259: nothing a mob can't work (the sky, items, shapes, illusions, revive), press (kits, holds, sneak moves,
        // aim) or pay for (rage, heat, souls, charges).
        // rf279: a Department Head carries its own level's provenance; no other mob ever does.
        // rf281: and a Facsimile carries its own floor's stock.
        if (BearerRules.forPlayers(g, com.jams.relicforge.RelicContent.pool(), carriesOrigins(mob, g))) return false;
        // A Sunken Facsimile (or anything else that lives in the water) never rolls water walking.
        if (mob instanceof com.jams.relicforge.entity.Facsimile f && f.traits().aquatic() && BearerRules.wrongForSwimmer(g)) return false;
        if (mob instanceof net.minecraft.world.entity.animal.WaterAnimal && BearerRules.wrongForSwimmer(g)) return false;
        if (!g.hasDelivery()) return true; // a pure passive
        ConjuredSpec spec = BearerArms.spec(g);
        if (spec != null) return !BearerArms.wields(spec) || canMelee(mob);
        if (Targeting.shapeOf(g.delivery()) == Targeting.Shape.TOUCH) return canMelee(mob);
        // A martial art needs a fighter's hands; only a warcry is just a voice.
        com.jams.relicforge.core.martial.MartialArt art = com.jams.relicforge.core.martial.MartialArt.byId(g.delivery());
        if (art != null) return art == com.jams.relicforge.core.martial.MartialArt.WARCRY || canMelee(mob);
        return true;
    }

    public static List<BearerRules.Option> options(Mob mob, RelicBearer b) {
        List<BearerRules.Option> out = new ArrayList<>();
        for (int i = 0; i < b.count(); i++) out.add(option(mob, b, i));
        return out;
    }

    static BearerRules.Option option(Mob mob, RelicBearer b, int slot) {
        RelicGenome g = b.genome(slot);
        CastProfile p = b.profile(slot);
        BearerRules.Reach reach;
        double range;
        boolean blocked = !usable(mob, g) || !g.isActive(); // reactive and passive relics aren't cast
        ConjuredSpec spec = BearerArms.spec(g);
        if (spec != null) {
            switch (spec.kind()) {
                case WIELDED -> {
                    boolean wield = BearerArms.wields(spec);
                    reach = wield ? BearerRules.Reach.CLOSE : BearerRules.Reach.RANGED;
                    range = wield ? 3 : 18;
                    if (wield && BearerArms.holdsOwn(mob)) blocked = true; // already armed
                }
                case THROWABLE -> {
                    reach = BearerRules.Reach.RANGED;
                    range = 16;
                }
                default -> {
                    reach = BearerRules.Reach.PLACED;
                    range = 8;
                }
            }
        } else {
            Targeting.Shape shape = Targeting.shapeOf(g.delivery());
            switch (shape) {
                case PROJECTILE, HITSCAN, BEAM, AREA_AT_POINT -> {
                    reach = BearerRules.Reach.RANGED;
                    range = p.range();
                }
                case TELEKINESIS -> {
                    // A bearer's grip lifts you and throws you when it lets go (rf97c).
                    reach = BearerRules.Reach.RANGED;
                    range = Math.min(p.range(), 12);
                }
                case GRAPPLE -> {
                    // A bearer's hook is thrown at you: it reels you in to its feet (rf97b).
                    reach = BearerRules.Reach.RANGED;
                    range = Math.min(p.range(), 16);
                }
                case CONE -> {
                    // rf257: a cone's reach is its profile's (the built-in one's 7 blocks, a dragon's breath's 10).
                    reach = BearerRules.Reach.RANGED;
                    range = p.range();
                }
                case AROUND_SELF, ARC -> {
                    reach = BearerRules.Reach.CLOSE;
                    range = p.radius();
                }
                case TOUCH -> {
                    reach = BearerRules.Reach.CLOSE;
                    range = 3;
                    if (Infusions.isInfused(mob)) blocked = true;
                }
                case DASH, BLINK -> {
                    reach = BearerRules.Reach.GAP_CLOSER;
                    range = p.range();
                }
                case MARTIAL -> {
                    // The martial set: blows that leave the blade are thrown from afar, lunges and leaps close the gap,
                    // the rest are swung up close.
                    com.jams.relicforge.core.martial.MartialArt art = com.jams.relicforge.core.martial.MartialArt.byId(g.delivery());
                    switch (art) {
                        case CRESCENT_WAVE, WEAPON_THROW, SEVERANCE -> {
                            reach = BearerRules.Reach.RANGED;
                            range = 14;
                        }
                        case IMPALE, LEAP_SLAM, BLADE_DANCE -> {
                            reach = BearerRules.Reach.GAP_CLOSER;
                            range = art == com.jams.relicforge.core.martial.MartialArt.IMPALE ? 6 : 9;
                        }
                        case WARCRY, WHIRLWIND, THOUSAND_CUTS, SWEEPING_ARC -> {
                            reach = BearerRules.Reach.CLOSE;
                            range = 4;
                        }
                        default -> {
                            reach = BearerRules.Reach.CLOSE;
                            range = 3;
                        }
                    }
                }
                case SELF -> {
                    reach = BearerRules.Reach.SELF;
                    range = 0;
                }
                case RITE -> {
                    // Raising the dead is aimed at the ground, a storm is called anywhere; folding space,
                    // opening gates and turning back time (rf63) are a player's powers only.
                    reach = BearerRules.Reach.PLACED;
                    range = Math.min(p.range(), 10);
                    if (com.jams.relicforge.rite.RiteRuntime.PLAYER_ONLY.contains(g.signature().rite().kind())) blocked = true;
                }
                default -> {
                    reach = BearerRules.Reach.PLACED;
                    range = Math.min(p.range(), 10);
                }
            }
        }
        if (com.jams.relicforge.effect.NullZones.nullified(mob)) blocked = true; // nothing works in a null zone (rf97e)
        if (com.jams.relicforge.effect.NullZones.silenced(mob)) blocked = true; // rf289: nor under Silenced
        boolean ready = !blocked && b.cooldown(slot) == 0 && affordable(mob, b, g, p);
        boolean on = b.toggled == slot || b.channeling == slot;
        boolean supportive = reach == BearerRules.Reach.SELF
                || BearerRules.supportive(g.payloads(), com.jams.relicforge.RelicContent.pool());
        return new BearerRules.Option(slot, reach, range, ready, p.mode() == CastMode.TOGGLE, on, supportive);
    }

    private static boolean affordable(Mob mob, RelicBearer b, RelicGenome g, CastProfile p) {
        if (p.mode() == CastMode.INSTANT) {
            double blood = MotifRuntime.costToHealth(EffectProfile.of(g, com.jams.relicforge.RelicContent.pool()));
            if (blood > 0) return mob.getHealth() > mob.getMaxHealth() * blood + 1f;
            return b.pool(p.resource()).canAfford(p.cost() * BearerRules.COST_SCALE);
        }
        return b.pool(p.resource()).canAfford(p.costPerSecond() * BearerRules.COST_SCALE); // at least a second of it
    }

    // --- the wind-up ------------------------------------------------------------------------------

    /** Starts the telegraph for a relic. It fires when the wind-up completes, unless interrupted. */
    public static void begin(Mob mob, RelicBearer b, int slot) {
        RelicGenome g = b.genome(slot);
        b.windupSlot = slot;
        b.windupTicks = 0;
        b.windupTotal = BearerRules.windupTicks(g.rarity(), b.profile(slot).sustained());
        mob.getNavigation().stop();
        com.jams.relicforge.effect.RelicSounds.play(mob.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.HOSTILE,
                0.9f, 0.8f + 0.1f * g.rarity().ordinal());
    }

    /** A hard enough hit during the wind-up breaks it: the light gutters out and half the cooldown is spent. */
    public static void interrupt(Mob mob, RelicBearer b) {
        int slot = b.windupSlot;
        if (slot < 0 && b.pressing()) { // rf260: a kit's later steps or a marked strike break off
            b.kitSlot = b.markSlot = -1;
            if (mob.level() instanceof ServerLevel level) {
                Vec3 hand = Casters.hand(mob);
                level.sendParticles(ParticleTypes.SMOKE, hand.x, hand.y, hand.z, 12, 0.2, 0.2, 0.2, 0.02);
                com.jams.relicforge.effect.RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.8f, 1.4f);
            }
            return;
        }
        if (slot < 0) return;
        b.windupSlot = -1;
        b.setCooldown(slot, (int) (b.profile(slot).cooldownTicks() * BearerRules.COOLDOWN_SCALE * BearerRules.INTERRUPTED_COOLDOWN));
        if (mob.level() instanceof ServerLevel level) {
            Vec3 hand = Casters.hand(mob);
            level.sendParticles(ParticleTypes.SMOKE, hand.x, hand.y, hand.z, 12, 0.2, 0.2, 0.2, 0.02);
            com.jams.relicforge.effect.RelicSounds.play(level, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.8f, 1.4f);
        }
    }

    // --- ticking ----------------------------------------------------------------------------------

    static void tick(Mob mob, RelicBearer b) {
        b.tickResources();
        if (com.jams.relicforge.entity.MimicFacsimile.hiding(mob)) {
            b.kitSlot = b.markSlot = -1; // rf260: a disguise shows no relic at work, nor keeps a strike waiting
            return;
        }
        MotifRuntime.track(mob);
        Infusions.tick(mob);
        BearerArms.tick(mob, b);
        MobRoles.tick(mob, b);

        LivingEntity target = mob.getTarget();
        boolean fighting = target != null && target.isAlive() && !target.isSpectator() && mob.distanceToSqr(target) < FIGHT_RANGE * FIGHT_RANGE
                && !(target instanceof ServerPlayer sp && sp.isCreative());

        if (b.windupSlot >= 0) {
            if (!fighting || b.windupSlot >= b.count()) {
                b.windupSlot = -1; // nothing to aim at any more: let it go quietly
            } else {
                mob.getLookControl().setLookAt(target, 30f, 30f);
                mob.getNavigation().stop();
                b.windupTicks++;
                if (b.windupTicks % 2 == 0) {
                    CastContext ctx = CastContext.of(mob, b.genome(b.windupSlot), 1.0);
                    Visuals.charge(ctx, Casters.hand(mob), Math.min(1f, b.windupTicks / (float) b.windupTotal));
                }
                if (b.windupTicks >= b.windupTotal) {
                    int slot = b.windupSlot;
                    b.windupSlot = -1;
                    fire(mob, b, slot, target);
                }
            }
        }
        if (com.jams.relicforge.effect.NullZones.nullified(mob) || com.jams.relicforge.effect.NullZones.silenced(mob)) {
            b.kitSlot = b.markSlot = -1; // rf260: a kit or a marked strike breaks off inside a nullification zone
            if (b.windupSlot >= 0) interrupt(mob, b);
            if (b.channeling >= 0) endSustained(mob, b, b.channeling);
            if (b.toggled >= 0) endSustained(mob, b, b.toggled);
            return;
        }
        tickKit(mob, b, target, fighting);
        tickMark(mob, b);
        tickChannel(mob, b, target, fighting);
        tickToggle(mob, b, fighting);
    }

    // --- more presses (rf260) -----------------------------------------------------------------------

    /**
     * An instant cast with the presses players have (core.cast.PressRules): an aimed relic marks where its target
     * stands and strikes there a moment later; a kit fires its first step now and the rest in turn; a relic with a
     * hold or a sneak move picks one by BearerRules.input, the wind-up having been the hold.
     */
    private static void pressInstant(Mob mob, RelicBearer b, int slot, RelicGenome g, CastProfile p, double power, LivingEntity target) {
        List<com.jams.relicforge.core.compose.EffectSpec> moves = com.jams.relicforge.cast.EffectPrimitives.payloadEffects(g);
        b.setCooldown(slot, cooldown(mob, p));
        if (PressRules.aim(moves) != null) {
            mark(mob, b, slot, g, p, power, target);
            return;
        }
        String input = BearerRules.input(mob.getRandom().nextDouble(), PressRules.holds(moves), PressRules.sneaks(moves));
        CastContext ctx = CastContext.of(mob, g, p, power, false, 0).aimed(aim(mob, target, g, p));
        EffectRunner.fire(ctx.pressed(new PressRules.Press(input, 1)));
        if (PressRules.steps(moves) > 1) {
            b.kitSlot = slot;
            b.kitStep = 1;
            b.kitNext = mob.level().getGameTime() + BearerRules.KIT_GAP_TICKS;
            b.kitPower = power;
        }
    }

    /** A kit's next step comes when its gap is up, at whatever the mob is fighting; out of the fight, the kit ends. */
    private static void tickKit(Mob mob, RelicBearer b, LivingEntity target, boolean fighting) {
        int slot = b.kitSlot;
        if (slot < 0) return;
        if (!fighting || slot >= b.count()) {
            b.kitSlot = -1;
            return;
        }
        mob.getLookControl().setLookAt(target, 30f, 30f);
        if (mob.level().getGameTime() < b.kitNext) return;
        RelicGenome g = b.genome(slot);
        CastProfile p = b.profile(slot);
        int steps = PressRules.steps(com.jams.relicforge.cast.EffectPrimitives.payloadEffects(g));
        int step = b.kitStep + 1;
        CastContext ctx = CastContext.of(mob, g, p, b.kitPower, false, 0).aimed(aim(mob, target, g, p));
        EffectRunner.fire(ctx.pressed(new PressRules.Press(PressRules.TAP, step)));
        if (step >= steps) {
            b.kitSlot = -1;
        } else {
            b.kitStep = step;
            b.kitNext = mob.level().getGameTime() + BearerRules.KIT_GAP_TICKS;
        }
    }

    /**
     * An aimed relic in a mob's hands is a boss strike: the spot its target stands on is marked for all to see, and
     * the power comes down there {@link BearerRules#AIM_FALL_TICKS} later, on whoever is still in it.
     */
    private static void mark(Mob mob, RelicBearer b, int slot, RelicGenome g, CastProfile p, double power, LivingEntity target) {
        b.markSlot = slot;
        b.markAt = target.position();
        b.markFalls = mob.level().getGameTime() + BearerRules.AIM_FALL_TICKS;
        b.markPower = power;
        CastContext ctx = CastContext.of(mob, g, p, power, false, 0);
        double radius = Math.max(2, p.radius());
        Visuals.ring(ctx, b.markAt.add(0, 0.1, 0), radius);
        Visuals.line(ctx, Casters.hand(mob), b.markAt.add(0, 0.2, 0), 10);
        com.jams.relicforge.effect.RelicSounds.play(mob.level(), b.markAt.x, b.markAt.y, b.markAt.z, SoundEvents.EVOKER_PREPARE_SUMMON,
                SoundSource.HOSTILE, 1f, 0.7f);
    }

    private static void tickMark(Mob mob, RelicBearer b) {
        int slot = b.markSlot;
        if (slot < 0) return;
        if (slot >= b.count()) {
            b.markSlot = -1;
            return;
        }
        RelicGenome g = b.genome(slot);
        CastProfile p = b.profile(slot);
        long left = b.markFalls - mob.level().getGameTime();
        mob.getLookControl().setLookAt(b.markAt.x, b.markAt.y, b.markAt.z, 30f, 30f);
        mob.getNavigation().stop();
        if (left > 0) {
            // The telegraph quickens as the strike nears: a ring every 6 ticks, every 3 in the last half second.
            if (left % (left <= 10 ? 3 : 6) == 0) {
                CastContext ctx = CastContext.of(mob, g, p, b.markPower, false, 0);
                Visuals.ring(ctx, b.markAt.add(0, 0.1, 0), Math.max(2, p.radius()));
                if (left <= 10) Visuals.charge(ctx, Casters.hand(mob), 1f - left / 10f);
            }
            return;
        }
        b.markSlot = -1;
        EffectRunner.fireAt(CastContext.of(mob, g, p, b.markPower, false, 0), b.markAt);
    }

    private static void tickChannel(Mob mob, RelicBearer b, LivingEntity target, boolean fighting) {
        int slot = b.channeling;
        if (slot < 0) return;
        if (slot >= b.count()) {
            b.channeling = -1;
            return;
        }
        CastProfile p = b.profile(slot);
        ResourcePool pool = b.pool(p.resource());
        boolean keep = fighting && mob.getSensing().hasLineOfSight(target) && ++b.channelTicks <= BearerRules.CHANNEL_TICKS
                && pool.trySpend(p.costPerSecond() * BearerRules.COST_SCALE / 20.0);
        if (!keep) {
            endSustained(mob, b, slot);
            return;
        }
        mob.getLookControl().setLookAt(target, 30f, 30f);
        mob.getNavigation().stop();
        if (mob.tickCount % CHANNEL_PULSE == 0) {
            CastContext ctx = CastContext.of(mob, b.genome(slot), p, power(mob) * CHANNEL_PULSE / 20.0, true, CHANNEL_PULSE);
            EffectRunner.fire(ctx.aimed(aim(mob, target, b.genome(slot), p)));
        }
    }

    private static void tickToggle(Mob mob, RelicBearer b, boolean fighting) {
        int slot = b.toggled;
        if (slot < 0) return;
        if (slot >= b.count()) {
            b.toggled = -1;
            return;
        }
        b.toggleIdle = fighting ? 0 : b.toggleIdle + 1;
        CastProfile p = b.profile(slot);
        if (b.toggleIdle > BearerRules.TOGGLE_IDLE_TICKS || !b.pool(p.resource()).trySpend(p.costPerSecond() * BearerRules.COST_SCALE / 20.0)) {
            endSustained(mob, b, slot);
            return;
        }
        RelicGenome g = b.genome(slot);
        int interval = g.delivery().equals("orbiting_constructs") ? ORBIT_PULSE : TOGGLE_PULSE;
        if (mob.tickCount % interval == 0) {
            EffectRunner.fire(CastContext.of(mob, g, p, power(mob) * interval / 20.0, true, interval));
        }
    }

    private static void endSustained(Mob mob, RelicBearer b, int slot) {
        boolean toggle = b.toggled == slot;
        if (toggle && b.genome(slot) != null) com.jams.relicforge.cast.Orbits.end(mob, b.genome(slot));
        // rf99: a monster letting go of a kinesis hold hurls its mass at what it's fighting.
        if (b.channeling == slot && b.genome(slot) != null) com.jams.relicforge.cast.Kinesis.release(mob, b.genome(slot), b.profile(slot), false);
        if (b.toggled == slot) b.toggled = -1;
        if (b.channeling == slot) b.channeling = -1;
        b.setCooldown(slot, cooldown(mob, b.profile(slot)));
        if (toggle) com.jams.relicforge.effect.RelicSounds.play(mob.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.6f, 1.4f);
    }

    // --- firing -----------------------------------------------------------------------------------

    private static void fire(Mob mob, RelicBearer b, int slot, LivingEntity target) {
        RelicGenome g = b.genome(slot);
        CastProfile p = b.profile(slot);
        EffectProfile fx = EffectProfile.of(g, com.jams.relicforge.RelicContent.pool());
        double power = power(mob) * (fx.overcharge() ? 1.3 : 1.0); // the wind-up doubles as the charge
        b.lastCast = mob.level().getGameTime();

        // A secondary detonation is worth it once a target is carrying a good few stacks.
        if (fx.secondary() == SecondaryKind.DETONATE && AfflictionService.stacksFrom(target, g.seed()) >= 4) {
            CastContext ctx = CastContext.of(mob, g, p, power, false, 0);
            AfflictionService.detonateAll(ctx, 24);
            Visuals.ring(ctx, mob.position().add(0, 0.2, 0), 3.0);
            b.setCooldown(slot, cooldown(mob, p) / 2);
            return;
        }

        if (p.mode() == CastMode.INSTANT) {
            double blood = MotifRuntime.costToHealth(fx);
            boolean paid = blood > 0 ? MotifRuntime.payHealth(mob, blood) : b.pool(p.resource()).trySpend(p.cost() * BearerRules.COST_SCALE);
            if (!paid) {
                b.setCooldown(slot, 20);
                return;
            }
        }
        CastContext ctx = CastContext.of(mob, g, p, power, false, 0).aimed(aim(mob, target, g, p));
        switch (p.mode()) {
            case INSTANT -> pressInstant(mob, b, slot, g, p, power, target);
            case CHANNEL -> {
                if (com.jams.relicforge.cast.Kinesis.is(g) && !com.jams.relicforge.cast.Kinesis.available(mob, g, p)) {
                    b.setCooldown(slot, 40); // nothing near to draw on: try again later
                    return;
                }
                b.channeling = slot;
                b.channelTicks = 0;
                com.jams.relicforge.effect.RelicSounds.play(mob.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.7f, 1.6f);
            }
            case TOGGLE -> {
                b.toggled = slot;
                b.toggleIdle = 0;
                com.jams.relicforge.effect.RelicSounds.play(mob.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 0.7f, 1.4f);
            }
        }
    }

    private static int cooldown(Mob mob, CastProfile p) {
        double scale = mob instanceof com.jams.relicforge.entity.Facsimile f ? f.castCooldownScale() : BearerRules.COOLDOWN_SCALE;
        return (int) (p.cooldownTicks() * scale) + mob.getRandom().nextInt(20);
    }

    static double power(Mob mob) {
        double scale = mob instanceof com.jams.relicforge.entity.Facsimile f ? f.castPower()
                : mob instanceof com.jams.relicforge.entity.Doppelganger d ? d.castPower() : 1;
        if (mob instanceof com.jams.relicforge.entity.Doppelganger) return scale; // a lent relic: the rite's power, whatever the difficulty
        return BearerRules.power(mob.level().getDifficulty().getId()) * scale;
    }

    // --- aiming -----------------------------------------------------------------------------------

    /**
     * Where a mob aims: at the body for shots and beams (leading a moving target a little), at the
     * feet for anything that lands on the ground, and a touch high for lobbed flasks and grenades.
     */
    public static Vec3 aim(Mob mob, LivingEntity target, RelicGenome g) {
        return aim(mob, target, g, CastProfile.of(g, com.jams.relicforge.RelicContent.pool()));
    }

    /** As above, with the relic's profile at hand (its range quickens the shot, as RelicProjectile launches it). */
    public static Vec3 aim(Mob mob, LivingEntity target, RelicGenome g, CastProfile profile) {
        Vec3 eye = mob.getEyePosition();
        ConjuredSpec spec = BearerArms.spec(g);
        boolean ground;
        boolean lobbed;
        if (spec != null) {
            ground = spec.kind() == ConjuredSpec.Kind.TRAP || spec.kind() == ConjuredSpec.Kind.PLACEABLE;
            lobbed = spec.form().equals("flask") || spec.form().equals("grenade");
        } else {
            Targeting.Shape shape = Targeting.shapeOf(g.delivery());
            ground = switch (shape) {
                case AREA_AT_POINT, TRAP, WALL, SUMMON, BLINK, RITE -> true;
                default -> false;
            };
            lobbed = false;
        }
        // rf201: lead and loft by how the relic's shot really flies (a bolt is quick and flat, an orb slow and heavy).
        com.jams.relicforge.core.cast.ProjectileSpec shot = com.jams.relicforge.entity.RelicProjectile.specFor(g);
        // rf257: a falling volley comes down on whatever the aim meets first, so it's aimed straight at the body.
        lobbed |= shot.gravity() >= 0.03 && !shot.drops();
        double speed = Math.max(0.5, shot.speed() * profile.range() / 24.0);
        Vec3 point = ground ? target.position().add(0, 0.1, 0) : target.getBoundingBox().getCenter();
        double dist = eye.distanceTo(point);
        if (!ground) {
            Vec3 v = target.getDeltaMovement();
            point = point.add(v.x * dist / speed, 0, v.z * dist / speed);
        }
        if (lobbed) point = point.add(0, dist * Math.max(0.08, shot.gravity() * 1.6), 0);
        Vec3 dir = point.subtract(eye);
        return dir.lengthSqr() < 1e-6 ? mob.getLookAngle() : dir.normalize();
    }

    /** An echo a mob cast fires later: aim it at whatever the mob is fighting now. */
    public static CastContext reaim(CastContext ctx) {
        if (ctx.caster() instanceof Mob mob && mob.getTarget() != null && mob.getTarget().isAlive()) {
            return ctx.aimed(aim(mob, mob.getTarget(), ctx.genome(), ctx.profile()));
        }
        return ctx;
    }

    // --- sync -------------------------------------------------------------------------------------

    static BearerPacket packet(Mob mob, RelicBearer b) {
        List<BearerPacket.Relic> relics = new ArrayList<>();
        for (int i = 0; i < b.count(); i++) {
            RelicGenome g = b.genome(i);
            relics.add(new BearerPacket.Relic(g.seed(), g.rarity().ordinal(), g.delivery(), g.elements()));
        }
        return new BearerPacket(mob.getId(), b.elite(), relics);
    }

    static void sync(Mob mob, RelicBearer b) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mob), packet(mob, b));
    }

    static void syncTo(ServerPlayer watcher, Mob mob, RelicBearer b) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), packet(mob, b));
    }

    static Optional<RelicBearer> bearer(LivingEntity e) {
        return e instanceof Mob ? RelicBearer.get(e).filter(RelicBearer::bears) : Optional.empty();
    }
}
