package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.HeartFight;
import com.jams.relicforge.archivist.inside.HeartRoom;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.inside.InsideState;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartPlan;
import com.jams.relicforge.core.archivist.inside.HeartProgress;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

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
 * line (into the wall, it's stunned with its eye open), a SLAM of both fists, a GRAB in its huge hand (mash the struggle key to break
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
    /** Its hand's hold, on the shared struggle (core.struggle). */
    static final String STRUGGLE = "heart";
    /** A lance's hurt is applied as it comes, not as a hit on its shut eye. */
    private boolean raw;
    /** Region 7: cooldowns on its further moves; how long its target has stood on a ledge; the leap's rib, from and to. */
    private int throwCooldown = 80, leapCooldown = 120, lashCooldown, ledgeTicks, leapRib = -1;
    private Vec3 leapFrom = Vec3.ZERO, leapTo = Vec3.ZERO, throwAt = Vec3.ZERO;
    /** Stunned down in the open pit (hits count more). */
    private boolean pitStun;
    /** Caged: ticks to its next stare, its spot on the floor, who it's after, when it last struck each. */
    private int stareRest = HeartMoves.STARE_REST / 2;
    private double stareX, stareZ;
    @Nullable
    private UUID stareTarget;
    private final java.util.Map<UUID, Integer> stareHit = new java.util.HashMap<>();

    // ---- the client's, for its pose -----------------------------------------------------------------------------
    /** When its move, form and last flinch changed (its age). */
    private int moveAt, formAt, flinchAt = -1000;
    private float walked, walkedO, eye, eyeO, shedPose, shedPoseO, charge, chargeO, grab, grabO;

    public TheHeart(EntityType<? extends TheHeart> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        noCulling = true;
        // the pit's steps and the iris's seams are a block: it walks up them (a risen plate it smashes, see walking)
        setMaxUpStep(1.1f);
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
        pitStun = false;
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
        level.playSound(null, blockPosition(), ArchivistSounds.RECOIL, SoundSource.HOSTILE, 3f, 0.5f);
        int f = form(), m = move();
        if (f != FALLEN || m == HeartMoves.FALLING) return;
        // it reels, its eye forced open, and the lance's hurt goes straight in (in mid-leap it only takes the hurt)
        if (m != HeartMoves.LEAP && m != HeartMoves.DROP) {
            release(false);
            int left = m == HeartMoves.STUN ? moveLen - moveAge : 0;
            boolean pit = pitStun;
            setMove(HeartMoves.STUN, Math.max(left, HeartProgress.LANCE_STUN));
            pitStun = pit;
        }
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
        // drop from where it hangs, slowly, through the pupil's light (a set piece, P5A)
        if (Inside.in(level())) setPos(Bands.HEART_X + 0.5, getY(), Bands.HEART_Z + 0.5);
        setNoGravity(true);
        setDeltaMovement(0, -HeartMoves.FALL_SPEED, 0);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), ArchivistSounds.BELLOW, SoundSource.HOSTILE, 4f, 0.6f);
            InsideCues.heartShed(level, position().add(0, 1.5, 0), false);
            HeartCues.rootTear(level, position().add(0, getBbHeight() + 1, 0));
            HeartCues.shake(level, position(), 0.6f, 90);
        }
    }

    /** The Recall wasn't enough: Form 3, put straight on the pupil (as when it's put back after a reload). */
    public void lastStand() {
        lastStand(false);
    }

    /** Form 3; {@code drag}: dragged across the floor to the pupil first (the set piece, P5A), else put there at once. */
    public void lastStand(boolean drag) {
        if (form() == LAST) return;
        release(false);
        setForm(LAST);
        entityData.set(SHED, 3);
        setDeltaMovement(Vec3.ZERO);
        boolean far = Inside.in(level()) && HeartPlan.reach(getX(), getZ()) > 1.5;
        if (drag && far) {
            setMove(HeartMoves.DRAG, 400);
            if (level() instanceof ServerLevel level) level.playSound(null, blockPosition(), ArchivistSounds.BELLOW, SoundSource.HOSTILE, 4f, 0.4f);
            return;
        }
        if (Inside.in(level())) teleportTo(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
        rooted();
    }

    /** On the pupil for its last stand: the root bursts out of its back. */
    private void rooted() {
        setMove(HeartMoves.IDLE, 0);
        rest = 60;
        setDeltaMovement(Vec3.ZERO);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 4f, 0.5f);
            level.playSound(null, blockPosition(), ArchivistSounds.BELLOW, SoundSource.HOSTILE, 4f, 0.4f);
            InsideCues.heartRouse(level, position().add(0, 3, 0));
            HeartCues.rootTear(level, position().add(0, 4, 0));
            HeartCues.shake(level, position(), 0.7f, 90);
        }
    }

    /** A ram strikes it (P2A): it reels, its eye forced open, and takes a share of its health. */
    public void rammed(Vec3 away) {
        if (!(level() instanceof ServerLevel level) || form() != FALLEN) return;
        int m = move();
        if (m == HeartMoves.FALLING || m == HeartMoves.LEAP || m == HeartMoves.LEDGE || m == HeartMoves.DROP) return;
        release(false);
        setMove(HeartMoves.STUN, HeartMoves.RAM_STUN);
        setDeltaMovement(away.x * 0.6, 0.25, away.z * 0.6);
        level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 4f, 0.5f);
        HeartCues.shake(level, position(), 0.35f, 30);
        raw = true;
        invulnerableTime = 0;
        try {
            hurt(damageSources().magic(), getMaxHealth() * HeartMoves.RAM_HURT);
        } finally {
            raw = false;
        }
    }

    /** Where its eye is in the world (its weak point, and where its stare starts). */
    public Vec3 eyeAt() {
        Vec3 f = facing();
        return switch (form()) {
            case CAGED -> position().add(0, getBbHeight() * 0.5, 0).add(f.scale(1.3));
            case LAST -> position().add(0, 3.1, 0).add(f.scale(1.0));
            default -> position().add(0, 3.5, 0).add(f.scale(1.3));
        };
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
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.inside.InsideVfx.heartBeat(level(),
                    getX(), getY() + getBbHeight() * 0.5, getZ()));
        if (Inside.in(level()) && isAlive()) {
            Vec3 eyeAt = eyeOpen() || form() == LAST ? eyeAt() : null;
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.archivist.inside.HeartVfx.ambient(level(), tickCount, caged(), eyeAt));
        }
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
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), ArchivistSounds.HEARTBEAT, SoundSource.HOSTILE, 4f, 0.5f);
        Player watched = stareTarget == null ? null : level.getPlayerByUUID(stareTarget);
        if (watched != null && !valid(watched)) watched = null;
        Player p = watched != null ? watched : nearest(64, false);
        if (p != null) turnToward(p.position(), move() == HeartMoves.STARE ? 6 : 2);
        stare(level, watched);
    }

    /** Caged, its stare (P3A): its eye fixes on someone, then a beam of the Blight sweeps the floor after them. */
    private void stare(ServerLevel level, @Nullable Player watched) {
        boolean free = Inside.in(level) && level.getServer() != null && HeartFight.form(level.getServer()) == HeartProgress.ROOT
                && HeartFight.cageWhole(level.getServer());
        switch (move()) {
            case HeartMoves.STARE_UP -> {
                if (watched == null || !free) {
                    endStare();
                    return;
                }
                if (moveAge % 3 == 0) HeartCues.stareUp(level, eyeAt(), Math.min(1f, moveAge / (float) moveLen));
                if (moveAge >= moveLen) {
                    double[] st = HeartMoves.stareStart(getX(), getZ(), watched.getX(), watched.getZ());
                    stareX = st[0];
                    stareZ = st[1];
                    setMove(HeartMoves.STARE, HeartMoves.STARE_T);
                    level.playSound(null, blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 3f, 0.5f);
                }
            }
            case HeartMoves.STARE -> {
                if (!free) {
                    endStare();
                    return;
                }
                if (watched != null) {
                    double[] st = HeartMoves.stareStep(stareX, stareZ, watched.getX(), watched.getZ());
                    stareX = st[0];
                    stareZ = st[1];
                }
                double top = HeartRoom.floorTop(InsideState.of(level.getServer()).heart().arena, stareX, stareZ);
                Vec3 eye = eyeAt(), spot = new Vec3(stareX, top, stareZ);
                if (moveAge % 2 == 0) HeartCues.stareBeam(level, eye, spot);
                if (moveAge % 8 == 0) level.playSound(null, BlockPos.containing(spot), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.2f, 0.5f);
                for (Player q : level.getEntitiesOfClass(Player.class, new AABB(spot, spot).inflate(HeartMoves.STARE_R + 1, 3, HeartMoves.STARE_R + 1), this::valid)) {
                    if (Math.hypot(q.getX() - spot.x, q.getZ() - spot.z) > HeartMoves.STARE_R || Math.abs(q.getY() - spot.y) > 2.5) continue;
                    Integer last = stareHit.get(q.getUUID());
                    if (last != null && tickCount - last < HeartMoves.STARE_HIT_EVERY) continue;
                    if (hidden(level, eye, q)) continue;
                    stareHit.put(q.getUUID(), tickCount);
                    q.hurt(damageSources().indirectMagic(this, this), HeartMoves.STARE_HIT);
                }
                if (moveAge >= moveLen) endStare();
            }
            default -> {
                if (!free || --stareRest > 0) return;
                Player p = nearest(72, false);
                if (p == null) {
                    stareRest = 40;
                    return;
                }
                stareTarget = p.getUUID();
                setMove(HeartMoves.STARE_UP, HeartMoves.STARE_UP_T);
                level.playSound(null, blockPosition(), ArchivistSounds.INHALE, SoundSource.HOSTILE, 3f, 0.6f);
            }
        }
    }

    private void endStare() {
        setMove(HeartMoves.IDLE, 0);
        stareTarget = null;
        stareHit.clear();
        stareRest = HeartMoves.STARE_REST + random.nextInt(HeartMoves.STARE_SPREAD);
    }

    private void fallen(ServerLevel level) {
        int m = move(), sh = shed();
        setSpeed(0);
        if (throwCooldown > 0) throwCooldown--;
        if (leapCooldown > 0) leapCooldown--;
        if (lashCooldown > 0) lashCooldown--;
        if (m == HeartMoves.FALLING) {
            fallTicks++;
            setNoGravity(true);
            setDeltaMovement(0, -HeartMoves.FALL_SPEED, 0);
            if (fallTicks % 3 == 0) InsideCues.heartDust(level, position().add(0, getBbHeight(), 0), level.getBlockState(blockPosition().above(8)), 1.0);
            if (onGround() && fallTicks > 2) {
                land(level);
            } else if (fallTicks > 200) {
                if (Inside.in(level)) teleportTo(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
                land(level);
            }
            return;
        }
        if (m == HeartMoves.LEAP || m == HeartMoves.DROP) {
            leaping(level, m);
            return;
        }
        if (tickCount % 20 == 0) keepIn();
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), ArchivistSounds.HEARTBEAT, SoundSource.HOSTILE, 2.5f, 0.6f);
        Player target = getTarget() instanceof Player t && valid(t) ? t : null;
        if (target == null || tickCount % 40 == 0) {
            target = nearest(96, true);
            setTarget(target);
        }
        int ledgeRib = target == null ? -1 : ledgeOf(target);
        ledgeTicks = ledgeRib >= 0 ? ledgeTicks + 1 : 0;
        switch (m) {
            case HeartMoves.IDLE -> {
                if (rest > 0) rest--;
                if (target == null) return;
                double d = horizontal(target.position());
                HeartMoves.Sight sight = new HeartMoves.Sight(d, ledgeRib >= 0, ledgeTicks, crowd(), grabCooldown <= 0, throwCooldown <= 0,
                        leapCooldown <= 0, lashCooldown <= 0);
                int next = rest > 0 ? -1 : HeartMoves.pick(sight, random.nextDouble());
                switch (next) {
                    case HeartMoves.CHARGE_UP -> {
                        setMove(next, HeartMoves.windup(HeartMoves.CHARGE_UP_T, sh));
                        level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 3f, 0.6f);
                    }
                    case HeartMoves.SLAM_UP -> {
                        setMove(next, HeartMoves.windup(HeartMoves.SLAM_UP_T, sh));
                        level.playSound(null, blockPosition(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 3f, 0.5f);
                    }
                    case HeartMoves.REACH -> {
                        setMove(next, HeartMoves.windup(HeartMoves.REACH_T, sh));
                        level.playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 2f, 0.5f);
                    }
                    case HeartMoves.THROW_UP -> {
                        setMove(next, HeartMoves.windup(HeartMoves.THROW_UP_T, sh));
                        Vec3 v = target.getDeltaMovement();
                        throwAt = new Vec3(target.getX() + v.x * HeartMoves.SLAB_FLIGHT * 0.5, target.getY(), target.getZ() + v.z * HeartMoves.SLAB_FLIGHT * 0.5);
                        Vec3 front = position().add(facing().scale(getBbWidth() * 0.5 + 1.5));
                        HeartRoom.rip(level, front.x, front.z);
                        level.playSound(null, blockPosition(), SoundEvents.ANVIL_BREAK, SoundSource.HOSTILE, 3f, 0.4f);
                        level.playSound(null, blockPosition(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 3f, 0.7f);
                    }
                    case HeartMoves.LEAP_UP -> {
                        leapRib = ledgeRib;
                        double[] to = HeartMoves.ledgeLanding(leapRib);
                        leapTo = new Vec3(to[0], to[1], to[2]);
                        setMove(next, HeartMoves.windup(HeartMoves.LEAP_UP_T, sh));
                        level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 3f, 0.8f);
                    }
                    case HeartMoves.LASH_UP -> {
                        setMove(next, HeartMoves.windup(HeartMoves.LASH_UP_T, sh));
                        level.playSound(null, blockPosition(), ArchivistSounds.QUILL, SoundSource.HOSTILE, 4f, 0.5f);
                    }
                    default -> walking(level, target, sh);
                }
            }
            case HeartMoves.CHARGE_UP -> {
                if (target != null) turnToward(target.position(), 6);
                if (moveAge % 6 == 0) InsideCues.heartDust(level, position().add(0, 0.1, 0), level.getBlockState(blockPosition().below()), 1.2);
                if (moveAge % 4 == 0) HeartCues.chargeLine(level, position().add(0, 0.05, 0), chargeEnd(), Math.min(1f, moveAge / (float) Math.max(1, moveLen)));
                if (moveAge >= moveLen) {
                    chargeDir = facing();
                    struck.clear();
                    setMove(HeartMoves.CHARGE, HeartMoves.CHARGE_T);
                    level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 4f, 0.8f);
                }
            }
            case HeartMoves.CHARGE -> charging(level, sh);
            case HeartMoves.STUN -> {
                setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5));
                if (moveAge % 10 == 0) InsideCues.heartStun(level, position().add(0, 4.2, 0));
                if (moveAge >= moveLen) {
                    setMove(HeartMoves.IDLE, 0);
                    rest = HeartMoves.rest(sh) / 2;
                }
            }
            case HeartMoves.RECOVER, HeartMoves.SLAM, HeartMoves.HURL, HeartMoves.LASH -> {
                if (moveAge >= moveLen) {
                    setMove(HeartMoves.IDLE, 0);
                    rest = HeartMoves.rest(sh);
                }
            }
            case HeartMoves.SLAM_UP -> {
                if (target != null && moveAge < moveLen - 6) turnToward(target.position(), 5);
                if (moveAge % 4 == 0) HeartCues.slamTell(level, slamPoint(), HeartMoves.SLAM_R, Math.min(1f, moveAge / (float) Math.max(1, moveLen)));
                if (moveAge >= moveLen) slam(level);
            }
            case HeartMoves.REACH -> {
                if (target != null && moveAge < moveLen - 4) turnToward(target.position(), 8);
                if (moveAge >= moveLen) seize(level);
            }
            case HeartMoves.HOLD -> holding(level, sh);
            case HeartMoves.THROW_UP -> {
                if (target != null) turnToward(target.position(), 6);
                if (moveAge % 4 == 0) HeartCues.throwTell(level, throwAt, HeartMoves.SLAB_R, Math.min(1f, moveAge / (float) Math.max(1, moveLen)));
                if (moveAge >= moveLen) {
                    Vec3 from = position().add(0, 5.2, 0).add(facing().scale(0.8));
                    HeartSlab.launch(level, this, from, throwAt);
                    throwCooldown = HeartMoves.THROW_COOLDOWN;
                    setMove(HeartMoves.HURL, HeartMoves.THROW_T);
                    level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ATTACK, SoundSource.HOSTILE, 3f, 0.5f);
                }
            }
            case HeartMoves.LEAP_UP -> {
                turnToward(leapTo, 8);
                if (moveAge % 4 == 0) HeartCues.leapTell(level, leapTo.add(0, 0.05, 0), Math.min(1f, moveAge / (float) Math.max(1, moveLen)));
                if (moveAge % 5 == 0) InsideCues.heartDust(level, position().add(0, 0.1, 0), level.getBlockState(blockPosition().below()), 1.4);
                if (moveAge >= moveLen) {
                    release(false);
                    leapFrom = position();
                    noPhysics = true;
                    setNoGravity(true);
                    setMove(HeartMoves.LEAP, HeartMoves.LEAP_T);
                    level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 4f, 0.9f);
                }
            }
            case HeartMoves.LEDGE -> {
                Vec3 mid = new Vec3(Bands.HEART_X + 0.5, getY(), Bands.HEART_Z + 0.5);
                turnToward(mid, 6);
                if (moveAge >= moveLen) {
                    double[] to = HeartMoves.ledgeDrop(Math.max(0, leapRib));
                    leapFrom = position();
                    leapTo = new Vec3(to[0], to[1], to[2]);
                    noPhysics = true;
                    setNoGravity(true);
                    setMove(HeartMoves.DROP, HeartMoves.DROP_T);
                }
            }
            case HeartMoves.LASH_UP -> {
                if (moveAge % 3 == 0) HeartCues.lashTell(level, position().add(0, 0.05, 0), HeartMoves.LASH_R, Math.min(1f, moveAge / (float) Math.max(1, moveLen)));
                if (moveAge >= moveLen) lash(level);
            }
            default -> setMove(HeartMoves.IDLE, 0);
        }
    }

    /** Walks at its target; a risen plate in its way it smashes back down. */
    private void walking(ServerLevel level, Player target, int sh) {
        turnToward(target.position(), 7);
        setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * HeartMoves.walk(sh)));
        if (horizontalCollision && Inside.in(level) && tickCount % 10 == 0) {
            Vec3 ahead = position().add(facing().scale(getBbWidth() * 0.5 + 1));
            int plate = com.jams.relicforge.core.archivist.inside.HeartArena.plateAt(ahead.x, ahead.z);
            if (plate >= 0) {
                HeartRoom.smash(level, plate);
                InsideCues.heartSlam(level, ahead, 2.5, level.getBlockState(BlockPos.containing(ahead).below()));
            }
        }
    }

    /** The rib whose ledge {@code p} stands on, or -1. */
    private static int ledgeOf(Player p) {
        for (int i = 0; i < HeartPlan.RIBS; i++) if (HeartMoves.onLedge(i, p.getX(), p.getY(), p.getZ())) return i;
        return -1;
    }

    /** Players close round it (a crowd it lashes). */
    private int crowd() {
        int n = 0;
        for (Player p : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(HeartMoves.LASH_R, 2, HeartMoves.LASH_R), this::valid))
            if (horizontal(p.position()) <= HeartMoves.LASH_R) n++;
        return n;
    }

    /** Where a charge from here would end: at the wall, a risen plate, or the open pit. */
    private Vec3 chargeEnd() {
        Vec3 f = facing(), at = position();
        com.jams.relicforge.core.archivist.inside.HeartArena a = level().getServer() == null ? null : InsideState.of(level().getServer()).heart().arena;
        for (int i = 1; i <= 60; i++) {
            Vec3 next = position().add(f.scale(i));
            if (HeartPlan.reach(next.x, next.z) >= Bands.HEART_R - 2) break;
            if (a != null && Inside.in(level())) {
                double top = HeartRoom.floorTop(a, next.x, next.z);
                if (top > getY() + 1.2 || top < getY() - 1.2) {
                    at = next;
                    break;
                }
            }
            at = next;
        }
        return new Vec3(at.x, getY() + 0.05, at.z);
    }

    private Vec3 slamPoint() {
        return position().add(facing().scale(HeartMoves.SLAM_AHEAD)).add(0, 0.05, 0);
    }

    /** Up onto a ledge or back down off it, in an arc. */
    private void leaping(ServerLevel level, int m) {
        int len = Math.max(1, moveLen);
        double k = Math.min(1, moveAge / (double) len);
        double[] at = HeartMoves.arc(leapFrom.x, leapFrom.y, leapFrom.z, leapTo.x, leapTo.y, leapTo.z, m == HeartMoves.LEAP ? 7 : 3, k);
        setDeltaMovement(Vec3.ZERO);
        setPos(at[0], at[1], at[2]);
        if (moveAge < len) return;
        noPhysics = false;
        setNoGravity(false);
        setPos(leapTo.x, leapTo.y, leapTo.z);
        if (m == HeartMoves.LEAP) {
            // onto the ledge: a swipe along it, and the battery's charge spills
            setMove(HeartMoves.LEDGE, HeartMoves.LEDGE_T);
            leapCooldown = HeartMoves.LEAP_COOLDOWN;
            level.playSound(null, blockPosition(), ArchivistSounds.BURST, SoundSource.HOSTILE, 3f, 0.7f);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ATTACK, SoundSource.HOSTILE, 3f, 0.5f);
            InsideCues.heartSlam(level, position(), HeartMoves.LEDGE_SWIPE_R, level.getBlockState(blockPosition().below()));
            HeartCues.shake(level, position(), 0.4f, 40);
            for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(HeartMoves.LEDGE_SWIPE_R, 2, HeartMoves.LEDGE_SWIPE_R), this::valid)) {
                if (horizontal(p.position()) > HeartMoves.LEDGE_SWIPE_R) continue;
                Vec3 out = new Vec3(Bands.HEART_X + 0.5 - p.getX(), 0, Bands.HEART_Z + 0.5 - p.getZ());
                out = out.lengthSqr() < 1e-4 ? facing() : out.normalize();
                p.hurt(damageSources().mobAttack(this), HeartMoves.LEDGE_SWIPE_HIT);
                p.push(out.x * 1.3, 0.6, out.z * 1.3);
                p.hurtMarked = true;
            }
            if (leapRib >= 0) HeartFight.ledgeStruck(level, leapRib);
        } else {
            setMove(HeartMoves.IDLE, 0);
            rest = HeartMoves.rest(shed());
            level.playSound(null, blockPosition(), ArchivistSounds.BURST, SoundSource.HOSTILE, 3f, 0.6f);
            InsideCues.heartLand(level, position(), HeartMoves.LAND_R * 0.5);
            shockwave(level, position(), HeartMoves.LAND_R * 0.5, HeartMoves.LAND_HIT, 1.0);
            HeartCues.shake(level, position(), 0.35f, 40);
        }
    }

    /** The root on its back whips round it: whoever's close and not jumping it is hurt and thrown out. */
    private void lash(ServerLevel level) {
        setMove(HeartMoves.LASH, HeartMoves.LASH_T);
        lashCooldown = HeartMoves.LASH_COOLDOWN;
        HeartCues.lash(level, position(), HeartMoves.LASH_R);
        level.playSound(null, blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 3f, 0.4f);
        level.playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 3f, 0.6f);
        for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(HeartMoves.LASH_R, 2, HeartMoves.LASH_R), this::valid)) {
            if (horizontal(p.position()) > HeartMoves.LASH_R || p.getY() > getY() + HeartMoves.LASH_TOP) continue;
            Vec3 out = p.position().subtract(position()).multiply(1, 0, 1);
            out = out.lengthSqr() < 1e-4 ? facing() : out.normalize();
            p.hurt(damageSources().mobAttack(this), HeartMoves.LASH_HIT);
            p.push(out.x * 1.2, 0.45, out.z * 1.2);
            p.hurtMarked = true;
        }
    }

    private void land(ServerLevel level) {
        setNoGravity(false);
        setDeltaMovement(Vec3.ZERO);
        setMove(HeartMoves.IDLE, 0);
        rest = 50;
        HeartRoom.landed(level);
        HeartCues.shake(level, position(), 0.9f, 90);
        level.playSound(null, blockPosition(), ArchivistSounds.BURST, SoundSource.HOSTILE, 4f, 0.5f);
        level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 4f, 0.5f);
        InsideCues.heartLand(level, position(), HeartMoves.LAND_R);
        shockwave(level, position(), HeartMoves.LAND_R, HeartMoves.LAND_HIT, 1.6);
    }

    /** A ring of shock on the floor round {@code at}: everyone in {@code r} knocked away, hurt less with distance. */
    private void shockwave(ServerLevel level, Vec3 at, double r, float hurt, double knock) {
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
            InsideCues.heartDust(level, position().add(0, 0.1, 0), level.getBlockState(blockPosition().below()), 1.0);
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
        if (Inside.in(level) && moveAge > 2 && HeartRoom.overPit(level.getServer(), getX(), getZ())) {
            pitFall(level);
            return;
        }
        boolean wall = moveAge > 2 && (horizontalCollision
                || Inside.in(level) && HeartMoves.atWall(getX(), getZ(), chargeDir.x, chargeDir.z, getBbWidth() * 0.5 + 0.3));
        if (wall) {
            // into the wall: it reels, stunned, its eye open
            setDeltaMovement(-chargeDir.x * 0.3, 0.2, -chargeDir.z * 0.3);
            setMove(HeartMoves.STUN, HeartMoves.STUN_T);
            level.playSound(null, blockPosition(), ArchivistSounds.PRESS, SoundSource.HOSTILE, 4f, 0.4f);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 4f, 0.5f);
            Vec3 f = position().add(chargeDir.scale(getBbWidth() * 0.5 + 0.5));
            InsideCues.heartWall(level, f.add(0, 2.5, 0));
            HeartCues.shake(level, f, 0.5f, 40);
            if (Inside.in(level)) {
                // a risen plate it ran into is beaten back down by the blow
                int plate = com.jams.relicforge.core.archivist.inside.HeartArena.plateAt(f.x, f.z);
                if (plate >= 0) HeartRoom.smash(level, plate);
            }
        } else if (moveAge >= moveLen) {
            // missed: it skids to a stop and slams where it stands (P4A)
            if (struck.isEmpty()) setMove(HeartMoves.SLAM_UP, HeartMoves.CHARGE_SLAM_UP_T);
            else setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T);
        }
    }

    /** It charged into the open pupil: down in the pit, long stunned, its eye open and hits counting more. */
    private void pitFall(ServerLevel level) {
        setDeltaMovement(chargeDir.x * 0.3, -0.3, chargeDir.z * 0.3);
        setMove(HeartMoves.STUN, HeartMoves.PIT_STUN);
        pitStun = true;
        level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 4f, 0.4f);
        level.playSound(null, blockPosition(), ArchivistSounds.RECOIL, SoundSource.HOSTILE, 4f, 0.4f);
        HeartCues.shake(level, position(), 0.6f, 60);
    }

    private void slam(ServerLevel level) {
        Vec3 at = position().add(facing().scale(HeartMoves.SLAM_AHEAD));
        setMove(HeartMoves.SLAM, HeartMoves.SLAM_T);
        HeartCues.shake(level, at, 0.45f, 36);
        if (Inside.in(level)) HeartRoom.tearUp(level, at, this);
        level.playSound(null, BlockPos.containing(at), ArchivistSounds.BURST, SoundSource.HOSTILE, 3f, 0.6f);
        level.playSound(null, BlockPos.containing(at), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 3f, 0.4f);
        InsideCues.heartSlam(level, at, HeartMoves.SLAM_R, level.getBlockState(BlockPos.containing(at).below()));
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
        level.playSound(null, blockPosition(), ArchivistSounds.BELLOW, SoundSource.HOSTILE, 3f, 0.8f);
        // mash the struggle key (core.struggle); a sneak or a blow of theirs counts too
        ServerPlayer held = caught;
        com.jams.relicforge.struggle.Struggles.start(caught, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.HEART, () -> {
            if (move() == HeartMoves.HOLD && held() == held) {
                release(false);
                setMove(HeartMoves.RECOVER, HeartMoves.RECOVER_T + 10);
            }
        });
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
            level.playSound(null, p.blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 1.5f, 0.7f);
            InsideCues.heartSqueeze(level, p);
        }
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
        level().playSound(null, by.blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 1f, 0.6f + 0.04f * mash);
        com.jams.relicforge.struggle.Struggles.add(by, STRUGGLE, presses);
    }

    /** Lets whoever it holds go: out in front of it, or (thrown) hurled away and hurt. */
    void release(boolean thrown) {
        GrabSeat s = seat;
        seat = null;
        if (s == null) return;
        ServerPlayer p = s.getFirstPassenger() instanceof ServerPlayer sp ? sp : null;
        if (p != null) com.jams.relicforge.struggle.Struggles.end(p, STRUGGLE);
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
        if (move() == HeartMoves.DRAG) {
            dragged(level);
            return;
        }
        if (Inside.in(level)) setPos(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
        setDeltaMovement(Vec3.ZERO);
        Player near = nearest(96, true);
        if (near != null) turnToward(near.position(), 3);
        if (tickCount % HeartMoves.BEAT == 0) level.playSound(null, blockPosition(), ArchivistSounds.HEARTBEAT, SoundSource.HOSTILE, 4f, 0.45f);
        switch (move()) {
            case HeartMoves.BURST_UP -> {
                if (moveAge % 4 == 0) InsideCues.heartBurstUp(level, position().add(0, 3.5, 0));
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
                    level.playSound(null, blockPosition(), ArchivistSounds.INHALE, SoundSource.HOSTILE, 5f, 0.5f);
                    if (Inside.in(level)) HeartRoom.cover(level, HeartMoves.BURST_UP_T + HeartMoves.burstT() + 30);
                }
            }
        }
    }

    /** Dragged across the floor to the pupil by the Recall's pull, ploughing it up; there, it roots. */
    private void dragged(ServerLevel level) {
        Vec3 mid = new Vec3(Bands.HEART_X + 0.5, getY(), Bands.HEART_Z + 0.5);
        Vec3 d = mid.subtract(position()).multiply(1, 0, 1);
        double l = d.length();
        if (!Inside.in(level) || l <= HeartMoves.DRAG_SPEED || moveAge >= moveLen) {
            if (Inside.in(level)) teleportTo(Bands.HEART_X + 0.5, RingPlan.FLOOR + 1, Bands.HEART_Z + 0.5);
            rooted();
            return;
        }
        Vec3 step = d.scale(HeartMoves.DRAG_SPEED / l);
        // facing away from where it's pulled: it digs in against it
        turnToward(position().subtract(step), 10);
        setPos(getX() + step.x, Math.max(getY(), RingPlan.FLOOR + 1), getZ() + step.z);
        setDeltaMovement(Vec3.ZERO);
        if (moveAge % 2 == 0) HeartCues.drag(level, position(), mid);
        if (moveAge % 6 == 0) level.playSound(null, blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.HOSTILE, 3f, 0.4f);
    }

    /**
     * An Ascended player's blow (audit P12): rooted for its last stand, a burst it is gathering is knocked out of it and
     * it rests again before the next. Otherwise the blow only clangs off.
     */
    public void giantBlow(Player by) {
        if (!(level() instanceof ServerLevel level)) return;
        if (form() == LAST && move() == HeartMoves.BURST_UP) {
            setMove(HeartMoves.IDLE, 0);
            rest = HeartMoves.BURST_REST_T;
            HeartCues.shake(level, position(), 0.5f, 40);
            level.playSound(null, blockPosition(), ArchivistSounds.RECOIL, SoundSource.HOSTILE, 4f, 0.4f);
            level.playSound(null, blockPosition(), ArchivistSounds.SEAL_SLEEP, SoundSource.HOSTILE, 3f, 0.5f);
            return;
        }
        level.playSound(null, blockPosition(), ArchivistSounds.WARD, SoundSource.HOSTILE, 2f, 0.4f);
    }

    /** The last stand's burst: its ring runs out across the hall; whoever it passes in the open is hurt and thrown. */
    private void burst(ServerLevel level) {
        double was = HeartMoves.burstR(moveAge - 1), now = HeartMoves.burstR(moveAge);
        Vec3 c = position().add(0, 2.5, 0);
        if (moveAge % 2 == 0) InsideCues.heartBurstRing(level, getX(), RingPlan.FLOOR, getZ(), now, moveAge);
        double reach = now + 2;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(c, c).inflate(reach, 40, reach), this::valid)) {
            double d = horizontal(p.position());
            if (!HeartMoves.burstPasses(was, now, d) || struck.contains(p.getUUID())) continue;
            struck.add(p.getUUID());
            if (hidden(level, c, p) || com.jams.relicforge.archivist.setpieces.Ascension.shelters(p, position())) continue;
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
                mashed(p, (int) com.jams.relicforge.core.struggle.StruggleRules.OWN_HIT);
            } else if (p != null && source.getEntity() instanceof Player && front) {
                // a friend strikes its eye: it lets go, reeling
                release(false);
                setMove(HeartMoves.STUN, HeartMoves.STUN_T / 2);
                level().playSound(null, blockPosition(), ArchivistSounds.RECOIL, SoundSource.HOSTILE, 3f, 0.7f);
            }
            amount = HeartMoves.taken(amount, eyeOpen(), front);
            if (pitStun) amount *= HeartMoves.PIT_MULT;
            if (eyeOpen() && front && source.getEntity() instanceof Player && level() instanceof ServerLevel sl) {
                HeartCues.eyeHit(sl, eyeAt(), pitStun);
                sl.playSound(null, blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 2f, 0.5f);
                sl.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.HOSTILE, 2f, 0.6f);
            }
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
            level.playSound(null, blockPosition(), ArchivistSounds.WARD, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    private void shedCheck() {
        int now = HeartMoves.shed(getHealth() / getMaxHealth());
        if (now <= shed() || !(level() instanceof ServerLevel level)) return;
        entityData.set(SHED, now);
        level.playSound(null, blockPosition(), SoundEvents.ANVIL_BREAK, SoundSource.HOSTILE, 3f, 0.5f);
        level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 3f, 0.7f);
        InsideCues.heartShed(level, position().add(0, 3.5, 0), true);
        HeartCues.shake(level, position(), 0.4f, 50);
        if (Inside.in(level)) HeartRoom.shed(level);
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
        return ArchivistSounds.RECOIL;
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
