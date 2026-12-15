package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.guardian.PhagocyteMoves;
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
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.jams.relicforge.core.archivist.inside.guardian.PhagocyteMoves.*;

/**
 * Ring one's guardian (G6A): a giant engulfer built of plate rings, the moves and numbers in {@link PhagocyteMoves}.
 *
 * <p>It drifts after the nearest player in its arena and picks a move, each telegraphed: a ROLL along the band (it rears
 * and spins up, then runs straight along x, trampling and throwing whoever it rolls through, braking at its arena's edge);
 * a SLAM (it rears, drops, a shockwave round it on the floor; jump it), after which it stands dazed with its iris shield
 * open, the one time hits from outside count in full (shut, they glance off its plate); a LUNGE that swallows one player
 * caught by its front pods. The swallowed player is held inside (their position kept at its middle every tick, not
 * ridden, so logging out or leaving can never carry it off), digested slowly, and every hit they make counts on its
 * nucleus in full: {@link PhagocyteMoves#NUCLEUS_HITS} and they burst out (its iris left open), or it spits them out after
 * {@link PhagocyteMoves#HOLD_T}. Whoever it holds is let go when it dies or is removed, and forgotten when they die, log
 * out or leave the dimension. With no one in its arena for {@link PhagocyteMoves#RESET_T} it settles back home, whole.
 */
public class Phagocyte extends Guardian {
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(Phagocyte.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> IRIS = SynchedEntityData.defineId(Phagocyte.class, EntityDataSerializers.BOOLEAN);
    /** The entity id of whoever it holds (-1: no one), so neither side pushes them out of it. */
    private static final EntityDataAccessor<Integer> HELD = SynchedEntityData.defineId(Phagocyte.class, EntityDataSerializers.INT);

    // ---- the server's side of it --------------------------------------------------------------------------------
    /** Ticks into its move, and how long it runs. */
    private int moveAge, moveLen;
    /** Ticks before it picks another move; before it may swallow again; its iris stays open; moves since its last slam. */
    private int rest, swallowCooldown, irisLeft, sinceSlam;
    /** Ticks with no one in its arena. */
    private int alone;
    /** The way a roll runs along x (+1/-1). */
    private int rollDir = 1;
    /** Who a roll has struck already. */
    private final Set<UUID> struck = new HashSet<>();
    /** Whoever it holds, where it caught them, and hits toward their bursting out. */
    @Nullable
    private ServerPlayer held;
    private Vec3 caughtAt = Vec3.ZERO;
    private float hits;
    /** Who it's after, looked up now and then. */
    @Nullable
    private Player target;
    /** When it last sounded a hit turned by its shield. */
    private int refusedAt = -100;

    // ---- the client's, for its pose -----------------------------------------------------------------------------
    private int moveAt;
    private float roll, rollO, charge, chargeO, rear, rearO, iris, irisO, swallow, swallowO;

    public Phagocyte(EntityType<? extends Phagocyte> type, Level level) {
        super(type, level);
        setMaxUpStep(1.1f);
        // it moves and turns itself; the stock control would zero its walk each tick
        moveControl = new MoveControl(this) {
            @Override
            public void tick() {}
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, PhagocyteMoves.BASE_HEALTH).add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ATTACK_DAMAGE, 8).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.ARMOR, 4);
    }

    @Override
    public int ring() {
        return 1;
    }

    @Override
    protected BossEvent.BossBarColor barColor() {
        return BossEvent.BossBarColor.RED;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MOVE, IDLE);
        entityData.define(IRIS, false);
        entityData.define(HELD, -1);
    }

    /** What it's doing ({@link PhagocyteMoves#IDLE}...). */
    public int move() {
        return entityData.get(MOVE);
    }

    /** Whether its iris shield is open (after a slam, or while it holds someone): hits from outside count in full. */
    public boolean irisOpen() {
        return entityData.get(IRIS);
    }

    private void setMove(int m, int len) {
        entityData.set(MOVE, m);
        moveAge = 0;
        moveLen = len;
        syncIris();
    }

    private void syncIris() {
        entityData.set(IRIS, irisLeft > 0 || move() == HOLD);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOVE.equals(key)) moveAt = tickCount;
    }

    /** Woken at its battery: its health scaled by who's on ring one. */
    @Override
    public void wakeAt(Vec3 battery) {
        super.wakeAt(battery);
        scaleHealth();
    }

    private void scaleHealth() {
        if (!(level() instanceof ServerLevel level)) return;
        int n = Inside.in(level) ? Inside.onRing(level.getServer(), 1).size() : 1;
        var max = getAttribute(Attributes.MAX_HEALTH);
        if (max != null) max.setBaseValue(PhagocyteMoves.health(n));
        setHealth(getMaxHealth());
    }

    // ---- where things are on it ----------------------------------------------------------------------------------

    /** The way it faces, level. */
    Vec3 facing() {
        double a = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    /** A point in its own frame (x across, y up from its feet, z forward) in the world. */
    Vec3 local(double x, double y, double z) {
        double a = Math.toRadians(getYRot()), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(getX() + x * c - z * s, getY() + y, getZ() + x * s + z * c);
    }

    /** A point in the world in its own frame. */
    Vec3 toLocal(Vec3 w) {
        double a = Math.toRadians(getYRot()), c = Math.cos(a), s = Math.sin(a);
        double dx = w.x - getX(), dz = w.z - getZ();
        return new Vec3(dx * c + dz * s, w.y - getY(), -dx * s + dz * c);
    }

    private Vec3 irisAt() {
        return local(0, getBbHeight() * 0.55, getBbWidth() * 0.5 + 0.3);
    }

    private Vec3 nucleusAt() {
        return local(0, getBbHeight() * 0.6, -0.6);
    }

    private Vec3 heldAt() {
        return local(HELD_X, HELD_Y, HELD_Z);
    }

    @Nullable
    public ServerPlayer held() {
        return held;
    }

    // ---- ticking ------------------------------------------------------------------------------------------------

    @Override
    protected BodyRotationControl createBodyControl() {
        // its body faces where it turns itself, on both sides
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
        super.tick();
        if (level().isClientSide) clientTick();
    }

    private void clientTick() {
        int m = move();
        float since = tickCount - moveAt;
        double a = Math.toRadians(yBodyRot), dx = getX() - xo, dz = getZ() - zo;
        float moved = Math.hypot(dx, dz) > 3 ? 0 : (float) (dx * -Math.sin(a) + dz * Math.cos(a));
        rollO = roll;
        // rolling forward its top goes forward: the rings turn back by the ground it covers, and spin in place winding up
        roll -= moved / 3.2f + PhagocyteMoves.spinUp(m, since);
        if (Math.abs(roll) > 1e3f) {
            // by whole turns its rings' lag also repeats on (40 pi)
            float k = (float) (Math.rint(roll / (40 * Math.PI)) * 40 * Math.PI);
            roll -= k;
            rollO -= k;
        }
        chargeO = charge;
        charge += (PhagocyteMoves.chargePose(m, since) - charge) * 0.3f;
        rearO = rear;
        rear += (PhagocyteMoves.rearPose(m, since) - rear) * 0.25f;
        irisO = iris;
        boolean open = irisOpen();
        iris += ((open ? 1 : 0) - iris) * (open ? 0.18f : 0.1f);
        swallowO = swallow;
        float want = PhagocyteMoves.swallowPose(m, since);
        swallow += (want - swallow) * (want > swallow ? 0.5f : 0.15f);
    }

    // poses for the renderer
    public float roll(float p) { return rollO + (roll - rollO) * p; }
    public float charge(float p) { return chargeO + (charge - chargeO) * p; }
    public float iris(float p) { return irisO + (iris - irisO) * p; }
    public float swallow(float p) { return swallowO + (swallow - swallowO) * p; }
    /** The slam input: the slam's own timing while it slams, the little rear of a roll's wind-up otherwise. */
    public float slam(float p) {
        int m = move();
        if (m == SLAM_UP || m == SLAM) return PhagocyteMoves.slamPose(m, tickCount - moveAt + p);
        return rearO + (rear - rearO) * p;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level) || isDeadOrDying()) return;
        setSpeed(0);
        moveAge++;
        if (swallowCooldown > 0) swallowCooldown--;
        if (irisLeft > 0 && --irisLeft == 0) {
            syncIris();
            if (!irisOpen()) shut(level);
        }
        if (irisOpen() && tickCount % 6 == 0) PhagocyteCues.irisGlow(level, irisAt(), facing());
        if (tickCount % 10 == 0 || target != null && !valid(target)) target = nearest();
        if (target == null && move() != HOLD) {
            if (++alone >= RESET_T) settle();
        } else {
            alone = 0;
        }
        switch (move()) {
            case IDLE -> idle(level);
            case ROLL_UP -> rollUp(level);
            case ROLL -> rolling(level);
            case BRAKE -> {
                setDeltaMovement(getDeltaMovement().multiply(0.6, 1, 0.6));
                if (moveAge >= moveLen) idleAfter(REST_T);
            }
            case SLAM_UP -> slamUp(level);
            case SLAM -> {
                if (moveAge >= moveLen) {
                    // dazed with its iris open: the opening
                    idleAfter(Math.max(REST_T, irisLeft - 4));
                }
            }
            case LUNGE -> lunge(level);
            case HOLD -> holding(level);
            case RECOVER -> {
                if (moveAge >= moveLen) idleAfter(REST_T);
            }
            default -> setMove(IDLE, 0);
        }
    }

    private void idleAfter(int r) {
        setMove(IDLE, 0);
        rest = r;
    }

    private void idle(ServerLevel level) {
        Player t = target;
        if (rest > 0) rest--;
        if (t == null) {
            // no one: back toward home, slowly
            if (home != null && horizontal(home) > 3) {
                turnToward(home, 3);
                setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.5));
            }
            return;
        }
        if (irisLeft > 0 && rest > 0) {
            // dazed after a slam: only turns a little
            turnToward(t.position(), 1);
            return;
        }
        double d = horizontal(t.position());
        int next = rest > 0 ? -1 : PhagocyteMoves.pick(d, random.nextDouble(), swallowCooldown <= 0, sinceSlam);
        // it rolls only along the band: not at someone straight across it, nor with no room left to run
        if (next == ROLL_UP && (Math.abs(t.getX() - getX()) < 4 || home == null || !roomToRoll(getX(), rollDir(t.getX() - getX()), home.x, arena(), getBbWidth() * 0.5))) next = -1;
        switch (next) {
            case ROLL_UP -> {
                rollDir = rollDir(t.getX() - getX());
                face(rollDir);
                sinceSlam++;
                setMove(ROLL_UP, ROLL_UP_T);
                level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 3f, 0.5f);
                level.playSound(null, blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2f, 0.5f);
            }
            case SLAM_UP -> {
                setMove(SLAM_UP, SLAM_UP_T);
                level.playSound(null, blockPosition(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 3f, 0.5f);
                level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 2f, 0.5f);
            }
            case LUNGE -> {
                sinceSlam++;
                setMove(LUNGE, LUNGE_T);
                level.playSound(null, blockPosition(), SoundEvents.SLIME_JUMP, SoundSource.HOSTILE, 3f, 0.4f);
                level.playSound(null, blockPosition(), SoundEvents.WARDEN_SNIFF, SoundSource.HOSTILE, 3f, 0.6f);
            }
            default -> {
                // drift at them
                turnToward(t.position(), 4);
                if (d > 4) setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.75));
            }
        }
    }

    // ---- the roll -------------------------------------------------------------------------------------------------

    private void rollUp(ServerLevel level) {
        Player t = target;
        face(rollDir);
        // lining up across the band with its target as it winds up
        double dz = t != null ? steer(getZ(), clampZ(t.getZ()), WINDUP_STEER) : 0;
        setDeltaMovement(0, getDeltaMovement().y, dz);
        if (moveAge % 4 == 0) PhagocyteCues.rollTell(level, position(), getBbWidth() * 0.5, rollDir, under());
        if (moveAge % 8 == 0) level.playSound(null, blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.HOSTILE, 2f, 0.4f + 0.3f * moveAge / moveLen);
        if (moveAge >= moveLen) {
            struck.clear();
            setMove(ROLL, ROLL_T);
            level.playSound(null, blockPosition(), ArchivistSounds.ROAR, SoundSource.HOSTILE, 4f, 0.7f);
        }
    }

    private void rolling(ServerLevel level) {
        face(rollDir);
        Player t = target;
        double dz = t != null ? steer(getZ(), clampZ(t.getZ()), ROLL_STEER) : 0;
        setDeltaMovement(rollDir * ROLL_SPEED, getDeltaMovement().y, dz);
        if (moveAge % 2 == 0) PhagocyteCues.rollDust(level, position(), getBbWidth() * 0.5, rollDir, under());
        if (moveAge % 4 == 0) level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.HOSTILE, 2.5f, 0.5f);
        for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(0.5), this::valid)) {
            if (!struck.add(p.getUUID())) continue;
            double across = p.getZ() - getZ();
            p.hurt(damageSources().mobAttack(this), ROLL_HIT);
            p.push(rollDir * 1.3, 0.55, (across >= 0 ? 1 : -1) * 0.8);
            p.hurtMarked = true;
            level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 2f, 0.6f);
            PhagocyteCues.rollHit(level, p.position().add(0, 0.9, 0), rollDir);
        }
        double half = getBbWidth() * 0.5;
        boolean edge = home != null && atEdge(getX() + rollDir * ROLL_SPEED, rollDir, home.x, arena(), half);
        if (moveAge > 2 && (horizontalCollision || edge) || moveAge >= moveLen) {
            setDeltaMovement(rollDir * 0.15, getDeltaMovement().y, 0);
            setMove(BRAKE, BRAKE_T);
            level.playSound(null, blockPosition(), ArchivistSounds.PRESS, SoundSource.HOSTILE, 2f, 0.4f);
            level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.HOSTILE, 2f, 0.5f);
            PhagocyteCues.rollStop(level, position().add(rollDir * half, 0, 0), half, under());
        }
    }

    private double clampZ(double z) {
        if (home == null) return z;
        double lim = Math.max(0, arena() - getBbWidth() * 0.5 - 1);
        return Mth.clamp(z, home.z - lim, home.z + lim);
    }

    // ---- the slam -------------------------------------------------------------------------------------------------

    private void slamUp(ServerLevel level) {
        Player t = target;
        if (t != null && moveAge < moveLen - DROP_T) turnToward(t.position(), 4);
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (moveAge % 5 == 0) PhagocyteCues.slamTell(level, position(), SLAM_R, moveAge / (float) moveLen);
        if (moveAge >= moveLen) slam(level);
    }

    private void slam(ServerLevel level) {
        Vec3 at = position();
        level.playSound(null, blockPosition(), ArchivistSounds.BURST, SoundSource.HOSTILE, 3f, 0.6f);
        level.playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 3f, 0.4f);
        PhagocyteCues.slam(level, at, SLAM_R, under());
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(SLAM_R, 3, SLAM_R), this::valid)) {
            Vec3 d = p.position().subtract(at).multiply(1, 0, 1);
            float hurt = slamHurt(d.length());
            // off the floor (a jump over the shockwave) it passes under them
            if (hurt <= 0 || p.getY() > at.y + SLAM_HIGH || p.getY() < at.y - 2) continue;
            Vec3 away = d.lengthSqr() < 1e-4 ? facing() : d.normalize();
            p.hurt(damageSources().mobAttack(this), hurt);
            p.push(away.x * 0.9, 0.6, away.z * 0.9);
            p.hurtMarked = true;
        }
        sinceSlam = 0;
        openIris(level, IRIS_T);
        setMove(SLAM, SLAM_T);
    }

    private void openIris(ServerLevel level, int ticks) {
        boolean was = irisOpen();
        irisLeft = Math.max(irisLeft, ticks);
        syncIris();
        if (!was) {
            level.playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.HOSTILE, 3f, 0.5f);
            level.playSound(null, blockPosition(), ArchivistSounds.SEAL_MARK, SoundSource.HOSTILE, 2f, 0.6f);
            PhagocyteCues.irisOpen(level, irisAt(), facing());
        }
    }

    private void shut(ServerLevel level) {
        level.playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 3f, 0.5f);
        PhagocyteCues.irisShut(level, irisAt());
    }

    // ---- the swallow ----------------------------------------------------------------------------------------------

    private void lunge(ServerLevel level) {
        Player t = target;
        if (t != null && moveAge < moveLen - 5) turnToward(t.position(), 6);
        setDeltaMovement(0, getDeltaMovement().y, 0);
        Vec3 grab = local(GRAB_X, 0.05, GRAB_Z);
        if (moveAge % 4 == 0) PhagocyteCues.lungeTell(level, grab, GRAB_R, moveAge / (float) moveLen);
        if (moveAge < moveLen) return;
        ServerPlayer caught = null;
        double best = Double.MAX_VALUE;
        for (Player p : level.getEntitiesOfClass(Player.class, new AABB(grab, grab).inflate(GRAB_R + 1, 4, GRAB_R + 1), this::valid)) {
            Vec3 l = toLocal(p.position().add(0, 0.9, 0));
            double d = l.distanceToSqr(GRAB_X, GRAB_Y, GRAB_Z);
            if (p instanceof ServerPlayer sp && PhagocyteMoves.caught(l.x, l.y, l.z) && d < best) {
                best = d;
                caught = sp;
            }
        }
        if (caught == null) {
            swallowCooldown = SWALLOW_COOLDOWN / 3;
            setMove(RECOVER, RECOVER_T);
            level.playSound(null, blockPosition(), ArchivistSounds.INK, SoundSource.HOSTILE, 2f, 0.4f);
            return;
        }
        swallow(level, caught);
    }

    private void swallow(ServerLevel level, ServerPlayer p) {
        if (p.isPassenger()) p.stopRiding();
        held = p;
        entityData.set(HELD, p.getId());
        caughtAt = p.position();
        hits = 0;
        setMove(HOLD, HOLD_T);
        // mash the struggle key (core.struggle); nucleus hits and a friend's blows on the open iris fill the same ring
        com.jams.relicforge.struggle.Struggles.start(p, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.PHAGOCYTE, () -> {
            if (held == p && level() instanceof ServerLevel l) burstOut(l);
        });
        level.playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_FALL, SoundSource.HOSTILE, 3f, 0.4f);
        level.playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 2f, 0.5f);
        PhagocyteCues.swallow(level, p.position().add(0, 0.9, 0));
    }

    private void holding(ServerLevel level) {
        ServerPlayer p = held;
        if (!holdable(p)) {
            release(level, Out.DROP);
            setMove(RECOVER, RECOVER_T);
            return;
        }
        setDeltaMovement(0, getDeltaMovement().y, 0);
        // kept where it holds them (dragged in from where they were caught), looking where they like
        Vec3 to = caughtAt.lerp(heldAt(), PhagocyteMoves.drag(moveAge));
        if (p.position().distanceToSqr(to) > 1e-4) p.connection.teleport(to.x, to.y, to.z, 0, 0, EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 6, false, false, true));
        float k = hits / NUCLEUS_HITS;
        if (moveAge % 10 == 0) PhagocyteCues.inside(p, nucleusAt(), k);
        if (moveAge % DIGEST_EVERY == 0) {
            p.hurt(damageSources().mobAttack(this), DIGEST);
            PhagocyteCues.digest(level, p.position().add(0, 0.9, 0));
            level.playSound(null, blockPosition(), ArchivistSounds.INK, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
        if (moveAge >= moveLen) {
            release(level, Out.SPIT);
            setMove(RECOVER, RECOVER_T);
        }
    }

    private boolean holdable(@Nullable ServerPlayer p) {
        return p != null && p.isAlive() && !p.isRemoved() && !p.hasDisconnected() && p.level() == level() && !p.isCreative() && !p.isSpectator();
    }

    /** How whoever it holds gets out: spat (hurt, thrown), burst out (they fought free), or just let go (it died or went). */
    enum Out { SPIT, BURST, DROP }

    /** Its hold, on the shared struggle (core.struggle). */
    static final String STRUGGLE = "phagocyte";

    /** Lets whoever it holds go, out of its front. */
    private void release(ServerLevel level, Out how) {
        ServerPlayer p = held;
        held = null;
        if (p != null) com.jams.relicforge.struggle.Struggles.end(p, STRUGGLE);
        entityData.set(HELD, -1);
        hits = 0;
        swallowCooldown = SWALLOW_COOLDOWN;
        syncIris();
        if (!holdable(p)) return;
        Vec3 f = facing();
        Vec3 out = clearOut(p, f);
        p.teleportTo(out.x, out.y, out.z);
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        p.resetFallDistance();
        switch (how) {
            case SPIT -> {
                p.hurt(damageSources().mobAttack(this), SPIT_HIT);
                p.push(f.x * 1.3, 0.6, f.z * 1.3);
                level.playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 3f, 0.4f);
            }
            case BURST -> {
                p.push(f.x * 0.8, 0.45, f.z * 0.8);
                level.playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 3f, 0.6f);
                level.playSound(null, blockPosition(), ArchivistSounds.RECOIL, SoundSource.HOSTILE, 3f, 0.6f);
            }
            default -> p.push(f.x * 0.4, 0.3, f.z * 0.4);
        }
        p.hurtMarked = true;
        PhagocyteCues.spit(level, out.add(0, 0.9, 0), f, how == Out.BURST);
    }

    /** Somewhere clear just outside it for {@code p}: its front, else its back or sides, else on top of it. */
    private Vec3 clearOut(ServerPlayer p, Vec3 f) {
        double r = getBbWidth() * 0.5 + 0.9;
        Vec3[] ways = {f, new Vec3(f.z, 0, -f.x), new Vec3(-f.z, 0, f.x), f.scale(-1)};
        for (Vec3 w : ways) {
            Vec3 at = new Vec3(getX() + w.x * r, getY() + 0.1, getZ() + w.z * r);
            if (level().noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(at))) return at;
        }
        return new Vec3(getX(), getY() + getBbHeight() + 0.2, getZ());
    }

    // ---- going home ------------------------------------------------------------------------------------------------

    /** No one has come for it in a while: it lets go of anyone, closes up and settles back home, whole. */
    private void settle() {
        alone = 0;
        if (level() instanceof ServerLevel level && held != null) release(level, Out.DROP);
        irisLeft = 0;
        sinceSlam = 0;
        swallowCooldown = 0;
        setMove(IDLE, 0);
        rest = 0;
        if (home != null && horizontal(home) > 1) {
            moveTo(home.x, home.y, home.z, getYRot(), 0);
            setDeltaMovement(Vec3.ZERO);
        }
        if (level() instanceof ServerLevel level && Inside.in(level) && !Inside.onRing(level.getServer(), 1).isEmpty()) scaleHealth();
        else setHealth(getMaxHealth());
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    private BlockState under() {
        return level().getBlockState(BlockPos.containing(getX(), getY() - 0.2, getZ()));
    }

    private double horizontal(Vec3 at) {
        return Math.hypot(at.x - getX(), at.z - getZ());
    }

    private void face(int dir) {
        float yaw = dir > 0 ? -90 : 90;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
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

    /** Someone it goes after: a living player in survival or adventure, in its arena, not inside it already. */
    private boolean valid(Player p) {
        if (!p.isAlive() || p.isCreative() || p.isSpectator() || p == held) return false;
        Vec3 c = home != null ? home : position();
        double r = arena() + LEASH;
        return Math.abs(p.getX() - c.x) <= r && Math.abs(p.getZ() - c.z) <= r && Math.abs(p.getY() - c.y) <= 16;
    }

    @Nullable
    private Player nearest() {
        Vec3 c = home != null ? home : position();
        double r = arena() + LEASH;
        Player best = null;
        double bd = Double.MAX_VALUE;
        List<Player> ps = level().getEntitiesOfClass(Player.class, new AABB(c, c).inflate(r, 16, r), this::valid);
        for (Player p : ps) {
            double d = distanceToSqr(p);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** Whether a hit comes from in front of it (on its iris). */
    private boolean fromFront(DamageSource source) {
        Vec3 at = source.getSourcePosition();
        if (at == null && source.getEntity() != null) at = source.getEntity().position();
        if (at == null) return false;
        Vec3 d = at.subtract(position()).multiply(1, 0, 1);
        if (d.lengthSqr() < 1e-4) return true;
        return PhagocyteMoves.front(d.normalize().dot(facing()));
    }

    // ---- being hurt ---------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return false;
        if (!(level() instanceof ServerLevel level)) return false;
        Entity by = source.getEntity();
        ServerPlayer h = held;
        if (h != null && by == h) {
            // from inside: on its nucleus, in full
            boolean hit = super.hurt(source, amount);
            if (hit && isAlive() && held == h) {
                hits += 1;
                com.jams.relicforge.struggle.Struggles.add(h, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.PHAGOCYTE / NUCLEUS_HITS);
                PhagocyteCues.nucleusHit(level, nucleusAt(), hits / NUCLEUS_HITS);
                level.playSound(null, blockPosition(), SoundEvents.SLIME_BLOCK_HIT, SoundSource.HOSTILE, 2f, 0.5f + 0.1f * hits);
                level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.HOSTILE, 2f, 0.5f + 0.1f * hits);
                if (held == h && PhagocyteMoves.burst(hits)) burstOut(level);
            }
            return hit;
        }
        boolean open = irisOpen();
        float a = PhagocyteMoves.taken(amount, open, fromFront(source));
        if (!open && by instanceof Player && tickCount - refusedAt >= 5) {
            // its plate turns the blow: a clang and a spray of sparks where it struck
            refusedAt = tickCount;
            level.playSound(null, blockPosition(), ArchivistSounds.WARD, SoundSource.HOSTILE, 1.5f, 0.5f);
            level.playSound(null, blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.6f, 1.6f);
            Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition() : by.getEyePosition();
            Vec3 c = position().add(0, getBbHeight() * 0.5, 0);
            Vec3 dir = from.subtract(c);
            Vec3 at = dir.lengthSqr() < 1e-4 ? c : c.add(dir.normalize().scale(getBbWidth() * 0.55));
            PhagocyteCues.refuse(level, at);
        }
        boolean hit = super.hurt(source, a);
        if (hit && open && h != null && by instanceof Player && isAlive() && held == h) {
            // a friend strikes its open iris: it loosens its hold on whoever's inside
            hits += HELP;
            com.jams.relicforge.struggle.Struggles.add(h, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.PHAGOCYTE * HELP / NUCLEUS_HITS);
            if (held == h && PhagocyteMoves.burst(hits)) burstOut(level);
        }
        return hit;
    }

    private void burstOut(ServerLevel level) {
        release(level, Out.BURST);
        openIris(level, BURST_IRIS_T);
        setMove(RECOVER, RECOVER_T + 18);
    }

    @Override
    public void die(DamageSource cause) {
        if (level() instanceof ServerLevel level && held != null) release(level, Out.DROP);
        super.die(cause);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && held != null) release(level, Out.DROP);
        super.remove(reason);
    }

    /** Neither side pushes whoever it holds out of it. */
    @Override
    protected void doPush(Entity e) {
        if (e.getId() == entityData.get(HELD)) return;
        super.doPush(e);
    }

    @Override
    public void push(Entity e) {
        if (e.getId() == entityData.get(HELD)) return;
        super.push(e);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 160 * 160;
    }

    @Override
    protected float getSoundVolume() {
        return 2.5f;
    }

    @Override
    public float getVoicePitch() {
        return 0.45f;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 140;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return ArchivistSounds.INK;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_DAMAGE;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.IRON_GOLEM_DEATH;
    }

    // ---- saving -------------------------------------------------------------------------------------------------
    // Its health and full health are saved with it (the attributes); a move, its iris and whoever it holds are not:
    // loaded back in, it starts idle and empty.

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("SinceSlam", sinceSlam);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        sinceSlam = t.getInt("SinceSlam");
        setMove(IDLE, 0);
        setPersistenceRequired();
    }
}
