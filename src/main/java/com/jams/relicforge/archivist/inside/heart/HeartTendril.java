package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.archivist.inside.HeartFight;
import com.jams.relicforge.archivist.inside.HeartRoom;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.archivist.inside.InsideState;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One of the Heart's six tendrils in Form 1 (H4 again): rooted at the cage's foot, it rears, slams and sweeps the floor
 * by rib {@link #rib}; after a slam its Blight bloom opens (its only weak point) and enough hurt there severs it
 * ({@code HeartFight.tendrilCut}). A slam on its rib's ledge drains the ledge's battery ({@code HeartFight.ledgeStruck}).
 *
 * <p>The entity is the tendril's hurtbox: at its blade, or where its bloom lies once it's slammed. Its root ({@link #base})
 * and its blade ({@link #tip}) are synced, and the renderer draws the chain between them. The cycle ({@link HeartMoves}):
 * idle at rest, swaying; REAR over a player in its half of the hall (or its own ledge), the spot marked on the floor;
 * SLAM down onto it; the BLOOM open for a few seconds, the only time it can be hurt; RETRACT. Sometimes a SWEEP instead:
 * the blade laid on the floor and swung round across its rib, to be jumped or hidden from. The six start staggered.
 */
public class HeartTendril extends Monster {
    private static final EntityDataAccessor<Integer> RIB = SynchedEntityData.defineId(HeartTendril.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(HeartTendril.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> BASE = SynchedEntityData.defineId(HeartTendril.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> TIP = SynchedEntityData.defineId(HeartTendril.class, EntityDataSerializers.VECTOR3);

    // the server's side
    private int age, len;
    /** Where the blade set out from this phase, where it's going, and the spot it's aimed at. */
    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO, aim = Vec3.ZERO;
    /** A sweep's radius and way round. */
    private double sweepR;
    private int sweepDir = 1;
    private boolean started;
    @Nullable
    private UUID mark;
    private final Set<UUID> struck = new HashSet<>();

    // the client's
    private int phaseAt;
    private Vec3 tipO, tipNow;

    public HeartTendril(EntityType<? extends HeartTendril> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setPersistenceRequired();
        xpReward = 0;
        noCulling = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 80).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.ATTACK_DAMAGE, 8).add(Attributes.FOLLOW_RANGE, 96);
    }

    /** A tendril for rib {@code rib}, its root at {@code base}. */
    public static HeartTendril spawn(ServerLevel level, int rib, Vec3 base) {
        HeartTendril t = HeartContent.TENDRIL.get().create(level);
        if (t == null) return null;
        t.entityData.set(RIB, rib);
        t.entityData.set(BASE, new Vector3f((float) base.x, (float) base.y, (float) base.z));
        double[] r = HeartMoves.rest(rib, base.x, base.y, base.z, 0);
        t.moveTo(r[0], r[1], r[2], 0, 0);
        t.setTip(new Vec3(r[0], r[1], r[2]));
        level.addFreshEntity(t);
        return t;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(RIB, 0);
        entityData.define(PHASE, HeartMoves.T_IDLE);
        entityData.define(BASE, new Vector3f());
        entityData.define(TIP, new Vector3f());
    }

    public int rib() {
        return entityData.get(RIB);
    }

    /** Its phase ({@link HeartMoves#T_IDLE}...). */
    public int phase() {
        return entityData.get(PHASE);
    }

    /** Where it roots, at the cage's foot. */
    public Vec3 base() {
        Vector3f b = entityData.get(BASE);
        return new Vec3(b.x, b.y, b.z);
    }

    /** Where its blade is (on the client, between the last two ticks). */
    public Vec3 tip(float partial) {
        if (tipNow == null) {
            Vector3f t = entityData.get(TIP);
            return new Vec3(t.x, t.y, t.z);
        }
        return tipO.lerp(tipNow, partial);
    }

    /** Whether its bloom is open: the only time it can be hurt. */
    public boolean bloomOpen() {
        return phase() == HeartMoves.T_BLOOM;
    }

    /** Ticks (with the partial tick) since its phase changed, on the client. */
    public float sincePhase(float partial) {
        return tickCount - phaseAt + partial;
    }

    private void setTip(Vec3 t) {
        entityData.set(TIP, new Vector3f((float) t.x, (float) t.y, (float) t.z));
    }

    private void setPhase(int p, int length) {
        entityData.set(PHASE, p);
        age = 0;
        // each tendril cut makes the rest quicker to rear and to strike again (P3A)
        len = p == HeartMoves.T_REAR || p == HeartMoves.T_IDLE ? HeartMoves.hasted(length, cuts()) : length;
        from = tip(1);
    }

    private int cuts() {
        return level() instanceof ServerLevel level && level.getServer() != null ? HeartFight.cutCount(level.getServer()) : 0;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key)) {
            phaseAt = tickCount;
            refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return bloomOpen() ? EntityDimensions.scalable(2.4f, 2.0f) : EntityDimensions.scalable(1.4f, 1.4f);
    }

    // ---- ticking ------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        noPhysics = true;
        setNoGravity(true);
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) {
            Vector3f t = entityData.get(TIP);
            Vec3 now = new Vec3(t.x, t.y, t.z);
            tipO = tipNow == null ? now : tipNow;
            tipNow = now;
            if (bloomOpen() && tickCount % 3 == 0) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.inside.InsideVfx.tendrilBloom(level(),
                        getX(), getY() + 1, getZ()));
            }
            return;
        }
        if (level() instanceof ServerLevel level && !isDeadOrDying()) step(level);
    }

    private void step(ServerLevel level) {
        Vec3 base = base();
        int rib = rib();
        if (!started) {
            started = true;
            setPhase(HeartMoves.T_IDLE, HeartMoves.stagger(rib));
        }
        age++;
        double k = len <= 0 ? 1 : Math.min(1, age / (double) len);
        Vec3 tip;
        switch (phase()) {
            case HeartMoves.T_REAR -> {
                // track its mark for most of the rear, then commit
                Player p = markPlayer(level);
                if (p != null && age < len * 0.7) aim = aimAt(base, p.position());
                double[] r = HeartMoves.rear(base.x, base.y, base.z, aim.x, aim.y, aim.z);
                tip = from.lerp(new Vec3(r[0], r[1], r[2]), HeartMoves.ease(k * 1.4));
                if (age % 4 == 0) telegraph(level, aim, HeartMoves.T_SLAM_R);
                if (age >= len) setPhase(HeartMoves.T_SLAM, HeartMoves.SLAM_DOWN_T);
            }
            case HeartMoves.T_SLAM -> {
                tip = from.lerp(aim, k * k);
                if (age >= len) {
                    tip = aim;
                    impact(level, rib);
                    setPhase(HeartMoves.T_BLOOM, HeartMoves.BLOOM_T);
                    level.playSound(null, BlockPos.containing(aim), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 3f, 0.6f);
                }
            }
            case HeartMoves.T_BLOOM -> {
                tip = aim;
                if (age >= len) {
                    setPhase(HeartMoves.T_RETRACT, HeartMoves.RETRACT_T);
                    level.playSound(null, BlockPos.containing(aim), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 2f, 0.6f);
                }
            }
            case HeartMoves.T_SWEEP_UP -> {
                double[] s = HeartMoves.sweep(rib, sweepR, sweepDir, 0);
                tip = from.lerp(new Vec3(s[0], s[1], s[2]), HeartMoves.ease(k));
                if (age % 4 == 0) {
                    Vec3[] path = new Vec3[9];
                    for (int q = 0; q < path.length; q++) {
                        double[] m = HeartMoves.sweep(rib, sweepR, sweepDir, q * 0.125);
                        path[q] = new Vec3(m[0], m[1], m[2]);
                    }
                    InsideCues.tendrilSweepTell(level, path);
                }
                if (age >= len) {
                    struck.clear();
                    setPhase(HeartMoves.T_SWEEP, HeartMoves.SWEEP_T);
                    level.playSound(null, BlockPos.containing(tip), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.5f, 0.5f);
                }
            }
            case HeartMoves.T_SWEEP -> {
                double[] s = HeartMoves.sweep(rib, sweepR, sweepDir, HeartMoves.ease(k));
                tip = new Vec3(s[0], s[1], s[2]);
                sweeping(level, base, tip);
                if (age % 5 == 0) level.playSound(null, BlockPos.containing(tip), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2f, 0.5f);
                if (age >= len) setPhase(HeartMoves.T_RETRACT, HeartMoves.RETRACT_T);
            }
            case HeartMoves.T_RETRACT -> {
                double[] r = HeartMoves.rest(rib, base.x, base.y, base.z, tickCount);
                tip = from.lerp(new Vec3(r[0], r[1], r[2]), HeartMoves.ease(k));
                if (age >= len) setPhase(HeartMoves.T_IDLE, HeartMoves.IDLE_MIN + random.nextInt(HeartMoves.IDLE_SPREAD));
            }
            default -> {
                double[] r = HeartMoves.rest(rib, base.x, base.y, base.z, tickCount);
                tip = new Vec3(r[0], r[1], r[2]);
                if (age >= len) begin(level, base, rib);
            }
        }
        setTip(tip);
        Vec3 at = tip;
        if (bloomOpen()) {
            double[] b = HeartMoves.bloomAt(base.x, base.y, base.z, tip.x, tip.y, tip.z);
            at = new Vec3(b[0], b[1] - 0.6, b[2]);
        }
        setPos(at.x, at.y, at.z);
    }

    /** From idle, a new cycle: a slam (or now and then a sweep) at someone in its half of the hall, or at its ledge. */
    private void begin(ServerLevel level, Vec3 base, int rib) {
        List<Player> mine = new ArrayList<>(), onLedge = new ArrayList<>();
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(base, base).inflate(HeartMoves.T_REACH, 48, HeartMoves.T_REACH), this::valid)) {
            if (!HeartMoves.inSector(rib, p.getX(), p.getZ())) continue;
            mine.add(p);
            if (HeartMoves.onLedge(rib, p.getX(), p.getY(), p.getZ())) onLedge.add(p);
        }
        // a ledge nearly full draws it: it goes for the battery before the lance can fire (P3A)
        if (HeartFight.ledgeCharge(level.getServer(), rib) >= HeartMoves.LEDGE_DRAW && random.nextDouble() < 0.85) {
            double[] c = HeartPlan.cell(rib);
            Player on = onLedge.isEmpty() ? null : onLedge.get(random.nextInt(onLedge.size()));
            aim = aimAt(base, on != null ? on.position() : new Vec3(c[0], HeartPlan.LEDGE_STAND, c[1]));
            mark = on == null ? null : on.getUUID();
            setPhase(HeartMoves.T_REAR, HeartMoves.REAR_T);
            level.playSound(null, BlockPos.containing(tip(1)), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 3f, 0.4f);
            return;
        }
        Player target = null;
        if (!onLedge.isEmpty() && random.nextDouble() < 0.6) target = onLedge.get(random.nextInt(onLedge.size()));
        else if (!mine.isEmpty()) target = mine.get(random.nextInt(mine.size()));
        if (target == null) {
            if (random.nextDouble() < 0.35) {
                // nobody in reach: it keeps its ledge under pressure
                double[] c = HeartPlan.cell(rib);
                aim = aimAt(base, new Vec3(c[0], HeartPlan.LEDGE_STAND, c[1]));
                mark = null;
                setPhase(HeartMoves.T_REAR, HeartMoves.REAR_T);
                level.playSound(null, BlockPos.containing(tip(1)), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 3f, 0.5f);
            } else {
                setPhase(HeartMoves.T_IDLE, HeartMoves.IDLE_MIN / 2 + random.nextInt(HeartMoves.IDLE_SPREAD));
            }
            return;
        }
        mark = target.getUUID();
        boolean onFloor = target.getY() < HeartPlan.LEDGE_STAND - 1;
        if (onFloor && random.nextDouble() < HeartMoves.SWEEP_CHANCE) {
            sweepR = HeartMoves.sweepR(HeartPlan.reach(target.getX(), target.getZ()));
            sweepDir = random.nextBoolean() ? 1 : -1;
            setPhase(HeartMoves.T_SWEEP_UP, HeartMoves.SWEEP_UP_T);
            level.playSound(null, BlockPos.containing(tip(1)), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 3f, 0.7f);
            return;
        }
        aim = aimAt(base, target.position());
        setPhase(HeartMoves.T_REAR, HeartMoves.REAR_T);
        level.playSound(null, BlockPos.containing(tip(1)), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 3f, 0.5f);
    }

    private Vec3 aimAt(Vec3 base, Vec3 at) {
        double[] a = HeartMoves.clampAim(base.x, base.y, base.z, at.x, at.y, at.z);
        // on the floor as the room stands: up on a risen plate, down in a sunk one or the pit
        if (a[1] == HeartMoves.FLOOR_TOP && level() instanceof ServerLevel level && Inside.in(level))
            a[1] = HeartRoom.floorTop(InsideState.of(level.getServer()).heart().arena, a[0], a[2]);
        return new Vec3(a[0], a[1], a[2]);
    }

    @Nullable
    private Player markPlayer(ServerLevel level) {
        if (mark == null) return null;
        Player p = level.getPlayerByUUID(mark);
        return p != null && valid(p) && HeartMoves.inSector(rib(), p.getX(), p.getZ()) ? p : null;
    }

    /** The spot it's about to slam, ringed on the ground. */
    private void telegraph(ServerLevel level, Vec3 at, double r) {
        InsideCues.tendrilTell(level, at, r, age);
    }

    /** The slam lands: everyone round it hurt and thrown; on its ledge, the battery spills. */
    private void impact(ServerLevel level, int rib) {
        Vec3 at = aim;
        level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.5f, 0.6f);
        level.playSound(null, BlockPos.containing(at), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 3f, 0.5f);
        InsideCues.tendrilSlam(level, at, level.getBlockState(BlockPos.containing(at).below()));
        double r = HeartMoves.T_SLAM_R;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(r, 3, r), this::valid)) {
            Vec3 d = p.position().subtract(at).multiply(1, 0, 1);
            double dist = d.length();
            if (dist > r || Math.abs(p.getY() - at.y) > 2.5) continue;
            Vec3 away = dist < 1e-3 ? new Vec3(1, 0, 0) : d.scale(1 / dist);
            p.hurt(damageSources().mobAttack(this), (float) (HeartMoves.T_SLAM_HIT * (1 - 0.4 * dist / r)));
            p.push(away.x * 1.2, 0.5, away.z * 1.2);
            p.hurtMarked = true;
        }
        if (HeartMoves.onLedge(rib, at.x, at.y, at.z)) HeartFight.ledgeStruck(level, rib);
        else if (Inside.in(level)) HeartRoom.slammed(level, at.x, at.z);
    }

    /** A sweep: whoever's on the floor in its path (not jumping it, not behind cover) is hurt and thrown aside. */
    private void sweeping(ServerLevel level, Vec3 base, Vec3 tip) {
        Vec3 back = new Vec3(base.x - tip.x, 0, base.z - tip.z);
        back = back.lengthSqr() < 1e-4 ? Vec3.ZERO : back.normalize().scale(6);
        Vec3 a = tip, b = tip.add(back);
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(a, b).inflate(HeartMoves.SWEEP_REACH + 1, 3, HeartMoves.SWEEP_REACH + 1), this::valid)) {
            if (struck.contains(p.getUUID())) continue;
            if (p.getY() > tip.y + HeartMoves.SWEEP_TOP) continue;
            if (segment(p.getX(), p.getZ(), a, b) > HeartMoves.SWEEP_REACH) continue;
            Vec3 eye = tip.add(0, 1.0, 0);
            HitResult h = level.clip(new ClipContext(eye, p.position().add(0, 0.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (h.getType() != HitResult.Type.MISS) continue;
            struck.add(p.getUUID());
            double ang = Math.atan2(tip.z - base.z, tip.x - base.x) + sweepDir * Math.PI / 2;
            p.hurt(damageSources().mobAttack(this), HeartMoves.SWEEP_HIT);
            p.push(Math.cos(ang) * 1.3, 0.45, Math.sin(ang) * 1.3);
            p.hurtMarked = true;
        }
    }

    private static double segment(double x, double z, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, l = dx * dx + dz * dz;
        double k = l < 1e-6 ? 0 : Mth.clamp(((x - a.x) * dx + (z - a.z) * dz) / l, 0, 1);
        return Math.hypot(x - (a.x + dx * k), z - (a.z + dz * k));
    }

    private boolean valid(Player p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    // ---- being hurt ---------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return false;
        if (!bloomOpen()) {
            if (source.getEntity() instanceof Player && tickCount % 4 == 0)
                level().playSound(null, blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.2f, 0.6f);
            return false;
        }
        return super.hurt(source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            InsideCues.tendrilDeath(level, position());
            HeartCues.thrash(level, position());
            HeartCues.shake(level, position(), 0.35f, 40);
            // the stump thrashes where it fell: whoever's right by it is thrown off
            for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(3, 2, 3), this::valid)) {
                Vec3 out = p.position().subtract(position()).multiply(1, 0, 1);
                out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
                p.push(out.x * 0.9, 0.4, out.z * 0.9);
                p.hurtMarked = true;
            }
            HeartFight.tendrilCut(this);
        }
    }

    @Override
    public void travel(Vec3 input) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {}

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 192 * 192;
    }

    @Override
    protected float getSoundVolume() {
        return 2f;
    }

    @Override
    public float getVoicePitch() {
        return 0.6f;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.WARDEN_HURT;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return SoundEvents.WARDEN_DEATH;
    }

    // ---- saving -------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Rib", rib());
        Vec3 b = base();
        t.putDouble("BaseX", b.x);
        t.putDouble("BaseY", b.y);
        t.putDouble("BaseZ", b.z);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(RIB, t.getInt("Rib"));
        // its root from the plan, not the save, so a tendril saved before its knot moved still hangs from it
        double[] root = com.jams.relicforge.core.archivist.inside.HeartPlan.tendrilRoot(entityData.get(RIB));
        entityData.set(BASE, new Vector3f((float) root[0], (float) root[1], (float) root[2]));
        setTip(position());
        setPersistenceRequired();
    }
}
