package com.jams.relicforge.role;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.RoleLoadout;
import com.jams.relicforge.core.role.RoleProfile;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * Reactive relics: when a slot's trigger happens it pays its cost and fires through its own delivery,
 * payloads and elements, aimed by the trigger (at the attacker, at your feet, ahead of you, from the
 * victim), then waits out its own cooldown. If you can't pay, nothing happens. The firing is put off
 * by a tick so it never runs inside the damage that set it off.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ReactiveService {
    private ReactiveService() {}

    /** Called every server tick: low health, sprinting and landing are noticed here. */
    public static void tick(ServerPlayer player, SpatialCore core) {
        RoleLoadout l = core.loadout();
        boolean sprintStarted = core.sprintStarted(player.isSprinting());
        double fell = core.landing(player.onGround(), player.isInWater() || player.isInLava() || player.isPassenger()
                || player.getAbilities().flying || player.isFallFlying(), player.getY());
        boolean low = player.getHealth() < player.getMaxHealth() * Triggers.LOW_HEALTH && player.hurtTime > 0;
        double health = player.getHealth() / Math.max(1f, player.getMaxHealth());
        // Artifacts answer the same triggers (depth pass, step 3).
        if (player.isAlive()) {
            if (low) com.jams.relicforge.artifact.ArtifactRules.fire(player, "low_health", null, null);
            if (sprintStarted) com.jams.relicforge.artifact.ArtifactRules.fire(player, "sprint_start", null, null);
            if (fell >= Triggers.LANDING_FALL) com.jams.relicforge.artifact.ArtifactRules.fire(player, "landing", null, player.position());
        }
        if (l.reactives().isEmpty() || !player.isAlive()) return;
        for (RoleLoadout.Reactive r : l.reactives()) {
            Triggers.Spec t = spec(r);
            switch (t.event()) {
                case "low_health" -> { if (health < t.health() && player.hurtTime > 0) fire(player, core, r, null, null); }
                case "sprint_start" -> { if (sprintStarted) fire(player, core, r, null, null); }
                case "landing" -> { if (fell >= t.fall()) fire(player, core, r, null, null); }
                // rf241: a pulse, every so often while it's worn.
                // rf259: only with a foe near, so it doesn't spend Mana and flash every few seconds at nothing.
                case "interval" -> {
                    if (pulseDue(player, r.slot(), t.every(), core.reactiveCooldown(r.slot()) <= 0 && foeNear(player))) fire(player, core, r, null, null);
                }
                default -> { }
            }
        }
    }

    /** The trigger a reactive slot answers, as it plays (rf241: a datapack trigger's from its settings). */
    public static Triggers.Spec spec(RoleLoadout.Reactive r) {
        return Triggers.of(r.trigger(), com.jams.relicforge.RelicContent.pool());
    }

    /** Struck, struck by your own element, and (rf241) your own blows landing. Damage that actually landed, after armour. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        if (event.getAmount() <= 0) return;
        hit(event.getEntity(), event.getSource());
        if (event.getEntity() instanceof net.minecraft.world.entity.Mob mob && !mob.level().isClientSide()) {
            mobDamaged(mob, event.getSource());
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        DamageSource source = event.getSource();
        Entity attacker = source.getEntity();
        boolean struck = attacker instanceof LivingEntity && attacker != player && !source.is(DamageTypes.THORNS);
        if (struck) com.jams.relicforge.artifact.ArtifactRules.fire(player, "struck", (LivingEntity) attacker, null);
        SpatialCore.get(player).ifPresent(core -> {
            if (struck) struckMotifs(player, core, (LivingEntity) attacker);
            for (RoleLoadout.Reactive r : core.loadout().reactives()) {
                String on = spec(r).event();
                if (on.equals("struck") && struck) fire(player, core, r, attacker, null);
                if (on.equals("element_hit") && ofElement(source, core.genome(r.slot()))) {
                    fire(player, core, r, attacker != player ? attacker : null, source.getSourcePosition());
                }
            }
        });
    }

    /**
     * rf279: motif rules that answer being struck (the Lobby's "rearranged"), on every relic in the core, aimed at the
     * attacker. Each runs like a gear rule (ArtifactRules): its "chance" and "cooldown" conditions, a tick later.
     */
    private static void struckMotifs(ServerPlayer player, SpatialCore core, LivingEntity attacker) {
        com.jams.relicforge.core.axis.AxisPool pool = com.jams.relicforge.RelicContent.pool();
        for (int slot = 0; slot < SpatialCore.SEATS; slot++) {
            RelicGenome g = core.genome(slot);
            CastProfile profile = core.profile(slot);
            if (g == null || profile == null) continue;
            for (String m : g.activeMotifs()) {
                com.jams.relicforge.core.axis.AxisEntry e = pool.get(com.jams.relicforge.core.axis.AxisType.MOTIF, m).orElse(null);
                if (e == null) continue;
                for (int i = 0; i < e.rules().size(); i++) {
                    com.jams.relicforge.core.compose.MotifRule r = e.rules().get(i);
                    if (r.when().equals("struck")) {
                        com.jams.relicforge.artifact.ArtifactRules.runRule(player, r, "motif/" + g.seed() + "/" + m + "/" + i, g, profile, attacker);
                    }
                }
            }
        }
    }

    /**
     * rf261: the wearer slipped a blow (the evasion boon's dodge, or a dash): their dodge triggers answer, aimed at
     * whoever swung ({@code attacker}, null after a dash).
     */
    public static void dodged(ServerPlayer player, @Nullable LivingEntity attacker) {
        SpatialCore.get(player).ifPresent(core -> {
            for (RoleLoadout.Reactive r : core.loadout().reactives()) {
                if (spec(r).event().equals("dodge")) fire(player, core, r, attacker, null);
            }
        });
    }

    @SubscribeEvent
    public static void blocked(ShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity attacker = event.getDamageSource().getEntity();
        SpatialCore.get(player).ifPresent(core -> {
            for (RoleLoadout.Reactive r : core.loadout().reactives()) {
                if (spec(r).event().equals("block")) fire(player, core, r, attacker, null);
            }
        });
    }

    /** A relic-bearing mob struck: its reactive relics answer like a player's. */
    private static void mobDamaged(net.minecraft.world.entity.Mob mob, DamageSource source) {
        com.jams.relicforge.bearer.RelicBearer.get(mob).filter(com.jams.relicforge.bearer.RelicBearer::bears).ifPresent(b -> {
            Entity attacker = source.getEntity();
            boolean struck = attacker instanceof LivingEntity && attacker != mob && !source.is(DamageTypes.THORNS);
            for (RoleLoadout.Reactive r : b.loadout().reactives()) {
                String on = spec(r).event();
                if (on.equals("struck") && struck) com.jams.relicforge.bearer.MobRoles.fire(mob, b, r, attacker, null);
                if (on.equals("element_hit") && r.slot() < b.count() && ofElement(source, b.genome(r.slot()))) {
                    com.jams.relicforge.bearer.MobRoles.fire(mob, b, r, attacker != mob ? attacker : null, source.getSourcePosition());
                }
            }
        });
    }

    @SubscribeEvent
    public static void killed(LivingDeathEvent event) {
        if (event.getSource().getEntity() instanceof net.minecraft.world.entity.Mob mob && mob != event.getEntity()
                && !mob.level().isClientSide()) {
            Vec3 where = event.getEntity().position();
            com.jams.relicforge.bearer.RelicBearer.get(mob).filter(com.jams.relicforge.bearer.RelicBearer::bears).ifPresent(b -> {
                for (RoleLoadout.Reactive r : b.loadout().reactives()) {
                    if (spec(r).event().equals("kill")) com.jams.relicforge.bearer.MobRoles.fire(mob, b, r, event.getEntity(), where);
                }
            });
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player == event.getEntity()) return;
        Vec3 where = event.getEntity().position();
        SpatialCore.get(player).ifPresent(core -> {
            for (RoleLoadout.Reactive r : core.loadout().reactives()) {
                if (spec(r).event().equals("kill")) fire(player, core, r, event.getEntity(), where);
            }
        });
    }

    /**
     * rf241: a blow of your own (a melee swing, not a relic's damage, so a relic can't set itself off) landing on
     * {@code victim}: the striker's hit triggers answer, aimed at it.
     */
    private static void hit(LivingEntity victim, DamageSource source) {
        if (victim.level().isClientSide() || relicBlows > 0 || source.getDirectEntity() != source.getEntity()) return;
        if (source.getEntity() instanceof ServerPlayer player && player != victim && source.is(DamageTypes.PLAYER_ATTACK)) {
            SpatialCore.get(player).ifPresent(core -> {
                for (RoleLoadout.Reactive r : core.loadout().reactives()) {
                    if (spec(r).event().equals("hit")) fire(player, core, r, victim, null);
                }
            });
        } else if (source.getEntity() instanceof net.minecraft.world.entity.Mob mob && mob != victim && source.is(DamageTypes.MOB_ATTACK)) {
            com.jams.relicforge.bearer.RelicBearer.get(mob).filter(com.jams.relicforge.bearer.RelicBearer::bears).ifPresent(b -> {
                for (RoleLoadout.Reactive r : b.loadout().reactives()) {
                    if (spec(r).event().equals("hit")) com.jams.relicforge.bearer.MobRoles.fire(mob, b, r, victim, null);
                }
            });
        }
    }

    /** How deep we are in {@link #relicBlow}: damage dealt meanwhile is a relic's, not a blow of your own. */
    private static int relicBlows;

    /**
     * Deals damage that is a relic's own work, not your own blow landing (a martial-art strike, a shaped arm's extra
     * cut, a bleed): it is dealt as a player or mob attack, but it doesn't set off "hit" triggers.
     */
    public static void relicBlow(Runnable blow) {
        relicBlows++;
        try {
            blow.run();
        } finally {
            relicBlows--;
        }
    }

    /** How near a foe must be for a pulse to go off (rf259). */
    public static final double PULSE_FOE_RANGE = 16;
    /** Whether each player had a foe near at the last look, and when that was (looked again once a second). */
    private static final java.util.Map<java.util.UUID, long[]> FOE_SEEN = new java.util.HashMap<>();

    /**
     * Whether something is after the player within {@link #PULSE_FOE_RANGE}: a monster it may harm, or any creature with
     * the player as its target. Looked for once a second and remembered between.
     */
    public static boolean foeNear(ServerPlayer player) {
        long now = player.level().getGameTime();
        long[] seen = FOE_SEEN.computeIfAbsent(player.getUUID(), k -> new long[] {Long.MIN_VALUE, 0});
        if (seen[0] == Long.MIN_VALUE || now < seen[0] || now - seen[0] >= 20) {
            seen[0] = now;
            seen[1] = player.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, player.getBoundingBox().inflate(PULSE_FOE_RANGE),
                    m -> m.isAlive() && (m instanceof net.minecraft.world.entity.monster.Enemy && com.jams.relicforge.support.Allies.foe(player, m)
                            || com.jams.relicforge.effect.Allegiance.target(m) == player)).isEmpty() ? 0 : 1;
        }
        return seen[1] == 1;
    }

    /**
     * An interval trigger's pulse is due (rf241): {@code every} ticks since its last one and the slot ready to fire,
     * timed from the last pulse rather than the clock, so a cooldown longer than the pulse doesn't round it up to a
     * whole number of pulses. The first comes {@code every} ticks after it's worn.
     */
    public static boolean pulseDue(Entity bearer, int slot, int every, boolean ready) {
        long now = bearer.level().getGameTime();
        java.util.Map<Integer, Long> last = PULSES.computeIfAbsent(bearer, k -> new java.util.HashMap<>());
        Long then = last.get(slot);
        if (then == null || now < then) {
            last.put(slot, now);
            return false;
        }
        if (!ready || now - then < Math.max(1, every)) return false;
        last.put(slot, now);
        return true;
    }

    private static final java.util.Map<Entity, java.util.Map<Integer, Long>> PULSES = new java.util.WeakHashMap<>();

    /**
     * Whether a trigger's own conditions (rf241, its settings' "if") hold for {@code bearer}, about {@code about} (who
     * struck, what was hit or killed; null for none).
     */
    public static boolean holds(Triggers.Spec t, LivingEntity bearer, @Nullable Entity about, long seed) {
        if (!t.conditional()) return true;
        LivingEntity target = about instanceof LivingEntity l && l != bearer ? l : null;
        return t.rule().passes(com.jams.relicforge.cast.RuleFacts.situation(bearer, 0, 0, 0, target, seed));
    }

    /** Whether this damage is one of the relic's own elements: a relic's damage type, or the vanilla kind that matches. */
    static boolean ofElement(DamageSource source, @Nullable RelicGenome genome) {
        if (genome == null) return false;
        for (String e : genome.elements()) {
            if (source.is(ElementStyle.of(e).damage()) && !e.isEmpty() && ElementStyle.of(e) != ElementStyle.NEUTRAL) return true;
            boolean vanilla = switch (ElementBook.base(e)) {
                case "fire" -> source.is(DamageTypeTags.IS_FIRE);
                case "ice" -> source.is(DamageTypeTags.IS_FREEZING);
                case "lightning" -> source.is(DamageTypeTags.IS_LIGHTNING);
                case "water" -> source.is(DamageTypeTags.IS_DROWNING);
                case "force" -> source.is(DamageTypeTags.IS_EXPLOSION);
                case "earth" -> source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_STALACTITE)
                        || source.is(DamageTypes.FALLING_ANVIL) || source.is(DamageTypes.STALAGMITE);
                case "void" -> source.is(DamageTypes.FELL_OUT_OF_WORLD);
                case "corrosive" -> source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
                case "blood" -> source.is(DamageTypes.WITHER);
                case "necrotic" -> source.is(DamageTypes.WITHER) || source.is(DamageTypes.MAGIC);
                case "verdant" -> source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH) || source.is(DamageTypes.THORNS);
                case "spatial" -> source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.FLY_INTO_WALL);
                default -> false;
            };
            if (vanilla) return true;
        }
        return false;
    }

    /**
     * Fires a reactive slot if it's ready and affordable.
     *
     * @param source who set it off (aimed at, for struck, block and element hits)
     * @param at     where it happened (the victim of a kill; where elemental damage came from)
     */
    public static void fire(ServerPlayer player, SpatialCore core, RoleLoadout.Reactive r, @Nullable Entity source, @Nullable Vec3 at) {
        // rf494: a relic set silent goes off with no sound.
        com.jams.relicforge.artifact.Muffle.run(core.isSilent(r.slot()), () -> fireNow(player, core, r, source, at));
    }

    private static void fireNow(ServerPlayer player, SpatialCore core, RoleLoadout.Reactive r, @Nullable Entity source, @Nullable Vec3 at) {
        int slot = r.slot();
        RelicGenome genome = core.genome(slot);
        CastProfile profile = core.profile(slot);
        RoleProfile rp = r.profile();
        if (genome == null || profile == null || core.reactiveCooldown(slot) > 0) return;
        Triggers.Spec t = spec(r);
        if (!holds(t, player, source, genome.seed())) return;
        // rf261: aimed at the nearest foe, it doesn't go off (or cost anything) with none about.
        LivingEntity nearest = t.aim() == Triggers.Aim.NEAREST ? com.jams.relicforge.support.Allies.nearestFoe(player, Triggers.NEAREST_RANGE) : null;
        if (t.aim() == Triggers.Aim.NEAREST && nearest == null) return;
        ResourcePool pool = core.pool(rp.triggerResource());
        if (!pool.trySpend(rp.triggerCost())) return;
        core.setReactiveCooldown(slot, rp.triggerCooldownTicks());
        // Emblems (Q5): an emblem answers once; its other reactive members wait out the same cooldown.
        for (int sib : core.reactiveSiblings(slot)) core.setReactiveCooldown(sib, Math.max(core.reactiveCooldown(sib), rp.triggerCooldownTicks()));
        core.markStateDirty();

        CastContext ctx = CastContext.of(player, genome, profile, 1.0, false, 0);
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z).lengthSqr() < 1e-6 ? look : new Vec3(look.x, 0, look.z).normalize();
        Triggers.Aim aim = t.aim();
        switch (aim) {
            case SOURCE -> {
                if (source != null && source.isAlive()) ctx = ctx.aimed(source.getBoundingBox().getCenter().subtract(player.getEyePosition()));
                else if (at != null && at.distanceToSqr(player.getEyePosition()) > 0.25) ctx = ctx.aimed(at.subtract(player.getEyePosition()));
            }
            case SELF -> ctx = ctx.aimed(new Vec3(0, -1, 0));
            case AHEAD -> ctx = ctx.aimed(flat);
            case VICTIM -> { if (at != null) ctx = ctx.from(at, flat); }
            case NEAREST -> ctx = ctx.aimed(nearest.getBoundingBox().getCenter().subtract(player.getEyePosition()));
        }
        final CastContext firing = ctx;
        RelicScheduler.later(1, () -> {
            if (!player.isAlive() || player.isRemoved() || player.level() != firing.level()) return;
            EffectRunner.fire(firing);
        });
        // A flash on the bearer and the trigger's own chime (user's choice: no action-bar text).
        Visuals.boon(player.serverLevel(), genome, BoonCue.TRIGGER, player.position(), Visuals.triggerTheme(t),
                Triggers.ids().indexOf(t.event()), null);
    }
}
