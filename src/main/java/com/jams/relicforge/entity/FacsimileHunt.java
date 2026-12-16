package com.jams.relicforge.entity;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPart;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.Chase;
import com.jams.relicforge.core.facsimile.Trail;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How a Facsimile hunts, beyond its quirks and its moves (2026-11-03, Jams picked all of the threat proposal, and asked
 * that they be able to close the distance). Server side, one per Facsimile, ticked after its moves.
 *
 * <ul>
 *   <li><b>closing the distance</b> ({@link Chase}): a hunting pace no slower than a walking player, a bounding burst
 *       that outruns a sprint-jump when the gap won't close, a crouch-and-pounce at the end of it, and a winded
 *       spell after (the window to get away). It runs for where its prey is going, not where it is, and a melee
 *       blow on prey that's running away catches a heel (slowed a moment);</li>
 *   <li><b>the party</b>: a second Facsimile on the same prey goes round to its far side instead of queueing behind
 *       the first; a scream, a stare or an unmasking draws every idle one within {@link #CALL_RANGE} to the spot;</li>
 *   <li><b>hearing</b>: noise players make (blocks broken and placed, doors, chests, eating, shooting, a fight,
 *       sprinting) carries to it ({@link #hear}); with no prey it goes to the noise, listens, searches round about,
 *       and later comes back that way ({@code haunt}). Losing sight of its prey, it searches where it last saw them;</li>
 *   <li><b>ambush</b>: idle in the dark, a body picks a corner (a climber, a ceiling) and waits there, breathing;</li>
 *   <li><b>escape</b>: badly hurt, some bodies break off and flee out of sight, feed and heal, and come back with an
 *       arm grown back as something else, looking for the one who hurt them;</li>
 *   <li><b>the dark</b>: hunting unseen, it knocks wall torches and lanterns off the walls round its prey (they drop,
 *       nothing is lost), never in a settled chunk and only where its mobGriefing check allows;</li>
 *   <li><b>a friend's shape</b>: hunting one player of a group, it chooses another of them to look like from far off
 *       in the dark (client.facsimile.ImposterRender draws it).</li>
 * </ul>
 */
final class FacsimileHunt {

    private static final UUID PACE_ID = UUID.fromString("8a3c1f6e-2d47-4b9a-a1f3-6c9e2b4d7f10");
    /** How far a call (a scream, a stare, an unmasking) carries to the others. */
    static final double CALL_RANGE = 48;
    /** Loud noises carry this far to a Facsimile, quiet ones (a step) this far. */
    static final double LOUD = 24, QUIET = 12;
    /** A heard noise is worth going to for this long; a place it lost prey, worth coming back to for this long. */
    static final int HEARD_FOR = 1200, HAUNT_FOR = 12000;
    /** Below this share of its health, a body may break off and run (once a life). */
    static final double ESCAPE_HEALTH = 0.25, ESCAPE_CHANCE = 0.4, HEALED = 0.8;

    private final Facsimile f;
    final Chase chase = new Chase();
    private Chase.Result last = new Chase.Result(Chase.State.HUNT, 0, false, Chase.Event.NONE);
    private double pace = -1;
    private int paceCheck, pouncing, panting;
    private boolean pounceHit;

    /** Its prey's last few spots, for where it's going. */
    @Nullable
    private LivingEntity preyOf;
    private final Vec3[] preyAt = new Vec3[6];
    private int preyIdx, preyCount;

    /** The party round its prey: each one's own trail, to tell if any of them is on the move (mirror). */
    private final Map<UUID, Trail> partyTrails = new HashMap<>();

    @Nullable
    BlockPos heard;
    private long heardAt;
    private boolean heardLoud;
    @Nullable
    private BlockPos haunt;
    private long hauntUntil;
    @Nullable
    private LivingEntity lastTarget;
    @Nullable
    private Vec3 lastSeen;

    /** Who struck it while it was held frozen (unseen): the first it goes for when it's let go. */
    @Nullable
    UUID strikeGrudge;
    /** Who hurt it into running: who it comes back for. */
    @Nullable
    private UUID grudge;

    enum Escape { NONE, FLEEING, HIDING, RETURNING }
    Escape escape = Escape.NONE;
    private boolean escapeRolled, scarred;
    private int escapeTicks, unseenFor;
    @Nullable
    private Vec3 fledFrom;

    private int knockCooldown = 200, imposterCheck, idle;

    FacsimileHunt(Facsimile f) {
        this.f = f;
    }

    // --- who hunts like this -----------------------------------------------------------------------

    /** A wild body on its own feet: not a thrall, a puppet, a flier or a swimmer in the water, and free to move. */
    boolean ranges() {
        return !f.isThrall() && !f.isPuppet() && !f.flier() && !(f.traits().aquatic() && f.isInWater()) && !f.traits().fish()
                && f.huntsFreely() && !f.isPassenger();
    }

    /** It has prey it means to reach now (not holding, not a stalker keeping its distance, not running away). */
    boolean hunting() {
        LivingEntity t = f.getTarget();
        if (t == null || !t.isAlive() || !ranges() || escape == Escape.FLEEING || f.holding() || f.stilled()) return false;
        if (f.has("stalker") && f.holdForHunt() != null && !f.holdForHunt().committed()) return false;
        return f.distanceToSqr(t) < 40 * 40;
    }

    /** Whether the chase (not its plain blow) should be steering it. */
    boolean chaseWanted() {
        LivingEntity t = f.getTarget();
        if (!hunting() || t == null) return false;
        return f.distanceTo(t) > 6 || last.crouching() || pouncing > 0;
    }

    // --- every tick --------------------------------------------------------------------------------

    void tick() {
        LivingEntity t = f.getTarget();
        trackPrey(t);
        tickLost(t);
        tickChase(t);
        tickEscape();
        tickHaunt(t);
        tickKnock(t);
        tickImposter(t);
        if (t == null) idle++;
        else idle = 0;
    }

    private void trackPrey(@Nullable LivingEntity t) {
        if (t != preyOf) {
            preyOf = t;
            preyCount = 0;
        }
        if (t == null) return;
        preyAt[preyIdx] = t.position();
        preyIdx = (preyIdx + 1) % preyAt.length;
        if (preyCount < preyAt.length) preyCount++;
    }

    /** Its prey's way and pace, blocks a tick (from where the server has seen it, which comes in fits and starts). */
    Vec3 preyVelocity() {
        if (preyCount < preyAt.length) return Vec3.ZERO;
        Vec3 newest = preyAt[Math.floorMod(preyIdx - 1, preyAt.length)], oldest = preyAt[preyIdx];
        Vec3 v = newest.subtract(oldest).scale(1.0 / (preyAt.length - 1));
        return new Vec3(v.x, 0, v.z);
    }

    /** Losing sight of its prey, it remembers where it last saw them, and goes there. */
    private void tickLost(@Nullable LivingEntity t) {
        if (t != null && t.isAlive()) {
            if (f.getSensing().hasLineOfSight(t)) lastSeen = t.position();
            lastTarget = t;
            return;
        }
        if (lastTarget != null) {
            if (lastTarget.isAlive() && lastSeen != null && ranges()) hear(BlockPos.containing(lastSeen), true);
            lastTarget = null;
            lastSeen = null;
        }
    }

    private void tickChase(@Nullable LivingEntity t) {
        boolean hunting = hunting();
        double d = t == null ? Double.MAX_VALUE : f.distanceTo(t);
        boolean sight = t != null && f.getSensing().hasLineOfSight(t);
        boolean clear = sight && t != null && clearLeap(t);
        int lag = t instanceof ServerPlayer sp ? Math.min(3, Math.max(0, sp.latency) / 50) : 0;
        Chase.Result r = chase.tick(new Chase.Sense(hunting, d, sight, clear, f.onGround(), lag));
        last = r;
        switch (r.event()) {
            case BURST -> f.sounds().play(FacsimileSounds.Cue.BURST);
            case CROUCH -> f.sounds().play(FacsimileSounds.Cue.POUNCE_TELL);
            case POUNCE -> pounce(t);
            case WINDED -> {
                f.sounds().play(FacsimileSounds.Cue.WINDED);
                panting = 1;
            }
            default -> {}
        }
        if (r.state() == Chase.State.WINDED && ++panting % 22 == 0) f.sounds().play(FacsimileSounds.Cue.WINDED, 0.5f);
        f.setChaseState(r.state());
        // The pace: a floor on its walking speed (never a ceiling), or winded, a quarter off its own.
        double want = r.state() == Chase.State.WINDED ? -1 : escape == Escape.FLEEING ? Chase.BURST_PACE : r.pace();
        if (want != pace || --paceCheck <= 0) {
            pace = want;
            paceCheck = 20;
            applyPace(want);
        }
        if (pouncing > 0) {
            pouncing--;
            if (!pounceHit && t != null && t.isAlive() && f.getBoundingBox().inflate(0.35).intersects(t.getBoundingBox())) {
                pounceHit = true;
                float dmg = (float) f.getAttributeValue(Attributes.ATTACK_DAMAGE);
                if (t.hurt(f.damageSources().mobAttack(f), dmg)) {
                    t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1), f);
                    Vec3 push = f.getDeltaMovement().multiply(1, 0, 1);
                    t.setDeltaMovement(t.getDeltaMovement().add(push.scale(0.5)));
                    t.hurtMarked = true;
                }
                f.sounds().play(FacsimileSounds.Cue.POUNCE_HIT);
            }
        }
    }

    private boolean clearLeap(LivingEntity t) {
        Vec3 from = f.position().add(0, Math.min(1.0, f.getBbHeight() * 0.5), 0), to = t.position().add(0, Math.min(1.0, t.getBbHeight() * 0.5), 0);
        return f.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f)).getType() == HitResult.Type.MISS
                && Math.abs(t.getY() - f.getY()) < 2.5;
    }

    private void pounce(@Nullable LivingEntity t) {
        if (t == null) return;
        Vec3 v = preyVelocity();
        double[] j = Chase.leap(t.getX() - f.getX(), t.getZ() - f.getZ(), v.x, v.z);
        f.setDeltaMovement(j[0], j[1], j[2]);
        f.hasImpulse = true;
        f.setYRot((float) (Math.atan2(j[2], j[0]) * 180 / Math.PI) - 90f);
        f.yBodyRot = f.getYRot();
        pouncing = 16;
        pounceHit = false;
        f.sounds().play(FacsimileSounds.Cue.POUNCE);
    }

    /** Sets its walking speed's floor ({@code bps} blocks a second; 0 none, below 0 winded). */
    private void applyPace(double bps) {
        AttributeInstance speed = f.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        if (speed.getModifier(PACE_ID) != null) speed.removeModifier(PACE_ID);
        if (bps < 0) {
            speed.addTransientModifier(new AttributeModifier(PACE_ID, "Facsimile winded", -0.25, AttributeModifier.Operation.MULTIPLY_TOTAL));
            return;
        }
        if (bps <= 0) return;
        // Down on its front with its legs gone, nothing hurries it past a crawl (Jams 2026-12-16: crawlers sped off).
        if (f.goreDown()) return;
        double own = speed.getValue(), need = Chase.speedFor(bps);
        if (own <= 1e-4 || need <= own * 1.01) return;
        speed.addTransientModifier(new AttributeModifier(PACE_ID, "Facsimile pace", need / own - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** Where to run for: ahead of its prey along its way, or (the second on the same prey) round the far side of it. */
    Vec3 aim(LivingEntity t) {
        Vec3 leader = leaderOn(t);
        if (leader != null) {
            Vec3 away = t.position().subtract(leader).multiply(1, 0, 1);
            if (away.lengthSqr() > 1e-4) {
                Vec3 flank = t.position().add(away.normalize().scale(4));
                if (f.distanceToSqr(t) > 25) return flank;
            }
        }
        Vec3 v = preyVelocity();
        double d = f.distanceTo(t);
        double own = Math.max(0.05, Chase.blocksPerSecond(f.getAttributeValue(Attributes.MOVEMENT_SPEED)) / 20);
        double lead = Math.min(20, d / own);
        return t.position().add(v.scale(lead));
    }

    private int leaderCheck = 0;
    @Nullable
    private Vec3 leader;

    /** Another wild Facsimile already on the same prey (one with a lower id leads), if any: where it is. */
    @Nullable
    private Vec3 leaderOn(LivingEntity t) {
        if (--leaderCheck > 0) return leader;
        leaderCheck = 20;
        leader = null;
        for (Facsimile o : f.level().getEntitiesOfClass(Facsimile.class, f.getBoundingBox().inflate(24))) {
            if (o == f || !o.isAlive() || o.getTarget() != t || o.isThrall() || o.isPuppet() || o.getId() > f.getId()) continue;
            leader = o.position();
            break;
        }
        return leader;
    }

    Chase.Result chaseResult() {
        return last;
    }

    // --- its blow catches a heel ---------------------------------------------------------------------

    /** A plain blow landed on {@code t}: prey running from it is slowed a moment (its heel caught). */
    void onStrike(LivingEntity t) {
        Vec3 away = t.position().subtract(f.position()).multiply(1, 0, 1);
        boolean running = t.isSprinting() || t == preyOf && away.lengthSqr() > 1e-4 && preyVelocity().dot(away.normalize()) > 0.08;
        if (!running || f.isThrall()) return;
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0, false, true), f);
        if (t instanceof Player p) p.setSprinting(false);
    }

    // --- the party round its prey ----------------------------------------------------------------

    /** Whether anyone in the party round its prey ({@code p} included) is looking at it. */
    boolean partyWatching(Player p) {
        if (f.watchedBy(p)) return true;
        for (Player o : f.level().players()) {
            if (o == p || o.isSpectator() || o.distanceToSqr(p) > 12 * 12 || o.distanceToSqr(f) > 48 * 48) continue;
            if (f.watchedBy(o)) return true;
        }
        return false;
    }

    /** Whether anyone in the party round its prey is on the move (its prey's own movement is told separately). */
    boolean partyMoving(LivingEntity prey) {
        boolean any = false;
        for (Player o : f.level().players()) {
            if (o == prey || o.isSpectator() || o.distanceToSqr(prey) > 12 * 12) continue;
            Trail tr = partyTrails.computeIfAbsent(o.getUUID(), k -> new Trail());
            any |= tr.push(o.getX(), o.getY(), o.getZ());
        }
        if (partyTrails.size() > 16) partyTrails.clear();
        return any;
    }

    /** Held still by eyes on it: the nearest player who isn't looking, if its prey is (it turns to them). */
    @Nullable
    Player unwatching(Player prey) {
        Player best = null;
        double bd = 24 * 24;
        for (Player o : f.level().players()) {
            if (o == prey || o.isSpectator() || o.isCreative() || !o.isAlive()) continue;
            double d = o.distanceToSqr(f);
            if (d < bd && !f.watchedBy(o)) {
                bd = d;
                best = o;
            }
        }
        return best;
    }

    // --- hearing ---------------------------------------------------------------------------------

    /** A noise at {@code at}: with no prey, it goes to see (a loud one wins over a quiet one it already heard). */
    void hear(BlockPos at, boolean loud) {
        if (!ranges() || escape == Escape.FLEEING || escape == Escape.HIDING) return;
        if (f.getTarget() != null && f.getTarget().isAlive()) return;
        long now = f.level().getGameTime();
        if (heard != null && heardLoud && !loud && now - heardAt < 100) return;
        heard = at.immutable();
        heardAt = now;
        heardLoud = loud;
    }

    boolean heardFresh() {
        return heard != null && f.level().getGameTime() - heardAt < HEARD_FOR;
    }

    /** It searched where it heard you and found nothing: it'll come back that way. */
    void searched() {
        if (heard != null) {
            haunt = heard;
            hauntUntil = f.level().getGameTime() + HAUNT_FOR;
        }
        heard = null;
    }

    private void tickHaunt(@Nullable LivingEntity t) {
        if (t != null || haunt == null || heard != null) return;
        long now = f.level().getGameTime();
        if (now > hauntUntil) {
            haunt = null;
            return;
        }
        if (f.getRandom().nextInt(900) == 0 && f.distanceToSqr(Vec3.atCenterOf(haunt)) > 8 * 8) {
            heard = haunt;
            heardAt = now;
            heardLoud = false;
        }
    }

    /** Every idle wild Facsimile within {@link #CALL_RANGE} of {@code from} hears it: they come. */
    static void call(Facsimile from) {
        if (from.isThrall() || from.isPuppet() || from.isMinion()) return;
        BlockPos at = from.blockPosition();
        for (Facsimile o : from.level().getEntitiesOfClass(Facsimile.class, from.getBoundingBox().inflate(CALL_RANGE))) {
            if (o == from || !o.isAlive() || o.isThrall() || o.isPuppet()) continue;
            o.hunt().hear(at, true);
        }
    }

    /** A player's noise at {@code at}: every Facsimile within earshot hears it. */
    static void noise(ServerLevel level, Vec3 at, boolean loud) {
        double r = loud ? LOUD : QUIET;
        BlockPos pos = BlockPos.containing(at);
        for (Facsimile o : level.getEntitiesOfClass(Facsimile.class, new AABB(at, at).inflate(r))) {
            if (o.isAlive() && o.distanceToSqr(at) <= r * r) o.hunt().hear(pos, loud);
        }
    }

    // --- escape ----------------------------------------------------------------------------------

    void onHurt(DamageSource source) {
        if (escape == Escape.HIDING || escape == Escape.RETURNING) {
            // Found before it healed, or back: it fights.
            if (escape == Escape.HIDING) escape = Escape.RETURNING;
        }
        if (escapeRolled || f.getHealth() > f.getMaxHealth() * ESCAPE_HEALTH || !f.isAlive()) return;
        escapeRolled = true;
        // (The Bloomed never run off to heal: nothing is left in there to be afraid. Nor does anything with its legs gone.)
        if (!ranges() || f.isMinion() || f.isMutant() || f instanceof MimicFacsimile || f instanceof BloomedFacsimile || f.goreDown()
                || f.getRandom().nextDouble() >= ESCAPE_CHANCE) return;
        escape = Escape.FLEEING;
        escapeTicks = 0;
        unseenFor = 0;
        fledFrom = f.position();
        if (source.getEntity() instanceof Player p) grudge = p.getUUID();
        else if (f.getLastHurtByMob() instanceof Player p) grudge = p.getUUID();
        f.setPersistenceRequired();
        f.sounds().play(FacsimileSounds.Cue.FLEE);
    }

    private void tickEscape() {
        switch (escape) {
            case FLEEING -> {
                escapeTicks++;
                f.setTarget(null);
                boolean seen = false;
                for (Player p : f.level().players()) {
                    if (!p.isSpectator() && p.distanceToSqr(f) < 20 * 20 && p.hasLineOfSight(f)) seen = true;
                }
                unseenFor = seen ? 0 : unseenFor + 1;
                if (unseenFor > 60 || escapeTicks > 400) {
                    escape = Escape.HIDING;
                    escapeTicks = 0;
                }
            }
            case HIDING -> {
                escapeTicks++;
                if (f.getTarget() != null) {
                    // Found before it healed: it fights, cornered.
                    escape = Escape.RETURNING;
                    return;
                }
                if (escapeTicks % 10 == 0) f.heal(f.getMaxHealth() * 0.01f);
                if (f.getHealth() >= f.getMaxHealth() * HEALED || escapeTicks > 2400) {
                    regrow();
                    escape = Escape.RETURNING;
                    escapeTicks = 0;
                    if (fledFrom != null) {
                        heard = BlockPos.containing(fledFrom);
                        heardAt = f.level().getGameTime();
                        heardLoud = true;
                    }
                }
            }
            case RETURNING -> {
                // Looking for whoever hurt it: in reach and in sight, it's theirs again.
                if (grudge != null && f.getTarget() == null && f.level() instanceof ServerLevel sl && ++escapeTicks % 20 == 0) {
                    if ((net.minecraft.world.entity.Entity) sl.getPlayerByUUID(grudge) instanceof Player p && p.isAlive() && !p.isCreative() && !p.isSpectator()
                            && p.distanceToSqr(f) < 40 * 40 && f.getSensing().hasLineOfSight(p)) {
                        f.setTarget(p);
                    }
                }
                if (escapeTicks > 12000) escape = Escape.NONE;
            }
            default -> {}
        }
    }

    /** Healed, it comes back changed: an arm grown back as another kind of arm. */
    private void regrow() {
        scarred = true;
        f.setScarred(true);
        BodyGenome g = f.genome();
        BodyPool pool = RelicContent.bodies();
        if (g == null || pool == null || g.armL() == null) return;
        java.util.Set<String> tags = new java.util.HashSet<>();
        for (BodyPart p : BodyStats.parts(pool, g)) {
            if (p.slot() == BodyPart.Slot.ARM && p.id().equals(g.armL())) continue;
            tags.addAll(p.provides());
        }
        List<BodyPart> arms = pool.parts(BodyPart.Slot.ARM).stream().filter(p -> !p.id().equals(g.armL()) && p.fits(tags)).toList();
        if (arms.isEmpty()) return;
        BodyPart pick = arms.get(f.getRandom().nextInt(arms.size()));
        BodyGenome grown = g.withArms(pick.id(), g.armR());
        try {
            com.jams.relicforge.core.facsimile.BodyAssembly.assemble(pool, grown);   // (only a body that goes together)
        } catch (RuntimeException e) {
            return;
        }
        f.regrowAs(grown);
    }

    /** The flee goal: away from whoever is near, fast, until nobody can see it. */
    final class FleeGoal extends Goal {
        private int repath;

        FleeGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return escape == Escape.FLEEING || escape == Escape.HIDING;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (escape == Escape.HIDING) {
                // Hidden: it feeds on what it can catch, or keeps still and knits.
                Animal food = null;
                double best = 10 * 10;
                if (escapeTicks % 20 == 1 || f.getNavigation().isDone()) {
                    for (Animal a : f.level().getEntitiesOfClass(Animal.class, f.getBoundingBox().inflate(10))) {
                        double d = a.distanceToSqr(f);
                        if (a.isAlive() && d < best) {
                            best = d;
                            food = a;
                        }
                    }
                    if (food != null) {
                        if (best < 4) {
                            f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                            if (food.hurt(f.damageSources().mobAttack(f), 1000f)) {
                                f.heal(f.getMaxHealth() * 0.3f);
                                f.sounds().play(FacsimileSounds.Cue.FEED);
                            }
                        } else f.getNavigation().moveTo(food, 1.0);
                    } else f.getNavigation().stop();
                }
                return;
            }
            if (--repath > 0 && !f.getNavigation().isDone()) return;
            repath = 15;
            Player near = f.level().getNearestPlayer(f, 32);
            Vec3 from = near != null ? near.position() : fledFrom != null ? fledFrom : f.position();
            Vec3 to = DefaultRandomPos.getPosAway(f, 16, 7, from);
            if (to != null) f.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
        }
    }

    // --- searching, ambushing ------------------------------------------------------------------------

    /** With no prey but a noise heard: it goes there, stops to listen, and searches round about. */
    final class SearchGoal extends Goal {
        private int phase, ticks, sweeps;

        SearchGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return f.getTarget() == null && heardFresh() && ranges() && escape != Escape.FLEEING && escape != Escape.HIDING;
        }

        @Override
        public boolean canContinueToUse() {
            return f.getTarget() == null && heard != null && ranges() && escape != Escape.FLEEING && escape != Escape.HIDING;
        }

        @Override
        public void start() {
            phase = 0;
            ticks = 0;
            sweeps = 0;
            go(heard, heardLoud ? 1.1 : 0.9);
        }

        private void go(@Nullable BlockPos at, double speed) {
            if (at == null) return;
            f.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, speed);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
            BlockPos at = heard;
            if (at == null) return;
            switch (phase) {
                case 0 -> {
                    // Going: a newer noise sends it on to that one.
                    if (ticks % 20 == 0) go(at, heardLoud ? 1.1 : 0.9);
                    if (f.distanceToSqr(Vec3.atBottomCenterOf(at)) < 2.5 * 2.5 || (f.getNavigation().isDone() && ticks > 20) || ticks > 600) {
                        phase = 1;
                        ticks = 0;
                        f.getNavigation().stop();
                        f.setListening(true);
                        f.sounds().play(FacsimileSounds.Cue.LISTEN);
                    }
                }
                case 1 -> {
                    // Listening: stock still, head turning slowly one way, then the other.
                    f.getNavigation().stop();
                    double a = Math.toRadians(f.yBodyRot + Math.sin(ticks * 0.06) * 80 + 90);
                    f.getLookControl().setLookAt(f.getX() + Math.cos(a) * 4, f.getEyeY() - 0.2, f.getZ() + Math.sin(a) * 4, 4f, 10f);
                    if (ticks > (sweeps == 0 ? 60 : 25)) {
                        f.setListening(false);
                        if (sweeps >= 3) {
                            searched();
                            return;
                        }
                        Vec3 to = DefaultRandomPos.getPos(f, 8, 3);
                        if (to != null) f.getNavigation().moveTo(to.x, to.y, to.z, 0.8);
                        sweeps++;
                        phase = 2;
                        ticks = 0;
                    }
                }
                case 2 -> {
                    if (f.getNavigation().isDone() || ticks > 200) {
                        phase = 1;
                        ticks = 0;
                        f.setListening(true);
                    }
                }
                default -> {}
            }
        }

        @Override
        public void stop() {
            f.setListening(false);
        }
    }

    /** Idle in the dark: it picks a corner (a climber, a ceiling) and waits there, breathing. */
    final class AmbushGoal extends Goal {
        @Nullable
        private BlockPos spot;
        private int ticks, breath;
        private boolean settled;

        AmbushGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (f.getTarget() != null || heardFresh() || !ranges() || escape != Escape.NONE && escape != Escape.RETURNING) return false;
            if (f.isMinion() || f.isStoker() || f.isSplicer() || f.defender() != null || idle < 200 || f.getRandom().nextInt(120) != 0) return false;
            if (f.level().getMaxLocalRawBrightness(f.blockPosition()) > 7) return false;
            spot = findSpot();
            return spot != null;
        }

        @Override
        public boolean canContinueToUse() {
            return spot != null && f.getTarget() == null && !heardFresh() && ranges() && ticks < 3000;
        }

        @Override
        public void start() {
            ticks = 0;
            settled = false;
            breath = 120 + f.getRandom().nextInt(200);
            f.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.8);
        }

        @Override
        public void tick() {
            ticks++;
            if (spot == null) return;
            if (!settled) {
                if (f.distanceToSqr(Vec3.atBottomCenterOf(spot)) < 1.2 || (f.getNavigation().isDone() && ticks > 20) || ticks > 400) {
                    settled = true;
                    f.getNavigation().stop();
                    // A climber goes up onto the ceiling, if there is one over it.
                    if (f.canClimb()) f.hangFromCeiling();
                } else if (ticks % 40 == 0) {
                    f.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.8);
                }
                return;
            }
            f.getNavigation().stop();
            if (--breath <= 0) {
                breath = 160 + f.getRandom().nextInt(240);
                f.sounds().play(FacsimileSounds.Cue.BREATH, 0.6f);
            }
        }

        @Override
        public void stop() {
            spot = null;
        }

        /** A dark spot near by with walls on two sides at its height: a corner to wait round. */
        @Nullable
        private BlockPos findSpot() {
            BlockPos best = null;
            int bestScore = 1;
            for (int i = 0; i < 16; i++) {
                Vec3 v = DefaultRandomPos.getPos(f, 10, 4);
                if (v == null) continue;
                BlockPos p = BlockPos.containing(v);
                if (f.level().getMaxLocalRawBrightness(p) > 6) continue;
                int walls = 0;
                boolean ns = false, ew = false;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    BlockPos q = p.relative(d).above();
                    if (f.level().getBlockState(q).isCollisionShapeFullBlock(f.level(), q)) {
                        walls++;
                        if (d.getAxis() == net.minecraft.core.Direction.Axis.Z) ns = true;
                        else ew = true;
                    }
                }
                int score = walls + (ns && ew ? 2 : 0) + (f.canClimb() && !f.level().isEmptyBlock(p.above(3)) ? 1 : 0);
                if (walls >= 3) continue; // a dead end: no way to come at you from
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
            return best;
        }
    }

    /** The chase goal: runs for where its prey is going (or round the far side of it), bursts, crouches and pounces. */
    final class ChaseGoal extends Goal {
        private int repath;
        private boolean stuckPath;

        ChaseGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return chaseWanted();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = f.getTarget();
            return hunting() && t != null && (f.distanceTo(t) > 3.5 || last.crouching() || pouncing > 0);
        }

        @Override
        public void start() {
            repath = 0;
            stuckPath = false;
        }

        @Override
        public void stop() {
            f.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity t = f.getTarget();
            if (t == null) return;
            f.getLookControl().setLookAt(t, 30f, 30f);
            if (last.crouching()) {
                // The tell: it stops dead, low, its eyes on you.
                f.getNavigation().stop();
                f.setDeltaMovement(0, Math.min(0, f.getDeltaMovement().y), 0);
                return;
            }
            if (pouncing > 0) return;
            // A finished path may ask again early, but never a failed one: prey out of reach (up on a roof)
            // would otherwise have every hunter search the whole way again every tick.
            if (--repath > 0 && !(f.getNavigation().isDone() && !stuckPath)) return;
            // Far prey moves little against the path's length: ask again less often the further it is.
            double far = f.distanceTo(t);
            repath = (last.state() == Chase.State.BURST ? 3 : 6) + Math.min(14, (int) (far / 6));
            Vec3 to = aim(t);
            stuckPath = !f.getNavigation().moveTo(to.x, to.y, to.z, 1.0) && !f.getNavigation().moveTo(t, 1.0);
            if (stuckPath) repath = Math.max(repath, 20);
        }
    }

    // --- the dark ------------------------------------------------------------------------------------

    private void tickKnock(@Nullable LivingEntity t) {
        if (--knockCooldown > 0 || t == null || !(f.level() instanceof ServerLevel sl) || !ranges()) return;
        knockCooldown = 20;
        // Only hunting unseen: stalking, or out of everyone's sight.
        boolean sly = f.has("stalker") || f.has("unseen");
        if (!sly || f.distanceToSqr(t) > 24 * 24 || f.distanceToSqr(t) < 5 * 5 || watchedByAny()) return;
        BlockPos at = f.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = -1; dy <= 3; dy++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dx = -3; dx <= 3; dx++) {
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    BlockState s = sl.getBlockState(p);
                    if (!lightOnAWall(s)) continue;
                    if (com.jams.relicforge.realm.PlacedBlocks.get(sl).settled(p)) return;
                    if (!com.jams.relicforge.cast.Casters.mayEdit(sl, f, p, null)) return;
                    sl.destroyBlock(p, true, f);
                    knockCooldown = 160 + f.getRandom().nextInt(200);
                    return;
                }
            }
        }
    }

    private static boolean lightOnAWall(BlockState s) {
        return s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH) || s.is(Blocks.TORCH) || s.is(Blocks.SOUL_TORCH)
                || s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN);
    }

    private boolean watchedByAny() {
        for (Player p : f.level().players()) {
            if (!p.isSpectator() && p.distanceToSqr(f) < 48 * 48 && f.watchedBy(p)) return true;
        }
        return false;
    }

    // --- a friend's shape --------------------------------------------------------------------------

    private void tickImposter(@Nullable LivingEntity t) {
        if (--imposterCheck > 0) return;
        imposterCheck = 100;
        UUID wear = null;
        if (t instanceof Player prey && ranges() && !f.isMinion() && !f.isMutant() && !(f instanceof MimicFacsimile)) {
            UUID current = f.imposter().orElse(null);
            java.util.List<Player> others = new java.util.ArrayList<>();
            for (Player o : f.level().players()) {
                if (o == prey || o.isSpectator() || o.distanceToSqr(f) > 96 * 96) continue;
                if (o.getUUID().equals(current)) {
                    wear = current;
                    break;
                }
                others.add(o);
            }
            if (wear == null && !others.isEmpty()) wear = others.get(f.getRandom().nextInt(others.size())).getUUID();
        }
        f.setImposter(wear);
    }

    // --- saving ----------------------------------------------------------------------------------

    void save(CompoundTag tag) {
        CompoundTag h = new CompoundTag();
        h.putBoolean("EscapeRolled", escapeRolled);
        h.putBoolean("Scarred", scarred);
        h.putString("Escape", escape.name());
        if (grudge != null) h.putUUID("Grudge", grudge);
        if (fledFrom != null) {
            h.putDouble("FledX", fledFrom.x);
            h.putDouble("FledY", fledFrom.y);
            h.putDouble("FledZ", fledFrom.z);
        }
        if (haunt != null) {
            h.putLong("Haunt", haunt.asLong());
            h.putLong("HauntUntil", hauntUntil);
        }
        tag.put("Hunt", h);
    }

    void load(CompoundTag tag) {
        CompoundTag h = tag.getCompound("Hunt");
        escapeRolled = h.getBoolean("EscapeRolled");
        scarred = h.getBoolean("Scarred");
        f.setScarred(scarred);
        try {
            escape = h.contains("Escape") ? Escape.valueOf(h.getString("Escape")) : Escape.NONE;
        } catch (IllegalArgumentException e) {
            escape = Escape.NONE;
        }
        grudge = h.hasUUID("Grudge") ? h.getUUID("Grudge") : null;
        fledFrom = h.contains("FledX") ? new Vec3(h.getDouble("FledX"), h.getDouble("FledY"), h.getDouble("FledZ")) : null;
        if (h.contains("Haunt")) {
            haunt = BlockPos.of(h.getLong("Haunt"));
            hauntUntil = h.getLong("HauntUntil");
        }
    }
}
