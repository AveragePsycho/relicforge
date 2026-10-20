package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.archivist.inside.HeartFight;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.HeartProgress;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Heart (H4 again): Form 1 hangs {@link #caged} in the root's cage over the chamber, hurt only by Font lances
 * ({@link #lance}); {@link #fall} drops it onto the iris as the Fallen (Form 2), a hulk that charges, slams and grabs;
 * {@link #lastStand} is Form 3 after a weak Recall. The fight around it is {@code archivist.inside.HeartFight}, which it
 * tells when it dies ({@code HeartFight.heartDied}).
 *
 * <p>Caged, it hangs where it's put, beating, and nothing a player does hurts it (a lance makes it flinch). Fallen, it
 * picks a move on whoever is nearest ({@link HeartMoves#pick}), each telegraphed by a wind-up: a CHARGE in a straight
 * line (into the wall, it's stunned with its eye open), a SLAM of both fists, a GRAB in its huge hand (mash sneak to break
 * free, or a friend hits its eye). Its eye is its weak point: shut, a hit counts a quarter. It sheds plate as it's hurt
 * and gets faster. In its last stand it roots itself on the pupil, can't be hurt by players, and bursts: a ring of the
 * Blight runs out to the wall, and only cover (a rib, a battery) keeps it off. Damage that bypasses invulnerability
 * (falling out of the world, as HeartFight's finale does it, or /kill) always gets through.
 */
public class TheHeart extends Monster {
    public static final int CAGED = 0, FALLEN = 1, LAST = 2;

    private static final EntityDataAccessor<Integer> FORM = SynchedEntityData.defineId(TheHeart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(TheHeart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHED = SynchedEntityData.defineId(TheHeart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FLINCH = SynchedEntityData.defineId(TheHeart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> EYE = SynchedEntityData.defineId(TheHeart.class, EntityDataSerializers.BOOLEAN);

    // ---- the server's side of it --------------------------------------------------------------------------------
    /** Where it hangs caged. */
    @Nullable
    private Vec3 home;
    /** Ticks into its move, and how long the move runs. */
    private int moveAge, moveLen;
    /** Ticks before it may pick another move / grab again. */
    private int rest, grabCooldown;
    /** Ticks it's been falling from its cage. */
    private int fallTicks;
    /** The way a charge runs. */
    private Vec3 chargeDir = Vec3.ZERO;
    /** Who a charge or a burst has already struck. */
    private final Set<UUID> struck = new HashSet<>();
    /** The seat in its hand, and presses toward breaking free of it. */
    @Nullable
    private GrabSeat seat;
    private int mash;
    /** A lance's hurt is applied as it comes, not as a hit on its shut eye. */
    private boolean raw;

    // ---- the client's, for its pose -----------------------------------------------------------------------------
    /** When its move, form and last flinch changed (its age). */
    private int moveAt, formAt, flinchAt = -1000;
    private float walked, walkedO, eye, eyeO, shedPose, shedPoseO, charge, chargeO, grab, grabO;

    public TheHeart(EntityType<? extends TheHeart> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        noCulling = true;
        // it walks and turns itself (see step); the stock controls would undo that each tick
        moveControl = new MoveControl(this) {
            @Override
            public void tick() {}
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 1200).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 10).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 96);
    }

    /** A new Heart caged at (x, y, z) with {@code health}. */
    public static TheHeart spawnCaged(ServerLevel level, double x, double y, double z, float health) {
        TheHeart h = HeartContent.HEART.get().create(level);
        if (h == null) return null;
        h.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        h.setHealth(h.getMaxHealth());
        // its middle where it hangs (as the previews hang it)
        h.home = new Vec3(x, y - HeartMoves.CAGED_H / 2, z);
        h.moveTo(h.home.x, h.home.y, h.home.z, 0, 0);
        h.setNoGravity(true);
        level.addFreshEntity(h);
        return h;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(FORM, CAGED);
        entityData.define(MOVE, HeartMoves.IDLE);
        entityData.define(SHED, 0);
        entityData.define(FLINCH, 0);
        entityData.define(EYE, false);
    }

    /** CAGED, FALLEN or LAST. */
    public int form() {
        return entityData.get(FORM);
    }

    public boolean caged() {
        return form() == CAGED;
    }

    /** What it's doing ({@link HeartMoves#IDLE}...). */
    public int move() {
        return entityData.get(MOVE);
    }

    /** Plates shed, 0..3. */
    public int shed() {
        return entityData.get(SHED);
    }

    /** Whether its eye is open (stunned, or holding someone): its weak point bared. */
    public boolean eyeOpen() {
        return entityData.get(EYE);
    }

    private void setForm(int f) {
        entityData.set(FORM, f);
        refreshDimensions();
    }

    private void setMove(int m, int len) {
        entityData.set(MOVE, m);
        moveAge = 0;
        moveLen = len;
        entityData.set(EYE, m == HeartMoves.STUN || m == HeartMoves.HOLD);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (FORM.equals(key)) {
            refreshDimensions();
            formAt = tickCount;
        } else if (MOVE.equals(key)) {
            moveAt = tickCount;
        } else if (FLINCH.equals(key)) {
            flinchAt = tickCount;
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return caged() ? EntityDimensions.scalable(HeartMoves.CAGED_W, HeartMoves.CAGED_H)
                : EntityDimensions.scalable(HeartMoves.FALLEN_W, HeartMoves.FALLEN_H);
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions d) {
        return d.height * 0.62f;
    }

    /** A Font lance fired from {@code from} strikes it for {@code damage} (the one thing that hurts it caged). */
    public void lance(float damage, Vec3 from) {
        entityData.set(FLINCH, entityData.get(FLINCH) + 1);
        if (!(level() instanceof ServerLevel level)) return;
        level.playSound(null, blockPosition(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 3f, 0.5f);
        int f = form();
        if (f != FALLEN || move() == HeartMoves.FALLING) return;
        // it reels, its eye forced open, and the lance's hurt goes straight in
        release(false);
        int left = move() == HeartMoves.STUN ? moveLen - moveAge : 0;
        setMove(HeartMoves.STUN, Math.max(left, HeartProgress.LANCE_STUN));
        if (damage > 0) {
            raw = true;
            invulnerableTime = 0;
            try {
                hurt(damageSources().magic(), damage);
            } finally {
                raw = false;
            }
        }
    }

    /** Out of its cage onto the iris: Form 2. */
    public void fall() {
        if (form() != CAGED) return;
        setForm(FALLEN);
        setNoGravity(false);
        fallTicks = 0;
        setMove(HeartMoves.FALLING, 0);
        // drop from where it hangs, its feet a little under its middle
        if (Inside.in(level())) setPos(Bands.HEART_X + 0.5, getY(), Bands.HEART_Z + 0.5);
        setDeltaMovement(0, -0.2, 0);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 4f, 0.6f);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GOLD_BLOCK.defaultBlockState()), getX(), getY() + 1.5, getZ(),
                    60, 1.5, 1.5, 1.5, 0.2);
        }
    }

    /** The Recall wasn't enough: Form 3. */
    public void lastStand() {
        if (form() == LAST) return;
        release(false);
        if (form() == CAGED) setNoGravity(false);
        setForm(LAST);
        entityData.set(SHED, 3);
        setMove(HeartMoves.IDLE, 0);
        rest = 60;
        if (Inside.in(level())) teleportTo(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
        setDeltaMovement(Vec3.ZERO);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 4f, 0.5f);
            level.playSound(null, blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 4f, 0.4f);
            level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 3, getZ(), 80, 1.5, 2, 1.5, 0.08);
        }
    }

    // ---- where things are ---------------------------------------------------------------------------------------

    /** Its grip in the world: where whoever it holds has their middle. */
    public Vec3 grip() {
        double a = Math.toRadians(yBodyRot), c = Math.cos(a), s = Math.sin(a);
        double gx = HeartMoves.GRIP_X, gz = HeartMoves.GRIP_Z;
        return new Vec3(getX() + gx * c - gz * s, getY() + HeartMoves.GRIP_Y, getZ() + gx * s + gz * c);
    }

    /** The way it faces, level. */
    Vec3 facing() {
        double a = Math.toRadians(yBodyRot);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    @Nullable
    GrabSeat heldSeat() {
        return seat;
    }

    @Nullable
    ServerPlayer held() {
        return seat != null && seat.isAlive() && seat.getFirstPassenger() instanceof ServerPlayer p ? p : null;
    }

    // ---- ticking ------------------------------------------------------------------------------------------------

    @Override
    protected BodyRotationControl createBodyControl() {
        // its body faces where it turns itself (no lag, no idle drift), on both sides
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = getYRot();
                yHeadRot = getYRot();
            }
        };
    }

    @Override
    public void tick() {
        if (form() != FALLEN) setNoGravity(true);
        super.tick();
        if (level().isClientSide) clientTick();
    }

    private void clientTick() {
        double a = Math.toRadians(yBodyRot), dx = getX() - xo, dz = getZ() - zo;
        float moved = Math.hypot(dx, dz) > 3 ? 0 : (float) (dx * -Math.sin(a) + dz * Math.cos(a));
        walkedO = walked;
        walked += moved;
        if (Math.abs(walked) > 1e4) {
            float k = (float) Math.rint(walked / 120f) * 120f;
            walked -= k;
            walkedO -= k;
        }
        eyeO = eye;
        eye += ((eyeOpen() || form() == LAST ? 1 : 0) - eye) * 0.2f;
        shedPoseO = shedPose;
        shedPose += (HeartMoves.shedPose(shed()) - shedPose) * 0.08f;
        int m = move(), since = tickCount - moveAt, sh = shed();
        float cWant = switch (m) {
            case HeartMoves.CHARGE_UP -> Math.min(1f, since / (float) HeartMoves.windup(HeartMoves.CHARGE_UP_T, sh));
            case HeartMoves.CHARGE -> 1f;
            case HeartMoves.STUN -> 0.3f;
            case HeartMoves.SLAM_UP, HeartMoves.SLAM -> 0.45f;
            default -> 0f;
        };
        chargeO = charge;
        charge += (cWant - charge) * 0.25f;
        float gWant = switch (m) {
            case HeartMoves.REACH -> Math.min(1f, since / (float) HeartMoves.windup(HeartMoves.REACH_T, sh));
            case HeartMoves.HOLD -> 1f;
            default -> 0f;
        };
        grabO = grab;
        grab += (gWant - grab) * (gWant > grab ? 0.4f : 0.15f);
        if (form() == CAGED && tickCount % HeartMoves.BEAT == 0 && level().random.nextInt(3) == 0)
            level().addParticle(ParticleTypes.SCULK_SOUL, getX(), getY() + getBbHeight() * 0.5, getZ(), 0, 0.02, 0);
    }

    // poses for the renderer
    public float walked(float p) { return walkedO + (walked - walkedO) * p; }
    public float eye(float p) { return eyeO + (eye - eyeO) * p; }
    public float shedPose(float p) { return shedPoseO + (shedPose - shedPoseO) * p; }
    public float charge(float p) { return chargeO + (charge - chargeO) * p; }
    public float grab(float p) { return grabO + (grab - grabO) * p; }
    /** Ticks (with the partial tick) since its move, its form, its last flinch changed, on the client. */
    public float sinceMove(float p) { return tickCount - moveAt + p; }
    public float sinceForm(float p) { return tickCount - formAt + p; }
    public float sinceFlinch(float p) { return tickCount - flinchAt + p; }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level) || isDeadOrDying()) return;
        if (grabCooldown > 0) grabCooldown--;
        moveAge++;
        switch (form()) {
            case CAGED -> caged(level);
            case FALLEN -> fallen(level);
            case LAST -> last(level);
            default -> {}
        }
    }

    private void caged(ServerLevel level) {
        if (home == null) home = position();
        setPos(home.x, home.y, home.z);
        setDeltaMovement(Vec3.ZERO);
        Player p = nearest(64, false);
        if (p != null) turnToward(p.position(), 2);
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4f, 0.5f);
    }

    private void fallen(ServerLevel level) {
        int m = move(), sh = shed();
        setSpeed(0);
        if (m == HeartMoves.FALLING) {
            fallTicks++;
            if (onGround() && fallTicks > 2) {
                land(level);
            } else if (fallTicks > 200) {
                if (Inside.in(level)) teleportTo(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
                land(level);
            }
            return;
        }
        if (tickCount % 20 == 0) keepIn();
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 2.5f, 0.6f);
        Player target = getTarget() instanceof Player t && valid(t) ? t : null;
        if (target == null || tickCount % 40 == 0) {
            target = nearest(96, true);
            setTarget(target);
        }
        switch (m) {
            case HeartMoves.IDLE -> {
                if (rest > 0) rest--;
                if (target == null) return;
                double d = horizontal(target.position());
                int next = rest > 0 ? -1 : HeartMoves.pick(d, random.nextDouble(), grabCooldown <= 0);
                if (next == HeartMoves.CHARGE_UP) {
                    setMove(next, HeartMoves.windup(HeartMoves.CHARGE_UP_T, sh));
                    level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 3f, 0.6f);
                } else if (next == HeartMoves.SLAM_UP) {
                    setMove(next, HeartMoves.windup(HeartMoves.SLAM_UP_T, sh));
                    level.playSound(null, blockPosition(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 3f, 0.5f);
                } else if (next == HeartMoves.REACH) {
                    setMove(next, HeartMoves.windup(HeartMoves.REACH_T, sh));
                    level.playSound(null, blockPosition(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2f, 0.5f);
                } else {
                    // walk at it
                    turnToward(target.position(), 7);
                    setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * HeartMoves.walk(sh)));
                }
            }
            case HeartMoves.CHARGE_UP -> {
                if (target != null) turnToward(target.position(), 6);
                if (moveAge % 6 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(blockPosition().below())),
                        getX(), getY() + 0.1, getZ(), 12, 1.2, 0.1, 1.2, 0.1);
                if (moveAge >= moveLen) {
                    chargeDir = facing();
                    struck.clear();
                    setMove(HeartMoves.CHARGE, HeartMoves.CHARGE_T);
                    level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4f, 0.8f);
                }
            }
            case HeartMoves.CHARGE -> charging(level, sh);
            case HeartMoves.STUN -> {
                setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5));
                if (moveAge % 10 == 0) level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 4.2, getZ(), 4, 0.6, 0.3, 0.6, 0.02);
                if (moveAge >= moveLen) {
                    setMove(HeartMoves.IDLE, 0);
                    rest = HeartMoves.rest(sh) / 2;
                }
            }
            case HeartMoves.RECOVER, HeartMoves.SLAM -> {
                if (moveAge >= moveLen) {
                    setMove(HeartMoves.IDLE, 0);
                    rest = HeartMoves.rest(sh);
                }
            }
            case HeartMoves.SLAM_UP -> {
                if (target != null && moveAge < moveLen - 6) turnToward(target.position(), 5);
                if (moveAge >= moveLen) slam(level);
            }
            case HeartMoves.REACH -> {
                if (target != null && moveAge < moveLen - 4) turnToward(target.position(), 8);
                if (moveAge >= moveLen) seize(level);
            }
            case HeartMoves.HOLD -> holding(level, sh);
            default -> setMove(HeartMoves.IDLE, 0);
        }
    }

    private void land(ServerLevel level) {
        setMove(HeartMoves.IDLE, 0);
        rest = 50;
        level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4f, 0.5f);
        level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4f, 0.5f);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 0.5, getZ(), 1, 0, 0, 0, 0);
        shockwave(level, position(), HeartMoves.LAND_R, HeartMoves.LAND_HIT, 1.6);
    }

    /** A ring of shock on the floor round {@code at}: everyone in {@code r} knocked away, hurt less with distance. */
    private void shockwave(ServerLevel level, Vec3 at, double r, float hurt, double knock) {
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI * 2 / 24;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GOLD_BLOCK.defaultBlockState()),
                    at.x + Math.cos(a) * r * 0.5, at.y + 0.2, at.z + Math.sin(a) * r * 0.5, 4, 0.5, 0.1, 0.5, 0.15);
        }
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(r, 4, r), this::valid)) {
            Vec3 d = p.position().subtract(at).multiply(1, 0, 1);
            double dist = d.length();
            if (dist > r) continue;
            Vec3 away = dist < 1e-3 ? facing() : d.scale(1 / dist);
            p.hurt(damageSources().mobAttack(this), (float) (hurt * (1 - 0.5 * dist / r)));
            p.push(away.x * knock, 0.5, away.z * knock);
            p.hurtMarked = true;
        }
    }

    private void charging(ServerLevel level, int sh) {
        double v = HeartMoves.chargeSpeed(sh);
        setDeltaMovement(chargeDir.x * v, getDeltaMovement().y, chargeDir.z * v);
        float yaw = (float) Math.toDegrees(Math.atan2(-chargeDir.x, chargeDir.z));
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        if (moveAge % 3 == 0) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(blockPosition().below())),
                    getX(), getY() + 0.1, getZ(), 10, 1.0, 0.1, 1.0, 0.1);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2f, 0.6f);
        }
        for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(0.6), this::valid)) {
            if (!struck.add(p.getUUID())) continue;
            Vec3 side = p.position().subtract(position()).multiply(1, 0, 1);
            double across = side.x * chargeDir.z - side.z * chargeDir.x;
            Vec3 perp = new Vec3(chargeDir.z, 0, -chargeDir.x).scale(across >= 0 ? 1 : -1);
            p.hurt(damageSources().mobAttack(this), HeartMoves.CHARGE_HIT);
            p.push(chargeDir.x * 1.4 + perp.x * 0.9, 0.55, chargeDir.z * 1.4 + perp.z * 0.9);
            p.hurtMarked = true;
            level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 2f, 0.6f);
        }
        boolean wall = moveAge > 2 && (horizontalCollision
                || Inside.in(level) && HeartMoves.atWall(getX(), getZ(), chargeDir.x, chargeDir.z, getBbWidth() * 0.5 + 0.3));
        if (wall) {
            // into the wall: it reels, stunned, its eye open
            setDeltaMovement(-chargeDir.x * 0.3, 0.2, -chargeDir.z * 0.3);
            setMove(HeartMoves.STUN, HeartMoves.STUN_T);
            level.playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 4f, 0.4f);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 4f, 0.5f);
            Vec3 f = position().add(chargeDir.scale(getBbWidth() * 0.5 + 0.5));
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GOLD_BLOCK.defaultBlockState()), f.x, f.y + 2.5, f.z, 50, 0.6, 1.5, 0.6, 0.2);
            level.sendParticles(ParticleTypes.EXPLOSION, f.x, f.y + 2.5, f.z, 2, 0.5, 0.5, 0.5, 0);
        } else if (moveAge >= moveLen) {
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
        }
    }

    private void slam(ServerLevel level) {
        Vec3 at = position().add(facing().scale(HeartMoves.SLAM_AHEAD));
        setMove(HeartMoves.SLAM, HeartMoves.SLAM_T);
        level.playSound(null, BlockPos.containing(at), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, 0.6f);
        level.playSound(null, BlockPos.containing(at), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 3f, 0.4f);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 3, 1, 0.1, 1, 0);
        for (int k = 0; k < 20; k++) {
            double a = k * Math.PI * 2 / 20;
            for (double r = 2; r <= HeartMoves.SLAM_R; r += 2)
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(BlockPos.containing(at).below())),
                        at.x + Math.cos(a) * r, at.y + 0.2, at.z + Math.sin(a) * r, 2, 0.2, 0.1, 0.2, 0.1);
        }
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(HeartMoves.SLAM_R, 3, HeartMoves.SLAM_R), this::valid)) {
            Vec3 d = p.position().subtract(at).multiply(1, 0, 1);
            float hurt = HeartMoves.slamHurt(d.length());
            if (hurt <= 0 || p.getY() > at.y + 2.5) continue;
            Vec3 away = d.lengthSqr() < 1e-4 ? facing() : d.normalize();
            p.hurt(damageSources().mobAttack(this), hurt);
            p.push(away.x * 0.9, 0.7, away.z * 0.9);
            p.hurtMarked = true;
        }
    }

    private void seize(ServerLevel level) {
        Vec3 g = grip();
        ServerPlayer caught = null;
        double best = HeartMoves.SEIZE * HeartMoves.SEIZE;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(g, g).inflate(HeartMoves.SEIZE + 1), this::valid)) {
            double d = p.position().add(0, 0.9, 0).distanceToSqr(g);
            if (p instanceof ServerPlayer sp && !p.isPassenger() && d <= best) {
                best = d;
                caught = sp;
            }
        }
        if (caught == null) {
            grabCooldown = HeartMoves.GRAB_COOLDOWN / 2;
            setMove(HeartMoves.RECOVER, HeartMoves.windup(HeartMoves.RECOVER_T, shed()));
            return;
        }
        GrabSeat s = HeartContent.GRAB_SEAT.get().create(level);
        if (s == null) {
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
            return;
        }
        s.on(this);
        level.addFreshEntity(s);
        seat = s;
        if (!caught.startRiding(s, true)) {
            seat = null;
            s.discard();
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
            return;
        }
        mash = 0;
        setMove(HeartMoves.HOLD, HeartMoves.HOLD_T);
        level.playSound(null, blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3f, 0.8f);
        caught.displayClientMessage(Component.translatable("message.relicforge.inside.heart_grabbed"), true);
    }

    private void holding(ServerLevel level, int sh) {
        ServerPlayer p = held();
        if (p == null || !p.isAlive() || p.isCreative() || p.isSpectator()) {
            release(false);
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
            return;
        }
        if (moveAge % HeartMoves.SQUEEZE_EVERY == 0) {
            p.hurt(damageSources().mobAttack(this), HeartMoves.SQUEEZE);
            level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.5f, 0.7f);
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, p.getX(), p.getY() + 1, p.getZ(), 3, 0.3, 0.3, 0.3, 0.1);
        }
        if (moveAge % 20 == 10)
            p.displayClientMessage(Component.translatable("message.relicforge.inside.heart_mash", Math.max(0, HeartMoves.MASH - mash)), true);
        if (moveAge >= moveLen) {
            // it hurls them away
            release(true);
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
        }
    }

    /** A press toward breaking free from whoever it holds ({@code by}): a fresh sneak, or a hit of theirs. */
    void mashed(ServerPlayer by, int presses) {
        if (move() != HeartMoves.HOLD || held() != by) return;
        mash += presses;
        level().playSound(null, by.blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 1f, 0.6f + 0.08f * mash);
        if (mash >= HeartMoves.MASH) {
            release(false);
            by.displayClientMessage(Component.translatable("message.relicforge.inside.heart_broke_free"), true);
            setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T + 10);
        }
    }

    /** Lets whoever it holds go: out in front of it, or (thrown) hurled away and hurt. */
    void release(boolean thrown) {
        GrabSeat s = seat;
        seat = null;
        if (s == null) return;
        ServerPlayer p = s.getFirstPassenger() instanceof ServerPlayer sp ? sp : null;
        s.releasing = true;
        s.ejectPassengers();
        s.discard();
        grabCooldown = HeartMoves.GRAB_COOLDOWN;
        if (p == null) return;
        Vec3 f = facing();
        Vec3 g = grip();
        // set down under its hand, in front of it
        p.teleportTo(g.x, getY() + 0.1, g.z);
        if (thrown) {
            p.hurt(damageSources().mobAttack(this), HeartMoves.THROW);
            p.push(f.x * 1.8, 0.7, f.z * 1.8);
        } else {
            p.push(f.x * 0.6, 0.35, f.z * 0.6);
        }
        p.hurtMarked = true;
    }

    private void last(ServerLevel level) {
        if (Inside.in(level)) setPos(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
        setDeltaMovement(Vec3.ZERO);
        Player near = nearest(96, true);
        if (near != null) turnToward(near.position(), 3);
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4f, 0.45f);
        switch (move()) {
            case HeartMoves.BURST_UP -> {
                if (moveAge % 4 == 0) level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 3.5, getZ(), 6, 1.2, 1.2, 1.2, 0.05);
                if (moveAge >= moveLen) {
                    struck.clear();
                    setMove(HeartMoves.BURST, HeartMoves.burstT());
                    level.playSound(null, blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 5f, 0.6f);
                }
            }
            case HeartMoves.BURST -> burst(level);
            default -> {
                if (rest > 0) rest--;
                else {
                    setMove(HeartMoves.BURST_UP, HeartMoves.BURST_UP_T);
                    level.playSound(null, blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 5f, 0.5f);
                }
            }
        }
    }

    /** The last stand's burst: its ring runs out across the hall; whoever it passes in the open is hurt and thrown. */
    private void burst(ServerLevel level) {
        double was = HeartMoves.burstR(moveAge - 1), now = HeartMoves.burstR(moveAge);
        Vec3 c = position().add(0, 2.5, 0);
        if (moveAge % 2 == 0) {
            int n = Math.min(96, (int) (now * Math.PI * 2 / 3) + 6);
            for (int k = 0; k < n; k++) {
                double a = (k + 0.5 * (moveAge & 2)) * Math.PI * 2 / n;
                double x = getX() + Math.cos(a) * now, z = getZ() + Math.sin(a) * now;
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, RingPlan.FLOOR + 1.3, z, 1, 0.1, 0.3, 0.1, 0.01);
                if ((k & 1) == 0) level.sendParticles(ParticleTypes.SCULK_SOUL, x, RingPlan.FLOOR + 2.6, z, 1, 0.1, 0.4, 0.1, 0.01);
            }
        }
        double reach = now + 2;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(c, c).inflate(reach, 40, reach), this::valid)) {
            double d = horizontal(p.position());
            if (!HeartMoves.burstPasses(was, now, d) || struck.contains(p.getUUID())) continue;
            struck.add(p.getUUID());
            if (hidden(level, c, p)) continue;
            Vec3 away = p.position().subtract(position()).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-4 ? facing() : away.normalize();
            p.hurt(damageSources().mobAttack(this), HeartMoves.BURST_HIT);
            p.push(away.x * 1.0, 0.4, away.z * 1.0);
            p.hurtMarked = true;
        }
        if (moveAge >= moveLen) {
            setMove(HeartMoves.IDLE, 0);
            rest = HeartMoves.BURST_REST_T;
        }
    }

    /** Whether something solid stands between {@code from} and both {@code p}'s eyes and middle. */
    private boolean hidden(ServerLevel level, Vec3 from, Player p) {
        Vec3[] to = {p.getEyePosition(), p.position().add(0, 0.6, 0)};
        for (Vec3 t : to) {
            HitResult r = level.clip(new ClipContext(from, t, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (r.getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    /** Never out of its chamber: back near the middle if it's somehow got out. */
    private void keepIn() {
        if (!Inside.in(level())) return;
        boolean out = HeartPlan.reach(getX(), getZ()) > Bands.HEART_R - 1 || getY() < RingPlan.FLOOR - 1 || getY() > RingPlan.FLOOR + 20;
        if (!out) return;
        release(false);
        teleportTo(Bands.HEART_X + 0.5 + random.nextGaussian() * 3, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5 + random.nextGaussian() * 3);
        setDeltaMovement(Vec3.ZERO);
        setMove(HeartMoves.IDLE, 0);
        rest = 30;
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    private double horizontal(Vec3 at) {
        return Math.hypot(at.x - getX(), at.z - getZ());
    }

    private void turnToward(Vec3 at, float maxDeg) {
        double dx = at.x - getX(), dz = at.z - getZ();
        if (dx * dx + dz * dz < 1e-4) return;
        float want = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float yaw = getYRot() + Mth.clamp(Mth.wrapDegrees(want - getYRot()), -maxDeg, maxDeg);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    /** Someone it can go after: a living player in survival or adventure, in its chamber, not in its hand already. */
    private boolean valid(Player p) {
        if (!p.isAlive() || p.isCreative() || p.isSpectator()) return false;
        if (seat != null && p.getVehicle() == seat) return false;
        return !Inside.in(level()) || HeartPlan.reach(p.getX(), p.getZ()) <= Bands.HEART_R + 1;
    }

    @Nullable
    private Player nearest(double r, boolean ground) {
        Player best = null;
        double bd = Double.MAX_VALUE;
        List<Player> ps = level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(r, ground ? 24 : r, r), this::valid);
        for (Player p : ps) {
            double d = distanceToSqr(p);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** Whether a hit comes from in front of it (on its eye). */
    private boolean fromFront(DamageSource source) {
        Vec3 at = source.getSourcePosition();
        if (at == null && source.getEntity() != null) at = source.getEntity().position();
        if (at == null) return false;
        Vec3 d = at.subtract(position()).multiply(1, 0, 1);
        if (d.lengthSqr() < 1e-4) return true;
        return d.normalize().dot(facing()) > 0.25;
    }

    // ---- being hurt ---------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return false;
        if (form() != FALLEN || move() == HeartMoves.FALLING) {
            clank(source);
            return false;
        }
        if (!raw) {
            boolean front = fromFront(source);
            ServerPlayer p = held();
            if (p != null && source.getEntity() == p) {
                mashed(p, 2);
            } else if (p != null && source.getEntity() instanceof Player && front) {
                // a friend strikes its eye: it lets go, reeling
                release(false);
                setMove(HeartMoves.STUN, HeartMoves.STUN_T / 2);
                level().playSound(null, blockPosition(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 3f, 0.7f);
            }
            amount = HeartMoves.taken(amount, eyeOpen(), front);
        }
        // while the fight runs, its health is HeartFight's to take past a quarter (the Recall): players can't finish it
        if (Inside.in(level()) && level().getServer() != null && HeartFight.form(level().getServer()) == HeartProgress.FALLEN)
            amount = Math.min(amount, getHealth() - 1);
        if (amount <= 0) {
            clank(source);
            return false;
        }
        boolean hit = super.hurt(source, amount);
        if (hit) shedCheck();
        return hit;
    }

    /** A hit that can't hurt it: a dull clang, so it reads as armoured rather than missed. */
    private void clank(DamageSource source) {
        if (source.getEntity() instanceof Player && level() instanceof ServerLevel level && tickCount % 4 == 0)
            level.playSound(null, blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    private void shedCheck() {
        int now = HeartMoves.shed(getHealth() / getMaxHealth());
        if (now <= shed() || !(level() instanceof ServerLevel level)) return;
        entityData.set(SHED, now);
        level.playSound(null, blockPosition(), SoundEvents.ANVIL_BREAK, SoundSource.HOSTILE, 3f, 0.5f);
        level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 3f, 0.7f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GOLD_BLOCK.defaultBlockState()), getX(), getY() + 3.5, getZ(),
                80, 1.2, 1.2, 1.2, 0.3);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RAW_GOLD_BLOCK.defaultBlockState()), getX(), getY() + 3, getZ(),
                40, 1.2, 1.5, 1.2, 0.25);
    }

    @Override
    public void die(DamageSource source) {
        release(false);
        super.die(source);
        if (!level().isClientSide) HeartFight.heartDied(this);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) release(false);
        super.remove(reason);
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    public void travel(Vec3 input) {
        if (form() == FALLEN) super.travel(input);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void knockback(double strength, double x, double z) {}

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
        return 3f;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 160;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return form() == CAGED ? null : SoundEvents.WARDEN_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.WARDEN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.WARDEN_DEATH;
    }

    // ---- saving -------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Form", form());
        t.putInt("Shed", shed());
        t.putBoolean("Falling", move() == HeartMoves.FALLING);
        if (home != null) {
            t.putDouble("HomeX", home.x);
            t.putDouble("HomeY", home.y);
            t.putDouble("HomeZ", home.z);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        setForm(Mth.clamp(t.getInt("Form"), CAGED, LAST));
        entityData.set(SHED, Mth.clamp(t.getInt("Shed"), 0, 3));
        setMove(t.getBoolean("Falling") ? HeartMoves.FALLING : HeartMoves.IDLE, 0);
        if (t.contains("HomeX")) home = new Vec3(t.getDouble("HomeX"), t.getDouble("HomeY"), t.getDouble("HomeZ"));
        setPersistenceRequired();
    }
}
