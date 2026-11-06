package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.annex.ConstructGait;
import com.jams.relicforge.core.blight.annex.ConstructPlan;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Option;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A Construct (part 5, the Annex, step 4c; project file blight/blight-annex-design.md section 4): the Annex's elite, a
 * small body grown by the Hegemon grammar ({@link ConstructPlan}), 3 to 8 blocks across, with one core and 2 to 4 of
 * the Hegemon's moves from its parts, each with the same tell (the vein to the part lights before it lands). Only the
 * seed and strain are kept and sent: both sides grow the same body from them.
 */
public class AnnexConstruct extends Monster {
    private static final EntityDataAccessor<Long> SEED = SynchedEntityData.defineId(AnnexConstruct.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> STRAIN = SynchedEntityData.defineId(AnnexConstruct.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FOCUS = SynchedEntityData.defineId(AnnexConstruct.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FOCUS_TICK = SynchedEntityData.defineId(AnnexConstruct.class, EntityDataSerializers.INT);
    /** Withheld V6's tell: near the Decommissioned Line one plate is stripped off (which one, by the roll); -1 none. */
    private static final EntityDataAccessor<Integer> STRIPPED = SynchedEntityData.defineId(AnnexConstruct.class, EntityDataSerializers.INT);

    /** Its hitbox is never wider or taller than this (its reach is its moves; a wide box can't find its way). */
    static final float MAX_WIDTH = 2.6f, MAX_HEIGHT = 4.5f;
    private static final int DIVE_TICKS = 12;

    private final long[] readyAt = new long[Move.values().length];
    private Move casting;
    private Vec3 aim = Vec3.ZERO;
    private int diving;
    private final Set<UUID> dove = new HashSet<>();
    private SeededRandom rng;
    /** rf312: its voice, a body of its own; the wider the body, the deeper. */
    private final MobVoice voice = new MobVoice(this, SoundSource.HOSTILE,
            () -> MobVoice.idVoice(this) * Mth.clamp(1.2 - plan().span() * 0.04, 0.75, 1.15));
    /** How its body follows where it goes (feet, roll, wave), for its pose; client and server alike. */
    private ConstructGait gait;
    /** Mid-game spine (C1'): a Courier carries food to a Spire's site on its Convergence day; null when it isn't one. */
    private BlockPos errand;
    private int errandOf = -1;
    /** End step 6: a Clamp keeps to its post on a plated Strand (null for any other Construct). */
    private BlockPos guard;

    public AnnexConstruct(EntityType<? extends AnnexConstruct> type, Level level) {
        super(type, level);
        xpReward = 40;
        setPersistenceRequired();
        setMaxUpStep(1.1f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 300)
                .add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.ARMOR, 10)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(Attributes.FOLLOW_RANGE, 48);
    }

    /** Makes one at {@code at}: grown from {@code seed} at {@code strain}. Null if it can't be. */
    public static AnnexConstruct make(ServerLevel level, BlockPos at, long seed, int strain) {
        AnnexConstruct c = ModEntities.ANNEX_CONSTRUCT.get().create(level);
        if (c == null) return null;
        c.setup(seed, strain);
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        if (!level.noCollision(c)) return null;
        level.addFreshEntity(c);
        level.sendParticles(ParticleTypes.END_ROD, c.getX(), c.getY() + c.getBbHeight() / 2, c.getZ(), 30, c.getBbWidth() / 2, c.getBbHeight() / 2, c.getBbWidth() / 2, 0.02);
        return c;
    }

    public void setup(long seed, int strain) {
        entityData.set(SEED, seed);
        entityData.set(STRAIN, strain);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(ConstructPlan.health(strain));
        getAttribute(Attributes.ARMOR).setBaseValue(ConstructPlan.armour(strain));
        setHealth(getMaxHealth());
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SEED, 0L);
        entityData.define(STRAIN, 125);
        entityData.define(FOCUS, -1);
        entityData.define(FOCUS_TICK, 0);
        entityData.define(STRIPPED, -1);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SEED.equals(key) || STRAIN.equals(key)) refreshDimensions();
    }

    public ConstructPlan.Plan plan() {
        return ConstructPlan.of(entityData.get(SEED), entityData.get(STRAIN));
    }

    public HegemonGenome genome() {
        return plan().genome();
    }

    public int strain() {
        return entityData.get(STRAIN);
    }

    public int focus() {
        return entityData.get(FOCUS);
    }

    /** The posed part index whose plate is missing (never the core, part 0), or -1. */
    public int stripped(int parts) {
        int s = entityData.get(STRIPPED);
        return s < 0 || parts < 2 ? -1 : 1 + s % (parts - 1);
    }

    public void strip(int which) {
        if (entityData.get(STRIPPED) != which) entityData.set(STRIPPED, which);
    }

    public int focusTick() {
        return entityData.get(FOCUS_TICK);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        ConstructPlan.Plan p = plan();
        float w = (float) Math.min(MAX_WIDTH, Math.max(0.9, p.span() * 0.45));
        float h = (float) Math.min(MAX_HEIGHT, Math.max(1.2, p.height() * 0.85));
        return EntityDimensions.scalable(w, h);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        double r = plan().span() * 0.6 + 1;
        return new AABB(getX() - r, getY() - 1, getZ() - r, getX() + r, getY() + plan().height() + 1, getZ() + r);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new KeepInReach());
        goalSelector.addGoal(4, new Guard());
        goalSelector.addGoal(5, new Errand());
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** A Courier: makes {@code to} (its Convergence's site) when it has nobody to fight. */
    public void courier(BlockPos to, int convergence) {
        errand = to.immutable();
        errandOf = convergence;
    }

    /** A Clamp: keeps to {@code post} on its plated Strand when it has nobody to fight. */
    public void clamp(BlockPos post) {
        guard = post.immutable();
    }

    /** The post it keeps as a Clamp, or null. */
    public BlockPos guard() {
        return guard;
    }

    /** A Clamp with nobody to fight goes back to its post and holds there (it never strolls off its Strand). */
    private final class Guard extends Goal {
        Guard() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return guard != null && getTarget() == null;
        }

        @Override
        public void tick() {
            if (guard == null || tickCount % 20 != 0) return;
            if (distanceToSqr(Vec3.atBottomCenterOf(guard)) > 16) getNavigation().moveTo(guard.getX() + 0.5, guard.getY(), guard.getZ() + 0.5, 0.7);
            else getNavigation().stop();
        }
    }

    /** The Convergence it's a Courier of, or -1. */
    public int errandOf() {
        return errand == null ? -1 : errandOf;
    }

    /** A Courier with nobody to fight walks its food to the site. */
    private final class Errand extends Goal {
        Errand() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return errand != null && getTarget() == null;
        }

        @Override
        public void tick() {
            if (errand != null && tickCount % 20 == 0) getNavigation().moveTo(errand.getX() + 0.5, errand.getY(), errand.getZ() + 0.5, 0.8);
        }
    }

    /** Comes within reach of its shortest move, then holds there facing its quarry. */
    private final class KeepInReach extends Goal {
        KeepInReach() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true; // it repaths on a count of its own ticks
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && t.isAlive();
        }

        @Override
        public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 30, 30);
            double want = Math.max(2.5, shortest() * 0.75);
            if (distanceTo(t) > want || !hasLineOfSight(t)) {
                if (tickCount % 10 == 0) getNavigation().moveTo(t, 1.1);
            } else {
                getNavigation().stop();
            }
        }
    }

    private double shortest() {
        double best = 1e9;
        ConstructPlan.Plan p = plan();
        for (Option o : p.moves()) best = Math.min(best, reach(o));
        return best == 1e9 ? 4 : best;
    }

    private double reach(Option o) {
        ConstructPlan.Plan p = plan();
        return ConstructPlan.reach(o.move(), p.genome().parts().get(o.parts().get(0)), p.span());
    }

    // --- its pose -----------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            voice.tick();
            if (errand != null && level() instanceof ServerLevel sl) com.jams.relicforge.blight.Couriers.tick(sl, this, errand, errandOf);
        }
        gait().tick(new V3(getX(), getY(), getZ()), getYRot(), level().getGameTime(), this::groundAt);
    }

    /** Its gait (kept on each side; grown afresh if its body changes, as when its seed arrives on the client). */
    private ConstructGait gait() {
        HegemonGenome g = genome();
        if (gait == null || gait.genome() != g) gait = new ConstructGait(g, plan().span());
        return gait;
    }

    /** The top of the ground under (x, z) near its feet, NaN for none (a foot then stays at its body's height). */
    private double groundAt(double x, double z) {
        BlockPos.MutableBlockPos p = BlockPos.containing(x, getY() + 2, z).mutable();
        for (int i = 0; i < 6; i++, p.move(0, -1, 0)) {
            var shape = level().getBlockState(p).getCollisionShape(level(), p);
            if (!shape.isEmpty()) return p.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    /** The yaw its body is drawn at (a wheel's axle across the way it goes). */
    public float bodyYaw(float pt) {
        return (float) ConstructGait.bodyYaw(genome(), Mth.rotLerp(pt, yRotO, getYRot()));
    }

    /** Its parts, posed at {@code time} (game ticks plus the partial). */
    public List<HegemonPose.Posed> pose(double time) {
        HegemonGenome g = genome();
        float pt = (float) Mth.clamp(time - level().getGameTime(), 0, 1);
        Vec3 o = getPosition(pt);
        HegemonPose.Stance stance = gait().stance(new V3(o.x, o.y, o.z), Mth.rotLerp(pt, yRotO, getYRot()), time, pt);
        return HegemonPose.at(g, HegemonPose.Act.REST, 0, time, stance);
    }

    private List<HegemonPose.Posed> posedNow = List.of();
    private long posedAt = Long.MIN_VALUE;

    /** Where a part's end is in the world now (its pose reckoned once a tick). */
    private Vec3 partPoint(int index) {
        long now = level().getGameTime();
        if (posedAt != now) {
            posedNow = pose(now + 1.0); // the partial at 1: its body where it is now, as position() has it
            posedAt = now;
        }
        List<HegemonPose.Posed> posed = posedNow;
        if (posed.isEmpty()) return position();
        HegemonPose.Posed p = posed.get(Math.max(0, Math.min(posed.size() - 1, index)));
        return BlightHegemon.world(p.end(), position(), bodyYaw(1));
    }

    // --- its moves ------------------------------------------------------------------------------------------------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        if (rng == null) rng = new SeededRandom(entityData.get(SEED) ^ getUUID().getLeastSignificantBits());
        long now = level.getGameTime();
        if (diving > 0) dive(level);
        if (getTarget() != null && !foe(getTarget())) setTarget(null); // never the Annex's own, even struck by one
        LivingEntity t = getTarget();
        if (casting != null) {
            int part = focus();
            if (now - focusTick() < ConstructPlan.TELL) {
                tell(level, part, now);
                return;
            }
            land(level, casting, part);
            readyAt[casting.ordinal()] = now + casting.cooldown / 2 + 20;
            casting = null;
            entityData.set(FOCUS, -1);
            return;
        }
        if (t == null || !t.isAlive() || now % 10 != 0) return;
        List<Option> moves = plan().moves();
        Option o = HegemonMoves.pick(moves, readyAt, now, x -> distanceTo(t), this::reach, rng);
        if (o == null) return;
        // The nearest of the parts that give it.
        int part = o.parts().get(0);
        double best = 1e9;
        for (int i : o.parts()) {
            double d = partPoint(i).distanceToSqr(t.position());
            if (d < best) {
                best = d;
                part = i;
            }
        }
        casting = o.move();
        aim = t.position();
        entityData.set(FOCUS, part);
        entityData.set(FOCUS_TICK, (int) now);
        voice.play(BlightVoices.ANNEX_TELL, 1.2f);
    }

    private static final DustParticleOptions LIGHT = new DustParticleOptions(new Vector3f(0x2E / 255f, 0x9B / 255f, 1f), 1.2f);

    /** The tell: light gathers at the part, and a slam's ground is marked. */
    private void tell(ServerLevel level, int part, long now) {
        Vec3 p = partPoint(part);
        level.sendParticles(LIGHT, p.x, p.y, p.z, 2, 0.15, 0.15, 0.15, 0);
        if (casting == Move.SLAM && now % 4 == 0) ring(level, aim, slamRadius(), ParticleTypes.ELECTRIC_SPARK, 10);
        if (casting == Move.PULSE && now % 4 == 0) ring(level, position(), 1.5, ParticleTypes.ELECTRIC_SPARK, 10);
    }

    private double slamRadius() {
        return 1.5 + plan().span() * 0.15;
    }

    private double hit(Move m) {
        Option o = null;
        for (Option x : plan().moves()) if (x.move() == m) o = x;
        return ConstructPlan.damage(m, strain(), o == null ? 1 : o.copies());
    }

    private void land(ServerLevel level, Move m, int part) {
        Vec3 from = partPoint(part);
        LivingEntity t = getTarget();
        float damage = (float) hit(m);
        Option opt = null;
        for (Option x : plan().moves()) if (x.move() == m) opt = x;
        double reach = opt == null ? 6 : reach(opt);
        switch (m) {
            case BEAM -> {
                if (t == null) return;
                Vec3 to = t.getEyePosition();
                HitResult h = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                Vec3 end = h.getType() == HitResult.Type.MISS ? to : h.getLocation();
                line(level, from, end, ParticleTypes.END_ROD);
                if (h.getType() == HitResult.Type.MISS && from.distanceTo(to) <= reach) strike(t, damage, Vec3.ZERO);
                voice.play(BlightVoices.ANNEX_BEAM, 1.5f);
            }
            case PULSE -> {
                double r = reach;
                for (int k = 1; k <= 3; k++) ring(level, position(), r * k / 3, ParticleTypes.CLOUD, 4 + 4 * k);
                for (LivingEntity e : foes(level, position(), r)) {
                    if (!e.onGround()) continue; // jumped it
                    Vec3 away = e.position().subtract(position()).normalize();
                    strike(e, damage, new Vec3(away.x * 0.8, 0.5, away.z * 0.8));
                }
                voice.play(BlightVoices.ANNEX_PULSE, 1.4f);
            }
            case LANCE -> {
                Vec3 dir = aim.add(0, 1, 0).subtract(from);
                if (dir.lengthSqr() < 1e-4) return;
                Vec3 end = from.add(dir.normalize().scale(reach + 2));
                HitResult h = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                if (h.getType() != HitResult.Type.MISS) end = h.getLocation();
                line(level, from, end, ParticleTypes.CRIT);
                for (LivingEntity e : foes(level, from.add(end).scale(0.5), from.distanceTo(end) / 2 + 2)) {
                    if (distToSegment(e.getBoundingBox().getCenter(), from, end) <= 1.2 + e.getBbWidth() / 2) strike(e, damage, dir.normalize().scale(0.6));
                }
                voice.play(BlightVoices.ANNEX_LANCE, 1.4f);
            }
            case SLAM -> {
                double r = slamRadius();
                level.sendParticles(ParticleTypes.EXPLOSION, aim.x, aim.y + 0.3, aim.z, 3, r / 2, 0.1, r / 2, 0);
                for (LivingEntity e : foes(level, aim, r)) strike(e, damage, new Vec3(0, 0.4, 0));
                MobVoice.playAt(level, aim.x, aim.y, aim.z, BlightVoices.ANNEX_SLAM, SoundSource.HOSTILE, 1.6f, 1f);
            }
            case LASH -> {
                if (t == null || from.distanceTo(t.position()) > reach) return;
                line(level, from, t.getBoundingBox().getCenter(), ParticleTypes.SWEEP_ATTACK);
                Vec3 away = t.position().subtract(position()).normalize();
                strike(t, damage, new Vec3(away.x * 1.1, 0.35, away.z * 1.1));
                voice.play(BlightVoices.ANNEX_LASH, 1.4f);
            }
            case TETHER -> {
                if (t == null || from.distanceTo(t.position()) > reach) return;
                line(level, from, t.getBoundingBox().getCenter(), ParticleTypes.ENCHANTED_HIT);
                Vec3 in = position().subtract(t.position());
                strike(t, damage * 0.5f, new Vec3(in.x * 0.18, 0.35, in.z * 0.18));
                voice.play(BlightVoices.ANNEX_TETHER, 1.5f);
            }
            case VOLLEY -> {
                int n = Math.max(3, genome().symmetry());
                // One spoke at where its quarry stood; the ground between the spokes is safe.
                double turn = Math.atan2(aim.z - getZ(), aim.x - getX());
                for (int k = 0; k < n; k++) {
                    double a = turn + k * 2 * Math.PI / n;
                    Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
                    Vec3 start = position().add(0, 1, 0);
                    line(level, start, start.add(dir.scale(reach)), ParticleTypes.CRIT);
                    for (LivingEntity e : foes(level, position(), reach)) {
                        Vec3 off = e.position().subtract(position());
                        double along = off.x * dir.x + off.z * dir.z, across = Math.abs(-off.x * dir.z + off.z * dir.x);
                        if (along > 0 && across <= 1.0 + e.getBbWidth() / 2) strike(e, damage, dir.scale(0.4));
                    }
                }
                voice.play(BlightVoices.ANNEX_VOLLEY, 1.5f);
            }
            case DIVE -> {
                Vec3 to = aim.subtract(position());
                double d = to.horizontalDistance();
                if (d < 0.5) return;
                setDeltaMovement(to.x / d * 1.4, 0.45, to.z / d * 1.4);
                hasImpulse = true;
                diving = DIVE_TICKS;
                dove.clear();
                voice.play(BlightVoices.ANNEX_DIVE, 1.3f);
            }
        }
    }

    /** While it dives: whatever it runs into takes the blow, once. */
    private void dive(ServerLevel level) {
        diving--;
        for (LivingEntity e : foes(level, getBoundingBox().getCenter(), getBbWidth() / 2 + 1.2)) {
            if (dove.add(e.getUUID())) strike(e, (float) hit(Move.DIVE), getDeltaMovement().multiply(1, 0, 1).normalize().scale(0.9).add(0, 0.3, 0));
        }
    }

    private void strike(LivingEntity e, float damage, Vec3 push) {
        if (e == this || !foe(e)) return;
        DamageSource src = damageSources().mobAttack(this);
        if (e.hurt(src, damage) && push.lengthSqr() > 0) {
            e.push(push.x, push.y, push.z);
            e.hurtMarked = true;
        }
    }

    /** Who its moves hurt: the living near {@code at}, but for the Blight's own and other Constructs. */
    private List<LivingEntity> foes(ServerLevel level, Vec3 at, double r) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, Math.max(2, r * 0.6), r),
                e -> e != this && e.isAlive() && foe(e) && e.distanceToSqr(at) <= (r + e.getBbWidth()) * (r + e.getBbWidth()));
    }

    static boolean foe(LivingEntity e) {
        if (e instanceof AnnexConstruct) return false;
        if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
        if (e instanceof Mob m && Blight.get(m) != null) return false;
        return !(e instanceof BlightSovereign) && !(e instanceof BlightHegemon) && !(e instanceof BlightTender)
                && !(e instanceof BlightConstruct) && !(e instanceof BlightSentry);
    }

    private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double t = ab.lengthSqr() < 1e-6 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / ab.lengthSqr(), 0, 1);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private static void line(ServerLevel level, Vec3 a, Vec3 b, ParticleOptions p) {
        int n = (int) Math.min(10, Math.ceil(a.distanceTo(b)));
        for (int i = 0; i <= n; i++) {
            Vec3 v = a.lerp(b, i / (double) Math.max(1, n));
            level.sendParticles(p, v.x, v.y, v.z, 1, 0, 0, 0, 0);
        }
    }

    private static void ring(ServerLevel level, Vec3 at, double r, ParticleOptions p, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            level.sendParticles(p, at.x + Math.cos(a) * r, at.y + 0.2, at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    // --- the rest -----------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putLong("ConstructSeed", entityData.get(SEED));
        t.putInt("ConstructStrain", strain());
        if (errand != null) {
            t.putLong("Errand", errand.asLong());
            t.putInt("ErrandOf", errandOf);
        }
        if (guard != null) t.putLong("Guard", guard.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(SEED, t.getLong("ConstructSeed"));
        if (t.contains("ConstructStrain")) entityData.set(STRAIN, t.getInt("ConstructStrain"));
        if (t.contains("Errand")) {
            errand = BlockPos.of(t.getLong("Errand"));
            errandOf = t.getInt("ErrandOf");
        }
        if (t.contains("Guard")) guard = BlockPos.of(t.getLong("Guard"));
        refreshDimensions();
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean shouldDespawnInPeaceful() {
        return true;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    // rf312: a layered voice in its body's grain (BlightVoices), not one beacon hum for every body.
    @Override
    public void playAmbientSound() {
        voice.play(BlightVoices.annex(genome().locomotion(), BlightVoices.IDLE), getSoundVolume());
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice.play(BlightVoices.annex(genome().locomotion(), BlightVoices.HURT), getSoundVolume());
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && !level().isClientSide()) voice.play(BlightVoices.annex(genome().locomotion(), BlightVoices.DEATH), 1.2f);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    protected float getSoundVolume() {
        return 0.8f;
    }
}
