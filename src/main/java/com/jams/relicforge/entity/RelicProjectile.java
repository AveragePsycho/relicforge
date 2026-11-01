package com.jams.relicforge.entity;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A relic in flight. It carries the relic's genome and flies as the relic's {@link ProjectileSpec} says (rf201):
 * passing through creatures, glancing off walls and creatures, clinging and bursting on a fuse, flying out and
 * home again, bursting into fragments. Drawn by RelicProjectileRenderer (a glowing core and a ribbon trail, or the
 * spec's own look) plus a particle trail of the relic's own element sprites.
 */
public class RelicProjectile extends Projectile {
    /** The genome, synced so the client can draw the relic's own trail. */
    private static final EntityDataAccessor<CompoundTag> GENOME = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.COMPOUND_TAG);
    /** rf201: its flight ({@link ProjectileSpec#values}), synced so the client draws its look at its size. */
    private static final EntityDataAccessor<CompoundTag> SPEC = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.COMPOUND_TAG);
    /** rf201: flying, clinging or coming home ({@link State}), and the fuse's ticks left while it clings. */
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FUSE = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.INT);
    /** rf124: the conjured weapon form it flies as (Armoury of Ages), "" for an ordinary relic shot. */
    private static final EntityDataAccessor<String> ARMS = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.STRING);

    public enum State { FLYING, CLINGING, RETURNING }

    /** A shot that glanced off something slower than this has run out of bounce and bursts where it is. */
    private static final double SPENT_SPEED = 0.12;
    /** Ticks before a shot can strike the creature it just glanced off again. */
    private static final int REHIT_TICKS = 10;
    /** A returning shot is caught this close to its caster's hand. */
    private static final double CATCH_RANGE = 1.3;

    private RelicGenome genome;
    private ProjectileSpec spec = ProjectileSpec.BOLT;
    private double intensity = 1.0;
    /** Echo projectiles never schedule another echo. Saved so the flag survives reloads. */
    private boolean echo;
    /** A fragment of another shot's burst: part of that cast, so no ground effects or fragments of its own (saved). */
    private boolean fragment;
    private int life;
    /** Strange side (RM9 Wraparound): whether it has already come back in from the caster's far side (once a shot). */
    private boolean wrapped;
    /** Creatures passed through so far: each costs the spec's falloff. */
    private int passed;
    private int bouncesLeft;
    /** rf257: surfaces and creatures glanced off so far (a carom shot gains force with each, saved). */
    private int glanced;
    /** How far it has flown out (a returning shot turns at the relic's range). */
    private double travelled;
    /** Creatures struck on this leg of its flight (out, or home again); a piercing shot never strikes one twice. */
    private final Set<Integer> struck = new HashSet<>();
    private int lastStruck = -1;
    private int lastStruckAt;
    /** While clinging: the creature it clings to (-1 for a block), and where on it. */
    private int clingTo = -1;
    private Vec3 clingOffset = Vec3.ZERO;
    private Vec3 clingNormal = new Vec3(0, 1, 0);
    private CastContext cachedContext;
    private RelicGenome clientGenome;
    private ProjectileSpec clientSpec;
    /** Client side: recent positions, newest last, for the renderer's ribbon trail. */
    private final java.util.ArrayDeque<Vec3> trailPoints = new java.util.ArrayDeque<>();
    public static final int TRAIL_LENGTH = 9;

    public RelicProjectile(EntityType<? extends RelicProjectile> type, Level level) {
        super(type, level);
    }

    /** The shot a relic fires: its delivery's, its form's, and what its motifs and modifiers do to it. */
    public static ProjectileSpec specFor(RelicGenome genome) {
        return ProjectileSpec.of(genome, RelicContent.pool());
    }

    /** rf257: the shot as its caster fires it: with their artifacts' and sets' shot stats (a bow of Ricochets). */
    public static ProjectileSpec specFor(CastContext ctx) {
        return ProjectileSpec.of(ctx.genome(), RelicContent.pool(), CastContext.book(ctx.caster()));
    }

    /**
     * The relic's whole cast of shots from the caster's hand along {@code look}: its spec's count plus any extra
     * targets, fanned {@code spread} apart and scattered, each landing its spec's share of {@code intensity}.
     */
    public static List<RelicProjectile> volley(CastContext ctx, Vec3 look, double intensity, boolean split) {
        ProjectileSpec spec = specFor(ctx);
        // A split cast fires twice its own count at half the share, fanned twice as wide (a bolt: two at +-7 degrees,
        // as before rf201); extra targets don't add to a split.
        int shots = split ? spec.count() * 2 : spec.count() + ctx.profile().extraTargets();
        double share = split ? spec.share() * 0.5 : spec.share();
        double widen = split ? 2 : 1;
        // The Margin's Splinter (three for one) and Twin Shot (two more), each at a smaller share.
        if (ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp) {
            java.util.Set<String> keys = com.jams.relicforge.spatial.SpatialCore.get(sp).map(com.jams.relicforge.spatial.SpatialCore::marginKeys).orElse(java.util.Set.of());
            if (keys.contains("splinter") || keys.contains("twin_shot")) {
                int before = shots;
                shots = com.jams.relicforge.core.leaf.margin.MarginRules.shots(shots, keys);
                share = com.jams.relicforge.core.leaf.margin.MarginRules.share(share, keys);
                widen *= Math.max(1, Math.sqrt(shots / (double) Math.max(1, before)));
            }
        }
        if (spec.drops()) return rain(ctx, spec, look, intensity * share, shots);
        List<RelicProjectile> out = new ArrayList<>();
        for (double degrees : spec.fan(shots)) {
            Vec3 dir = look.yRot((float) Math.toRadians(degrees * widen));
            if (spec.scatter() > 0) dir = scatter(ctx.level().getRandom(), dir, spec.scatter());
            out.add(launch(ctx, dir, intensity * share));
        }
        return out;
    }

    /**
     * rf257: a falling volley (a spec with a drop): loosed high, the shots come down point first over a patch round
     * where the caster aims (the first creature in the aim, else the first block), each from up to the spec's drop
     * above it, or from just under a roof. A few start higher, so they patter in rather than land as one.
     */
    private static List<RelicProjectile> rain(CastContext ctx, ProjectileSpec spec, Vec3 look, double each, int shots) {
        Vec3 eye = ctx.eye();
        Vec3 end = Targeting.blockEnd(ctx, eye, look, ctx.profile().range());
        List<LivingEntity> aimed = Targeting.alongRay(ctx, eye, end);
        Vec3 point = aimed.isEmpty() ? end : aimed.get(0).position();
        net.minecraft.util.RandomSource random = ctx.level().getRandom();
        List<RelicProjectile> out = new ArrayList<>();
        for (int i = 0; i < shots; i++) {
            double[] off = ProjectileSpec.dropOffset(i, shots);
            Vec3 ground = point.add(off[0], 0.3, off[1]);
            Vec3 top = ground.add(0, spec.drop() + (i % 3) * 0.8, 0);
            BlockHitResult roof = ctx.level().clip(new ClipContext(ground, top, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx.caster()));
            if (roof.getType() != HitResult.Type.MISS) top = new Vec3(top.x, Math.max(ground.y + 1.2, roof.getLocation().y - 0.6), top.z);
            Vec3 dir = new Vec3(0, -1, 0);
            if (spec.scatter() > 0) dir = scatter(random, dir, spec.scatter());
            out.add(launchSpec(ctx, spec, top, dir, each, ctx.echo(), ctx.withIntensity(each), spec.speed()));
        }
        Visuals.shot(ctx, ctx.hand(), point, (float) ProjectileSpec.dropPatch(shots), Visuals.SHOT_LOOSE);
        return out;
    }

    /** {@code dir} turned up to {@code degrees} off true in a random direction. */
    private static Vec3 scatter(net.minecraft.util.RandomSource random, Vec3 dir, double degrees) {
        double off = Math.toRadians(degrees) * Math.sqrt(random.nextDouble());
        double around = random.nextDouble() * Math.PI * 2;
        Vec3 right = dir.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(dir).normalize();
        Vec3 side = right.scale(Math.cos(around)).add(up.scale(Math.sin(around)));
        return dir.scale(Math.cos(off)).add(side.scale(Math.sin(off))).normalize();
    }

    /** Launches from the caster's hand along {@code direction}. */
    public static RelicProjectile launch(CastContext ctx, Vec3 direction, double intensity) {
        return launch(ctx, direction, intensity, 1.0);
    }

    /** {@code speedScale} below 1 for a weak throw or a half-drawn bow. */
    public static RelicProjectile launch(CastContext ctx, Vec3 direction, double intensity, double speedScale) {
        Vec3 start = ctx.eye().add(0, -0.2, 0).add(direction.scale(0.6));
        RelicProjectile p = launchFrom(ctx, start, direction, intensity);
        if (speedScale != 1.0) p.setDeltaMovement(p.getDeltaMovement().scale(speedScale));
        return p;
    }

    /** Launches from anywhere: sentinels fire from where they float. */
    public static RelicProjectile launchFrom(CastContext ctx, Vec3 start, Vec3 direction, double intensity) {
        return launchSpec(ctx, specFor(ctx), start, direction, intensity, ctx.echo(), ctx.withIntensity(intensity));
    }

    private static RelicProjectile launchSpec(CastContext ctx, ProjectileSpec spec, Vec3 start, Vec3 direction, double intensity,
                                              boolean echo, CastContext flightContext) {
        return launchSpec(ctx, spec, start, direction, intensity, echo, flightContext, spec.speed() * (ctx.profile().range() / 24.0));
    }

    /** {@code speed} in blocks a tick: a shot from the hand flies faster with longer reach; a falling one doesn't. */
    private static RelicProjectile launchSpec(CastContext ctx, ProjectileSpec spec, Vec3 start, Vec3 direction, double intensity,
                                              boolean echo, CastContext flightContext, double speed) {
        RelicProjectile p = new RelicProjectile(ModEntities.RELIC_PROJECTILE.get(), ctx.level());
        p.setOwner(ctx.caster());
        p.genome = ctx.genome();
        p.intensity = intensity;
        p.echo = echo;
        p.cachedContext = flightContext;
        p.setSpec(spec);
        p.entityData.set(GENOME, RelicNbt.write(ctx.genome()));
        p.setPos(start.x, start.y, start.z);
        p.shoot(direction.x, direction.y, direction.z, (float) speed, 0f);
        ctx.level().addFreshEntity(p);
        return p;
    }

    /**
     * A conjured weapon of {@code form} thrown from {@code start} (rf124, Armoury of Ages): flies flat like a
     * spear and is drawn as the weapon itself; it lands the relic's payload at {@code intensity}.
     */
    public static RelicProjectile launchArms(CastContext ctx, Vec3 start, Vec3 direction, double intensity, String form) {
        RelicProjectile p = new RelicProjectile(ModEntities.RELIC_PROJECTILE.get(), ctx.level());
        p.setOwner(ctx.caster());
        p.genome = ctx.genome();
        p.intensity = intensity;
        p.echo = true; // a calamity's weapons never echo
        p.cachedContext = ctx.withIntensity(intensity);
        // Flies as a spear; the relic's homing modifier still steers it, as it always did.
        ProjectileSpec arms = ProjectileSpec.BOLT.withLook(ProjectileSpec.Look.SPEAR).with("speed", 2.2).with("gravity", 0.02)
                .with("homing", specFor(ctx.genome()).homing());
        p.setSpec(arms);
        p.entityData.set(GENOME, RelicNbt.write(ctx.genome()));
        p.entityData.set(ARMS, form);
        p.setPos(start.x, start.y, start.z);
        p.shoot(direction.x, direction.y, direction.z, (float) (arms.speed() * 1.15), 0.6f);
        ctx.level().addFreshEntity(p);
        return p;
    }

    private void setSpec(ProjectileSpec s) {
        spec = s;
        bouncesLeft = s.bounces();
        entityData.set(SPEC, write(s));
    }

    /** The conjured weapon form it flies as, "" for none. */
    public String arms() {
        return entityData.get(ARMS);
    }

    /** How it flies; on the client, as synced. */
    public ProjectileSpec spec() {
        if (!level().isClientSide()) return spec;
        if (clientSpec == null) {
            CompoundTag tag = entityData.get(SPEC);
            if (tag.isEmpty()) return ProjectileSpec.BOLT;
            clientSpec = read(tag);
        }
        return clientSpec;
    }

    public State state() {
        int i = entityData.get(STATE);
        return State.values()[Math.max(0, Math.min(State.values().length - 1, i))];
    }

    /** rf257: a mine stuck fast that has sat long enough to be set off by a creature coming near (synced). */
    public boolean armed() {
        ProjectileSpec s = spec();
        return state() == State.CLINGING && s.trips() && s.fuseTicks() - entityData.get(FUSE) >= ProjectileSpec.ARMING_TICKS;
    }

    /** While clinging: how much of its fuse is left, 1 down to 0. */
    public float fuseLeft() {
        int total = Math.max(1, spec().fuseTicks());
        return Mth.clamp(entityData.get(FUSE) / (float) total, 0f, 1f);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SPEC.equals(key)) clientSpec = null;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(GENOME, new CompoundTag());
        entityData.define(SPEC, new CompoundTag());
        entityData.define(STATE, 0);
        entityData.define(FUSE, 0);
        entityData.define(ARMS, "");
    }

    // --- flight ------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            trail(state() == State.CLINGING ? Vec3.ZERO : getDeltaMovement());
            // Between the server's updates the client flies it on as the server would.
            State st = state();
            if (st != State.CLINGING) {
                Vec3 m = getDeltaMovement();
                setPos(getX() + m.x, getY() + m.y, getZ() + m.z);
                if (st == State.FLYING) setDeltaMovement(m.scale(spec().drag()).add(0, -spec().gravity(), 0));
                ProjectileUtil.rotateTowardsMovement(this, 0.5f);
            }
            return;
        }
        life++;
        if (genome == null) {
            discard();
            return;
        }
        if (com.jams.relicforge.effect.NullZones.nullified(level(), position())) {
            com.jams.relicforge.effect.NullZones.fizzle((ServerLevel) level(), position());
            discard();
            return;
        }
        CastContext ctx = context();
        if (ctx == null) {
            discard();
            return;
        }
        switch (state()) {
            case CLINGING -> cling(ctx);
            case RETURNING -> home(ctx);
            default -> fly(ctx);
        }
    }

    /**
     * Strange side (RM9 Wraparound): out of range, a shot of a Wraparound relic comes back in at the mirror point on the
     * caster's far side (as far off, at the height it flew), still flying the same way, once. Not into a wall, and not
     * where the world isn't loaded.
     */
    private boolean wrapAround(CastContext ctx) {
        boolean wraps = ctx.effects().rules().stream().anyMatch(r -> r.actions().stream().anyMatch(a -> a.type().equals("wraparound")));
        if (!wraps) return false;
        wrapped = true;
        LivingEntity owner = ctx.caster();
        if (owner.isRemoved() || owner.level() != level()) return false;
        Vec3 to = new Vec3(2 * owner.getX() - getX(), getY(), 2 * owner.getZ() - getZ());
        BlockPos at = BlockPos.containing(to);
        if (!level().hasChunkAt(at) || !level().noCollision(this, getBoundingBox().move(to.subtract(position())))) return false;
        com.jams.relicforge.effect.RelicSounds.play(level(), getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.CHORUS_FRUIT_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.6f);
        setPos(to.x, to.y, to.z);
        xo = to.x;
        yo = to.y;
        zo = to.z;
        life = 0;
        struck.clear();
        com.jams.relicforge.effect.RelicSounds.play(level(), to.x, to.y, to.z, net.minecraft.sounds.SoundEvents.CHORUS_FRUIT_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.4f, 1.8f);
        return true;
    }

    private void fly(CastContext ctx) {
        if (life > spec.lifeTicks()) {
            if (!spec.returns() && !wrapped && wrapAround(ctx)) return;
            if (spec.returns()) turnHome(ctx);
            else discard(); // a shot that never found anything fades out of its own trail
            return;
        }
        Vec3 motion = getDeltaMovement();
        if (spec.homing() > 0) motion = steer(ctx, motion);
        setDeltaMovement(motion);
        Entity ownerBefore = getOwner();
        Vec3 from = position();
        Vec3 to = from.add(motion);
        BlockHitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();

        // Creatures along the way, nearest first: a piercing shot strikes each and flies on.
        for (EntityHitResult hit : creaturesAlong(ctx, from, end)) {
            if (ForgeEventFactory.onProjectileImpact(this, hit)) {
                if (deflected(motion, ownerBefore, hit.getLocation())) return; // swatted, reflected or stopped
                continue; // turned aside (a stillness aura): it flies on past
            }
            LivingEntity e = (LivingEntity) hit.getEntity();
            Vec3 at = hit.getLocation();
            if (spec.trips()) {
                // rf257: a mine that meets a creature head on goes off then and there.
                burst(ctx, at, e, motion.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : motion.normalize().scale(-1));
                return;
            }
            if (spec.clings()) {
                clingTo(ctx, e, at);
                return;
            }
            if (passed < spec.pierce() || spec.returns()) {
                strike(ctx, e, at);
                continue;
            }
            if (bouncesLeft > 0) {
                strike(ctx, e, at);
                bouncesLeft--;
                glanceOff(ctx, e, at, motion);
                return;
            }
            burst(ctx, at, e, motion.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : motion.normalize().scale(-1));
            return;
        }

        if (isRemoved()) return;
        if (block.getType() != HitResult.Type.MISS && !ForgeEventFactory.onProjectileImpact(this, block)) {
            onHitBlock(block);
            if (isRemoved() || state() != State.FLYING) return;
            Vec3 n = normal(block.getDirection());
            if (spec.clings()) {
                clingToBlock(ctx, block.getLocation(), n);
            } else if (bouncesLeft > 0) {
                bounceOff(ctx, block.getLocation(), n, motion);
            } else if (spec.returns()) {
                setPos(block.getLocation().add(n.scale(0.1)));
                turnHome(ctx);
            } else {
                burst(ctx, block.getLocation(), null, n);
            }
            return;
        }

        travelled += motion.length();
        setPos(to.x, to.y, to.z);
        setDeltaMovement(motion.scale(spec.drag()).add(0, -spec.gravity(), 0));
        ProjectileUtil.rotateTowardsMovement(this, 0.5f);
        if (spec.returns() && travelled >= ctx.profile().range()) turnHome(ctx);
    }

    /**
     * After an impact listener said no: true when it did something to the shot (discarded it, sent it back, gave it
     * to someone else), so this tick's flight stops where it was met and the shot goes on as the listener left it.
     */
    private boolean deflected(Vec3 motion, @Nullable Entity ownerBefore, Vec3 at) {
        if (isRemoved()) return true;
        if (getOwner() == ownerBefore && getDeltaMovement().distanceToSqr(motion) < 1e-8) return false;
        setPos(at);
        cachedContext = null; // a new owner casts it now
        return true;
    }

    /** Coming home: straight for the caster's hand, through anything in the way, striking each creature once more. */
    private void home(CastContext ctx) {
        LivingEntity owner = ctx.caster();
        if (life > spec.lifeTicks() * 2 + 40 || owner.isRemoved() || owner.level() != level()) {
            Visuals.shot(ctx, position(), Vec3.ZERO, 0, Visuals.SHOT_FIZZLE);
            discard();
            return;
        }
        Vec3 hand = Targeting.handPos(owner);
        Vec3 to = hand.subtract(position());
        double speed = Math.max(spec.speed(), getDeltaMovement().length()) * ProjectileSpec.RETURN_SPEED;
        if (to.length() <= Math.max(CATCH_RANGE, speed)) {
            Visuals.shot(ctx, hand, getDeltaMovement(), 0, Visuals.SHOT_CATCH);
            discard();
            return;
        }
        Vec3 motion = to.normalize().scale(speed);
        Vec3 from = position();
        setDeltaMovement(motion);
        Entity ownerBefore = getOwner();
        for (EntityHitResult hit : creaturesAlong(ctx, from, from.add(motion))) {
            if (ForgeEventFactory.onProjectileImpact(this, hit)) {
                if (deflected(motion, ownerBefore, hit.getLocation())) return;
                continue;
            }
            strike(ctx, (LivingEntity) hit.getEntity(), hit.getLocation());
        }
        setDeltaMovement(motion);
        setPos(from.x + motion.x, from.y + motion.y, from.z + motion.z);
        ProjectileUtil.rotateTowardsMovement(this, 1f);
    }

    /** Stuck fast: rides along with what it clings to until its fuse runs out, then bursts. */
    private void cling(CastContext ctx) {
        int left = entityData.get(FUSE) - 1;
        entityData.set(FUSE, left);
        Entity on = clingTo >= 0 ? level().getEntity(clingTo) : null;
        if (on != null && on.isAlive()) setPos(on.position().add(clingOffset));
        if (spec.trips() && on == null) {
            // rf257: a mine arms a moment after it sticks, then bursts on the first creature that comes near.
            int sat = spec.fuseTicks() - left;
            if (sat == ProjectileSpec.ARMING_TICKS) Visuals.shot(ctx, position(), clingNormal, (float) spec.trip(), Visuals.SHOT_ARM);
            if (sat >= ProjectileSpec.ARMING_TICKS && left > 0) {
                Vec3 at = position();
                double r = spec.trip();
                LivingEntity near = level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r),
                                e -> canHitEntity(e) && e.getBoundingBox().getCenter().distanceTo(at) <= r + e.getBbWidth() * 0.5)
                        .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
                if (near != null) {
                    Visuals.shot(ctx, at, near.getBoundingBox().getCenter(), (float) r, Visuals.SHOT_TRIP);
                    burst(ctx, at, null, clingNormal);
                    return;
                }
            }
        }
        if (left <= 0) burst(ctx, position(), on instanceof LivingEntity l && l.isAlive() ? l : null, clingNormal);
    }

    // --- what it hits ------------------------------------------------------------------------------

    /** Creatures whose bodies the segment {@code from}..{@code to} crosses, nearest first, that it may strike now. */
    private List<EntityHitResult> creaturesAlong(CastContext ctx, Vec3 from, Vec3 to) {
        double reach = 0.3 + spec.size();
        AABB sweep = new AABB(from, to).inflate(reach + 1);
        List<EntityHitResult> out = new ArrayList<>();
        java.util.Map<LivingEntity, Vec3> nearest = new java.util.HashMap<>();
        for (Entity e : level().getEntities(this, sweep, this::canHitEntity)) {
            // rf296: parts (a Facsimile's limbs) stand for their body; one hit per body, where the shot first met it.
            LivingEntity living = Targeting.living(e);
            if (living == null || struck.contains(living.getId())) continue;
            if (living.getId() == lastStruck && tickCount - lastStruckAt < REHIT_TICKS) continue;
            AABB body = e.getBoundingBox().inflate(reach);
            Optional<Vec3> at = body.contains(from) ? Optional.of(from) : body.clip(from, to);
            at.ifPresent(v -> nearest.merge(living, v, (a, b) -> a.distanceToSqr(from) <= b.distanceToSqr(from) ? a : b));
            if (at.isPresent() && e instanceof FacsimilePart part && (part.piece() == com.jams.relicforge.core.facsimile.HitParts.Piece.ARM
                    || part.piece() == com.jams.relicforge.core.facsimile.HitParts.Piece.LEG) && ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp)
                com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/limb");
        }
        nearest.forEach((e, v) -> out.add(new EntityHitResult(e, v)));
        out.sort(Comparator.comparingDouble(h -> h.getLocation().distanceToSqr(from)));
        return out;
    }

    /** A hit on the way through: the relic lands on this one creature, and the shot loses some of its force. */
    private void strike(CastContext ctx, LivingEntity e, Vec3 at) {
        struck.add(e.getId());
        lastStruck = e.getId();
        lastStruckAt = tickCount;
        CastContext hit = ctx.withIntensity(intensity * spec.forceAfter(passed) * spec.caromAfter(glanced));
        passed++;
        Visuals.burst(hit, at, 8);
        EffectRunner.resolve(hit, List.of(e), null);
    }

    /** The end of its flight: the relic lands here (splash, ground effects, its form's own hit), then any fragments fly. */
    private void burst(CastContext ctx, Vec3 at, @Nullable LivingEntity direct, Vec3 normal) {
        if (isRemoved()) return;
        CastContext hit = ctx.withIntensity(intensity * spec.forceAfter(passed) * spec.caromAfter(glanced));
        double splash = spec.splash();
        List<LivingEntity> targets = new ArrayList<>();
        if (splash > 0) {
            // Creatures it already passed through took their hit on the way: the burst behind them spares them.
            for (LivingEntity t : Targeting.inArea(hit, at, splash)) if (!struck.contains(t.getId())) targets.add(t);
        } else if (direct != null) {
            targets.add(direct);
        }
        if (!arms().isEmpty()) {
            // rf124: a thrown weapon lodges where it struck the ground, or breaks on what it hit.
            Visuals.send((ServerLevel) level(), com.jams.relicforge.network.VfxPacket.Kind.ARMS_LODGE,
                    hit.genome(), at, getDeltaMovement(), com.jams.relicforge.core.rank.ArmouryCalamity.WEAPON_FORMS.indexOf(arms()),
                    direct != null ? 1 : 0);
        }
        Visuals.impact(hit, at, getDeltaMovement(), splash);
        // Nether/End step 7: the strand knot (trick "gather") pulls everything in its burst together where it landed.
        if (hit.depth() == 0 && "gather".equals(com.jams.relicforge.core.conjure.FormSpec.trick(com.jams.relicforge.RelicContent.pool(), hit.genome().form()))) {
            for (LivingEntity t : targets) {
                if (com.jams.relicforge.cast.EffectPrimitives.boss(t)) continue;
                Vec3 in = at.subtract(t.position()).multiply(1, 0, 1);
                double d = in.length();
                if (d < 0.3) continue;
                Vec3 pull = in.scale(Math.min(1, d / 3) * com.jams.relicforge.core.conjure.ConjuredSpec.GATHER_PULL / d);
                t.setDeltaMovement(t.getDeltaMovement().add(pull.x, 0.15, pull.z));
                t.hurtMarked = true;
            }
        }
        EffectRunner.resolve(hit, targets, at);
        com.jams.relicforge.cast.ConjuredForms.onProjectileHit(hit, at, direct);
        if (hit.depth() == 0 && com.jams.relicforge.core.conjure.FormSpec.look(com.jams.relicforge.RelicContent.pool(), hit.genome().form()).equals("grenade") && hit.genome().activeMotifs().contains("aftershock")) {
            com.jams.relicforge.cast.ConjuredForms.aftershock(hit, at);
        }
        Set<Integer> spared = new HashSet<>(struck);
        for (LivingEntity t : targets) spared.add(t.getId());
        fragments(hit, at, normal, spared);
        discard();
    }

    /**
     * Shards thrown out of a burst in a ring round {@code normal}, each a small pellet landing the spec's
     * fragment share. They are part of this cast (no further ground effects, echoes or fragments of their own).
     */
    private void fragments(CastContext hit, Vec3 at, Vec3 normal, Set<Integer> spared) {
        int n = spec.fragments();
        if (n <= 0) return;
        ProjectileSpec shard = spec.fragment();
        Vec3 start = at.add(normal.scale(0.25));
        double turn = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double[] d = ProjectileSpec.fragmentDirection(i, n, normal.x, normal.y, normal.z, 0.55 + 0.2 * random.nextDouble());
            Vec3 dir = new Vec3(d[0], d[1], d[2]);
            dir = rotateAbout(dir, normal, turn).add(random.nextGaussian() * 0.08, random.nextGaussian() * 0.08, random.nextGaussian() * 0.08);
            RelicProjectile f = launchSpec(hit, shard, start, dir.normalize(), intensity * spec.forceAfter(passed) * spec.caromAfter(glanced) * shard.share(), true,
                    hit.deeper(shard.share()));
            f.fragment = true;
            f.struck.addAll(spared); // the burst already hit these: shards fly out past them
        }
        Visuals.shot(hit, at, normal, n, Visuals.SHOT_SPLIT);
    }

    /** Rodrigues' rotation of {@code v} by {@code angle} about unit {@code axis}. */
    private static Vec3 rotateAbout(Vec3 v, Vec3 axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    /** Off a wall: mirrored in the surface and slowed; a shot too slow to carry on bursts where it lies. */
    private void bounceOff(CastContext ctx, Vec3 at, Vec3 n, Vec3 motion) {
        double[] r = spec.reflect(motion.x, motion.y, motion.z, n.x, n.y, n.z);
        Vec3 out = new Vec3(r[0], r[1], r[2]);
        bouncesLeft--;
        glanced++;
        if (out.length() < SPENT_SPEED) {
            burst(ctx, at, null, n);
            return;
        }
        setPos(at.add(n.scale(0.08)));
        setDeltaMovement(out);
        Visuals.shot(ctx, at, n, (float) motion.length(), Visuals.SHOT_BOUNCE);
    }

    /** Off a creature: toward the next creature nearby when there is one (a carom), otherwise straight back off it. */
    private void glanceOff(CastContext ctx, LivingEntity off, Vec3 at, Vec3 motion) {
        double speed = Math.max(SPENT_SPEED * 2, motion.length() * spec.bounciness());
        LivingEntity next = level().getEntitiesOfClass(LivingEntity.class, off.getBoundingBox().inflate(ProjectileSpec.GLANCE_RANGE),
                        e -> e != off && canHitEntity(e) && !struck.contains(e.getId()) && hasLineOfSight(at, e))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
        Vec3 out;
        if (next != null) {
            Vec3 aim = next.getBoundingBox().getCenter().subtract(at);
            double ticks = aim.length() / speed;
            out = aim.normalize().scale(speed).add(0, 0.5 * spec.gravity() * ticks, 0); // lofted to land on it
        } else {
            Vec3 n = at.subtract(off.getBoundingBox().getCenter());
            n = n.lengthSqr() < 1e-6 ? motion.normalize().scale(-1) : n.normalize();
            double[] r = spec.reflect(motion.x, motion.y, motion.z, n.x, n.y, n.z);
            out = new Vec3(r[0], r[1], r[2]);
        }
        glanced++;
        setPos(at);
        setDeltaMovement(out);
        Visuals.shot(ctx, at, out, (float) motion.length(), Visuals.SHOT_GLANCE);
    }

    private boolean hasLineOfSight(Vec3 from, Entity e) {
        return level().clip(new ClipContext(from, e.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                .getType() == HitResult.Type.MISS;
    }

    private void clingTo(CastContext ctx, LivingEntity e, Vec3 at) {
        clingTo = e.getId();
        clingOffset = at.subtract(e.position());
        Vec3 n = at.subtract(e.getBoundingBox().getCenter());
        clingNormal = n.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : n.normalize();
        startClinging(ctx, at);
    }

    private void clingToBlock(CastContext ctx, Vec3 at, Vec3 n) {
        clingTo = -1;
        clingNormal = n;
        startClinging(ctx, at.add(n.scale(0.06)));
    }

    private void startClinging(CastContext ctx, Vec3 at) {
        setPos(at);
        setDeltaMovement(Vec3.ZERO);
        entityData.set(FUSE, spec.fuseTicks());
        entityData.set(STATE, State.CLINGING.ordinal());
        Visuals.shot(ctx, at, clingNormal, spec.fuseTicks(), Visuals.SHOT_STICK);
    }

    private void turnHome(CastContext ctx) {
        struck.clear(); // each creature once a way; the rehit guard still spares the one it turned on
        entityData.set(STATE, State.RETURNING.ordinal());
        Visuals.shot(ctx, position(), getDeltaMovement(), 0, Visuals.SHOT_TURN);
    }

    private static Vec3 normal(Direction d) {
        return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
    }

    /** Gentle turn toward the nearest valid target ahead (the homing modifier, or a spec's own homing). */
    private Vec3 steer(CastContext ctx, Vec3 motion) {
        double speed = motion.length();
        LivingEntity target = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(12),
                        e -> Targeting.isValidTarget(ctx, e) && !Targeting.disguised(e) && !struck.contains(e.getId())
                                && e.position().subtract(position()).dot(motion) > 0)
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
        if (target == null || speed < 1e-4) return motion;
        Vec3 wanted = target.getBoundingBox().getCenter().subtract(position()).normalize().scale(speed);
        return motion.lerp(wanted, spec.homing()).normalize().scale(speed);
    }

    // --- client ------------------------------------------------------------------------------------

    /** Client side: the genome, once synced. */
    @Nullable
    public RelicGenome clientGenome() {
        return clientGenome;
    }

    /** Client side: recent positions, oldest first. */
    public java.util.Collection<Vec3> trailPoints() {
        return trailPoints;
    }

    /** Client side: the Lodestone trail, styled from the synced genome. */
    private void trail(Vec3 motion) {
        // A shot that jumped (strange side: a Wraparound coming in from the far side) starts its ribbon over.
        if (!trailPoints.isEmpty() && trailPoints.peekLast().distanceToSqr(position()) > 64) trailPoints.clear();
        trailPoints.addLast(position());
        while (trailPoints.size() > TRAIL_LENGTH) trailPoints.removeFirst();
        if (clientGenome == null) {
            CompoundTag tag = entityData.get(GENOME);
            if (tag.isEmpty()) return;
            clientGenome = RelicNbt.read(tag).orElse(null);
            if (clientGenome == null) return;
        }
        RelicGenome g = clientGenome;
        Vec3 pos = position();
        ProjectileSpec s = spec();
        State st = state();
        float fuse = st == State.CLINGING ? fuseLeft() : -1f;
        int age = tickCount;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.RelicVfx.trail(g, s, pos, motion, fuse, age));
    }

    // --- plumbing ----------------------------------------------------------------------------------

    /** Built lazily and reused; rebuilt if the owner entity changed (e.g. respawned). */
    private CastContext context() {
        if (genome == null || !(getOwner() instanceof LivingEntity owner) || level().isClientSide()) return null;
        if (cachedContext == null || cachedContext.caster() != owner) {
            cachedContext = CastContext.of(owner, genome, intensity);
            if (fragment) cachedContext = cachedContext.deeper(1.0);
        }
        return cachedContext;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        // rf296: a Facsimile's arm, head or leg is a blow on its body.
        if (!super.canHitEntity(entity) || !(Targeting.body(entity) instanceof LivingEntity living)) return false;
        CastContext ctx = context();
        return ctx != null && Targeting.isValidTarget(ctx, living);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        // Hits are worked out in fly() (a shot may pass through, glance off or cling); nothing else calls this.
    }

    private static CompoundTag write(ProjectileSpec s) {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, Object> e : s.values().entrySet()) {
            if (e.getValue() instanceof String str) tag.putString(e.getKey(), str);
            else if (e.getValue() instanceof Boolean b) tag.putBoolean(e.getKey(), b);
            else if (e.getValue() instanceof Number n) tag.putDouble(e.getKey(), n.doubleValue());
        }
        return tag;
    }

    private static ProjectileSpec read(CompoundTag tag) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String k : tag.getAllKeys()) {
            switch (tag.getTagType(k)) {
                case Tag.TAG_STRING -> m.put(k, tag.getString(k));
                case Tag.TAG_BYTE -> m.put(k, tag.getBoolean(k));
                default -> m.put(k, tag.getDouble(k));
            }
        }
        return ProjectileSpec.fromValues(m);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (genome != null) tag.put("Relic", RelicNbt.write(genome));
        tag.putDouble("Intensity", intensity);
        tag.putBoolean("Echo", echo);
        tag.putBoolean("Fragment", fragment);
        tag.put("Spec", write(spec));
        tag.putInt("State", entityData.get(STATE));
        tag.putInt("Fuse", entityData.get(FUSE));
        tag.putInt("Life", life);
        tag.putInt("Passed", passed);
        tag.putInt("Bounces", bouncesLeft);
        tag.putInt("Glanced", glanced);
        tag.putDouble("Travelled", travelled);
        tag.putString("Arms", arms());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        genome = tag.contains("Relic") ? RelicNbt.read(tag.getCompound("Relic")).orElse(null) : null;
        intensity = tag.getDouble("Intensity");
        echo = tag.getBoolean("Echo");
        fragment = tag.getBoolean("Fragment");
        // Shots saved before rf201 carry only a kind: fly them as their relic's spec.
        setSpec(tag.contains("Spec") ? read(tag.getCompound("Spec")) : genome != null ? specFor(genome) : ProjectileSpec.BOLT);
        if (tag.contains("Bounces")) bouncesLeft = tag.getInt("Bounces");
        entityData.set(STATE, tag.getInt("State"));
        entityData.set(FUSE, tag.getInt("Fuse"));
        life = tag.getInt("Life");
        passed = tag.getInt("Passed");
        glanced = tag.getInt("Glanced");
        travelled = tag.getDouble("Travelled");
        entityData.set(ARMS, tag.getString("Arms"));
        if (genome != null) entityData.set(GENOME, RelicNbt.write(genome));
        // What it clung to isn't saved (entity ids change across a reload): it bursts where it is when its fuse runs out.
    }
}
