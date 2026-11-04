package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.core.archivist.beyond.BeyondRules;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A thread-tender (Act 2): the Blight's mender of its threads, crawling on six long legs ({@code TenderBody}). Each is
 * bound to an anchor. It walks the anchor's threads; a broken knot draws it to tie it back ({@link BeyondRules#MEND_TICKS},
 * set back by every hit), and a player near its threads is struck and shoved toward the edge, which out here is the
 * real danger. It spins its own way through the air between threads, so nothing stops it but killing it. When its
 * anchor is cut it lets go and falls.
 */
public class ThreadTender extends Monster {
    private static final EntityDataAccessor<Boolean> MENDING = SynchedEntityData.defineId(ThreadTender.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LOOSE = SynchedEntityData.defineId(ThreadTender.class, EntityDataSerializers.BOOLEAN);

    private int anchor = -1;
    /** The knot it's tying (-1: none) and how far along. */
    private int knot = -1, progress;
    /** Where it's walking to while there's nothing to do, and until when. */
    @Nullable
    private Vec3 stroll;
    private int strollUntil, strikeReady;
    /** Client: blocks walked, for its legs. */
    private double walked, walkedO;

    public ThreadTender(EntityType<? extends ThreadTender> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
        xpReward = 10;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, BeyondRules.TENDER_DAMAGE)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MENDING, false);
        entityData.define(LOOSE, false);
    }

    public int anchor() {
        return anchor;
    }

    void bind(int anchor) {
        this.anchor = anchor;
    }

    public boolean mending() {
        return entityData.get(MENDING);
    }

    public boolean loose() {
        return entityData.get(LOOSE);
    }

    /** Its anchor was cut: it lets go of the thread and falls into the dark. */
    void letGo() {
        entityData.set(LOOSE, true);
        entityData.set(MENDING, false);
        knot = -1;
        setNoGravity(false);
        noPhysics = false;
    }

    /** Client: blocks walked by now, for the legs. */
    public double walked(float partial) {
        return Mth.lerp(partial, walkedO, walked);
    }

    @Override
    public void tick() {
        double x0 = getX(), y0 = getY(), z0 = getZ();
        super.tick();
        if (level().isClientSide) {
            walkedO = walked;
            double dx = getX() - x0, dy = getY() - y0, dz = getZ() - z0;
            walked += Math.sqrt(dx * dx + dy * dy + dz * dz);
        } else if (getY() < BeyondMap.FALL_Y) {
            discard();
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        if (loose()) return;
        if (anchor < 0 || anchor >= BeyondMap.ANCHORS || !Beyond.inside(level)) {
            discard();
            return;
        }
        BeyondState s = BeyondState.of(level.getServer());
        if (s.cut(anchor)) {
            letGo();
            return;
        }
        if (strikeReady > 0) strikeReady--;
        // tie a broken knot back first
        if (knot < 0 || (s.broken(anchor) & (1 << knot)) == 0) {
            knot = pickKnot(level, s);
            progress = 0;
        }
        Player prey = prey(level);
        if (knot >= 0 && (prey == null || distanceTo(prey) > 5)) {
            mend(level);
            return;
        }
        entityData.set(MENDING, false);
        if (prey != null) {
            hunt(prey);
            return;
        }
        walk(level);
    }

    /** A broken knot nobody else is tying. */
    private int pickKnot(ServerLevel level, BeyondState s) {
        int broken = s.broken(anchor);
        if (broken == 0) return -1;
        List<ThreadTender> others = level.getEntitiesOfClass(ThreadTender.class, Beyond.around(anchor, 64),
                t -> t != this && t.anchor == anchor && t.knot >= 0);
        for (int k = 0; k < BeyondMap.KNOTS; k++) {
            if ((broken & (1 << k)) == 0) continue;
            final int kk = k;
            if (others.stream().noneMatch(t -> t.knot == kk)) return k;
        }
        return -1;
    }

    private void mend(ServerLevel level) {
        int[] at = BeyondPlan.knot(anchor, knot);
        double[] dir = BeyondPlan.knotDir(anchor, knot);
        Vec3 spot = new Vec3(at[0] + 0.5 + dir[0] * 1.2, at[1] + dir[1] * 1.2, at[2] + 0.5 + dir[2] * 1.2);
        if (position().distanceTo(spot) > 1.2) {
            entityData.set(MENDING, false);
            go(spot, BeyondRules.TENDER_LEAP);
            face(new Vec3(at[0] + 0.5, at[1] + 0.5, at[2] + 0.5));
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        face(new Vec3(at[0] + 0.5, at[1] + 0.5, at[2] + 0.5));
        entityData.set(MENDING, true);
        if (++progress % 20 == 0)
            level.playSound(null, blockPosition(), SoundEvents.SCULK_VEIN_BREAK, SoundSource.HOSTILE, 1.0f, 0.6f + progress / (float) BeyondRules.MEND_TICKS);
        if (progress >= BeyondRules.MEND_TICKS) {
            Beyond.mended(level, anchor, knot);
            knot = -1;
            progress = 0;
            entityData.set(MENDING, false);
        }
    }

    /** The nearest player close to it and to its anchor's threads (it won't follow far from home). */
    @Nullable
    private Player prey(ServerLevel level) {
        int[] c = BeyondMap.anchor(anchor);
        Player p = level.getNearestPlayer(this, BeyondRules.TENDER_HUNT);
        if (p == null || p.isCreative() || p.isSpectator()) return null;
        double home = p.distanceToSqr(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
        return home > 96 * 96 ? null : p;
    }

    private void hunt(Player prey) {
        Vec3 to = prey.position().add(0, 0.2, 0);
        face(to);
        double d = distanceTo(prey);
        if (d > BeyondRules.TENDER_STRIKE) {
            go(to, BeyondRules.TENDER_LEAP);
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        if (strikeReady > 0) return;
        strikeReady = 30;
        swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (doHurtTarget(prey)) {
            // shoved off the thread: the fall is most of the danger
            Vec3 away = prey.position().subtract(position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-4) away = new Vec3(random.nextDouble() - 0.5, 0, random.nextDouble() - 0.5);
            away = away.normalize().scale(BeyondRules.TENDER_SHOVE);
            prey.push(away.x, 0.35, away.z);
            prey.hurtMarked = true;
            level().playSound(null, blockPosition(), ArchivistSounds.STRIKE, SoundSource.HOSTILE, 1.0f, 1.5f);
        }
    }

    /** Nothing to do: wander the anchor's threads near it. */
    private void walk(ServerLevel level) {
        if (stroll == null || tickCount > strollUntil || position().distanceTo(stroll) < 0.5) {
            List<int[]> near = near(anchor);
            if (near.isEmpty()) return;
            int[] v = near.get(random.nextInt(near.size()));
            stroll = new Vec3(v[0] + 0.5, v[1] + 1, v[2] + 0.5);
            strollUntil = tickCount + 200;
        }
        go(stroll, BeyondRules.TENDER_CRAWL);
        face(stroll);
    }

    private void go(Vec3 to, double speed) {
        Vec3 d = to.subtract(position());
        double l = d.length();
        setDeltaMovement(l <= speed ? d : d.scale(speed / l));
    }

    private void face(Vec3 to) {
        double dx = to.x - getX(), dz = to.z - getZ();
        if (dx * dx + dz * dz < 1e-4) return;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        setYRot(Mth.approachDegrees(getYRot(), yaw, 12f));
        yBodyRot = getYRot();
        yHeadRot = getYRot();
    }

    /** The blocks of an anchor's threads within 48 of it, for wandering. */
    private static final List<List<int[]>> NEAR = new ArrayList<>();

    static synchronized List<int[]> near(int anchor) {
        if (NEAR.isEmpty()) {
            for (int i = 0; i < BeyondMap.ANCHORS; i++) {
                int[] c = BeyondMap.anchor(i);
                List<int[]> l = new ArrayList<>();
                for (int[] v : BeyondPlan.threadBlocks(i)) {
                    double dx = v[0] - c[0], dy = v[1] - c[1], dz = v[2] - c[2];
                    if (dx * dx + dy * dy + dz * dz < 48 * 48 && v[1] < BeyondMap.WALL_TOP - 4) l.add(v);
                }
                NEAR.add(l);
            }
        }
        return NEAR.get(anchor);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && knot >= 0) progress = Math.max(0, progress - BeyondRules.MEND_SETBACK);
        return hit;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SCULK_CLICKING;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SCULK_SHRIEKER_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SCULK_SHRIEKER_BREAK;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Anchor", anchor);
        t.putBoolean("Loose", loose());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        anchor = t.contains("Anchor") ? t.getInt("Anchor") : -1;
        if (t.getBoolean("Loose")) letGo();
    }
}
