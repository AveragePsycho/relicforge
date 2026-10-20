package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.setpieces.FontMote;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * One of ring one's white blood cells (blight/archivist-inside-design.md I4A, I6A): hijacked by the Blight (pale tissue
 * under its blue lattice) unless its spawner was cleansed, when it's {@link #gold} and the Archivist's own again. A
 * blighted cell goes for players (the Marked first) and for gold cells; a gold cell ignores players and goes for the
 * blighted. Blighted cells crowd round the Font wells and drink from them (I8A). Each is tagged with the district and
 * spawner it came from ({@link CellSpawning}), with ring two's desk ({@link StacksSpawning}), or with ring three's quill
 * rack ({@link ScriptoriumSpawning}); ring one's spawning takes it away when nobody's near, on any ring. On ring three, a
 * cell standing in a district whose seal is poured is {@link #weakened}: it takes more and deals less ({@link CellEvents}).
 */
public abstract class Cell extends Monster {
    private static final EntityDataAccessor<Boolean> GOLD = SynchedEntityData.defineId(Cell.class, EntityDataSerializers.BOOLEAN);

    /** The district and spawner (its feature id) it came from: -1 for one summoned by hand. */
    private int district = -1, spawner = -1;
    /**
     * Ring two's copying desk (its feature id in StacksPlan) it came from, -1 for none. Kept apart from {@link #spawner}:
     * feature ids repeat between the rings, and ring one's code looks its spawner up in ring one's plan.
     */
    private int desk = -1;
    /** Ring three's quill rack (its feature id in ScriptoriumPlan) it came from, -1 for none; kept apart as the desk is. */
    private int rack = -1;
    /** Server side: whether it stands in one of ring three's sealed districts (looked at again every second). */
    private boolean weak;

    protected Cell(EntityType<? extends Cell> type, Level level) {
        super(type, level);
        xpReward = 3;
    }

    public abstract CellMix.Kind kind();

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(GOLD, false);
    }

    public boolean gold() {
        return entityData.get(GOLD);
    }

    /** Client side only: its pose (see {@link #posing}) eased 0..1 for the renderer, this tick and last. */
    private float pose, poseO;

    /** Whether it's in its kind's pose: an Engulfer holding someone, a Lancer lunging, a Mender latched, a Scribe writing. */
    protected boolean posing() {
        return false;
    }

    /** How far into its pose it is (0..1), eased, between ticks. */
    public float pose(float partial) {
        return poseO + (pose - poseO) * partial;
    }

    /**
     * Client side only: how far it has walked forward (backing up runs it back), as BlightConstruct keeps it, so the
     * renderer's planted feet step with the ground it covers and never slide. Wrapped by a whole number of every
     * cell's stride.
     */
    private float strode, strodeO;

    public static final float STRIDE_WRAP = 120;

    public float strode(float partial) {
        return strodeO + (strode - strodeO) * partial;
    }

    /** How fast it eases into its pose each tick (a lunge snaps, the rest settle). */
    protected float poseRate() {
        return 0.25f;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            poseO = pose;
            pose += ((posing() ? 1 : 0) - pose) * poseRate();
            double a = Math.toRadians(yBodyRot), dx = getX() - xo, dz = getZ() - zo;
            float moved = Math.hypot(dx, dz) > 2 ? 0 : (float) (dx * -Math.sin(a) + dz * Math.cos(a));
            strodeO = strode;
            strode += moved;
            if (Math.abs(strode) > 1e4) {
                float k = (float) Math.rint(strode / STRIDE_WRAP) * STRIDE_WRAP;
                strode -= k;
                strodeO -= k;
            }
        }
    }

    /** Turns gold (its spawner cleansed) or back: it drops whatever it was after, as that changes. */
    public void setGold(boolean gold) {
        if (gold == gold()) return;
        entityData.set(GOLD, gold);
        setTarget(null);
        setLastHurtByMob(null);
    }

    public int district() {
        return district;
    }

    public int spawner() {
        return spawner;
    }

    void tag(int district, int spawner) {
        this.district = district;
        this.spawner = spawner;
    }

    public int desk() {
        return desk;
    }

    /** Tags it as one of ring two's, from desk {@code desk} of district {@code district} (it has no ring one spawner). */
    void tagDesk(int district, int desk) {
        this.district = district;
        this.spawner = -1;
        this.desk = desk;
    }

    public int rack() {
        return rack;
    }

    /** Tags it as one of ring three's, from quill rack {@code rack} of district {@code district}. */
    void tagRack(int district, int rack) {
        this.district = district;
        this.spawner = -1;
        this.desk = -1;
        this.rack = rack;
    }

    /** Whether it stands in a district of ring three whose seal is poured: it takes more and deals less there. */
    public boolean weakened() {
        return weak && !gold();
    }

    /** Its spawner, where it stands round the ring nearest this cell; null if it has none. */
    @Nullable
    protected Vec3 home() {
        Feature f = spawner < 0 ? null : RingPlan.byId(spawner);
        if (f == null || f.kind() != Kind.SPAWNER) return null;
        return new Vec3(Inside.nearestCopy(f.r() + 0.5, getX()), RingPlan.FLOOR + 1, f.z() + 0.5);
    }

    /** Whether it would go for {@code e}: blighted cells for players and gold cells; gold cells for blighted ones. */
    public boolean foe(LivingEntity e) {
        if (e == null || !e.isAlive() || e == this) return false;
        if (e instanceof Cell c) return c.gold() != gold();
        // gold cells sent into the Heart's chamber (H5A) go for its tendrils and, once it's fallen, for it
        if (gold()) return e instanceof com.jams.relicforge.archivist.inside.heart.HeartTendril
                || e instanceof com.jams.relicforge.archivist.inside.heart.TheHeart h && !h.caged();
        return e instanceof Player p && !p.isCreative() && !p.isSpectator();
    }

    /** How far it notices a foe (Lancers see the Marked from much further). */
    protected double noticeRange(LivingEntity e) {
        return marked(e) ? 40 : 24;
    }

    public static boolean marked(LivingEntity e) {
        return e instanceof ServerPlayer p && Inside.in(p.level()) && Inside.marked(p);
    }

    /** How much nearer a Marked player counts when it picks its foe (a Marker's work is the unmarked: less than 0). */
    protected double markedPull() {
        return 24;
    }

    /** The best foe in reach: the nearest, with the Marked counted as much nearer (everything goes for the marked). */
    @Nullable
    protected LivingEntity pickFoe() {
        double reach = 64;
        AABB box = getBoundingBox().inflate(reach, 16, reach);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box, this::foe)) {
            double d = distanceTo(e);
            if (d > noticeRange(e)) continue;
            double score = d - (marked(e) ? markedPull() : 0) + (e instanceof Cell ? 4 : 0);
            if (score < bestScore && hasLineOfSight(e)) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    @Override
    public boolean canAttack(LivingEntity e) {
        return super.canAttack(e) && foe(e);
    }

    @Override
    public void setTarget(@Nullable LivingEntity e) {
        super.setTarget(e != null && !foe(e) ? null : e);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (getTarget() != null && !foe(getTarget())) setTarget(null);
        if (!gold() && getTarget() == null && tickCount % 20 == 0 && level() instanceof ServerLevel level && Inside.in(level)) drink(level);
        if (tickCount % 20 == 0 && level() instanceof ServerLevel level) weak = Inside.in(level) && ScriptoriumSpawning.sealedAt(level.getServer(), getX(), getZ());
        // weakened, it sheds flakes of the seal's wax: a sign it's struck through
        if (weakened() && tickCount % 8 == 0 && level() instanceof ServerLevel level)
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.WHITE_ASH, getX(), getY() + getBbHeight() * 0.6, getZ(),
                    4, getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0.01);
    }

    /** Idle by a well: it drinks from it, a little, while a few others are at it too (I8A). */
    private void drink(ServerLevel level) {
        Feature w = nearWell(RingPlan.WELL_R + 4);
        if (w != null && CellSpawning.mayDrink(w)) {
            Inside.drainWell(level.getServer(), w.district(), w.index(), InsideRules.DRINK / 4);
            if (random.nextInt(4) == 0) level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                    getX(), getY() + getBbHeight() * 0.5, getZ(), 2, 0.3, 0.3, 0.3, 0.01);
        }
    }

    /** The well within {@code reach} of it by the ring, if any. */
    @Nullable
    protected Feature nearWell(double reach) {
        for (Feature f : RingPlan.features(Kind.WELL)) {
            double x = Inside.nearestCopy(f.r() + 0.5, getX());
            if (Math.hypot(x - getX(), f.z() + 0.5 - getZ()) <= reach) return f;
        }
        return null;
    }

    /** Where to go to drink: the nearest well within {@code reach}, at its copy nearest this cell. */
    @Nullable
    protected Vec3 wellSpot(double reach) {
        Vec3 best = null;
        double bestD = reach;
        for (Feature f : RingPlan.features(Kind.WELL)) {
            double x = Inside.nearestCopy(f.r() + 0.5, getX());
            double d = Math.hypot(x - getX(), f.z() + 0.5 - getZ());
            if (d < bestD) {
                bestD = d;
                double a = random.nextDouble() * Math.PI * 2, rr = RingPlan.WELL_R + 1 + random.nextDouble() * 2;
                best = new Vec3(x + Math.cos(a) * rr, RingPlan.FLOOR + 1, f.z() + 0.5 + Math.sin(a) * rr);
            }
        }
        return best;
    }

    /** Killed by a player, a blighted cell sometimes leaves a small mote of Font (I8A). */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level && !gold() && source.getEntity() instanceof Player && random.nextInt(3) == 0)
            FontMote.share(level, getX(), getY() + 0.5, getZ(), (float) (InsideRules.MOTE * 0.3));
    }

    /** Ring one's spawning takes cells away when nobody's near, by the ring (vanilla's distance doesn't know the seam). */
    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SLIME_SQUISH_SMALL;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_HURT_SMALL;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SLIME_DEATH_SMALL;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putBoolean("Gold", gold());
        t.putInt("District", district);
        t.putInt("Spawner", spawner);
        t.putInt("Desk", desk);
        t.putInt("Rack", rack);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(GOLD, t.getBoolean("Gold"));
        district = t.contains("District") ? t.getInt("District") : -1;
        spawner = t.contains("Spawner") ? t.getInt("Spawner") : -1;
        desk = t.contains("Desk") ? t.getInt("Desk") : -1;
        rack = t.contains("Rack") ? t.getInt("Rack") : -1;
    }

    /** Picks its foe every half second by {@link #pickFoe}, and keeps it while it's a foe in reach. */
    protected static class FoeGoal extends TargetGoal {
        private final Cell cell;
        @Nullable
        private LivingEntity next;

        public FoeGoal(Cell cell) {
            super(cell, false);
            this.cell = cell;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            // goals are only looked at every other tick: a roll, not the clock, so every cell gets its turn
            if (cell.getRandom().nextInt(5) != 0) return false;
            next = cell.pickFoe();
            return next != null;
        }

        @Override
        public void start() {
            cell.setTarget(next);
            super.start();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = cell.getTarget();
            if (t == null || !cell.foe(t) || cell.distanceTo(t) > cell.noticeRange(t) * 1.5) return false;
            // a Marked player near enough pulls it off whatever else it was after
            if (cell.getRandom().nextInt(10) == 0 && cell.markedPull() > 0 && !marked(t)) {
                LivingEntity better = cell.pickFoe();
                if (better != null && better != t && marked(better)) cell.setTarget(better);
            }
            return true;
        }

        @Override
        protected double getFollowDistance() {
            return 64;
        }
    }

    /** Idle, a blighted cell wanders over to the nearest well and crowds round it. */
    protected static class WellGoal extends net.minecraft.world.entity.ai.goal.Goal {
        private final Cell cell;
        private final double speed;
        @Nullable
        private Vec3 spot;

        public WellGoal(Cell cell, double speed) {
            this.cell = cell;
            this.speed = speed;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (cell.gold() || cell.getTarget() != null || cell.getRandom().nextInt(80) != 0 || !Inside.in(cell.level())) return false;
            if (cell.nearWell(RingPlan.WELL_R + 3) != null) return false;
            spot = cell.wellSpot(40);
            return spot != null;
        }

        @Override
        public void start() {
            cell.getNavigation().moveTo(spot.x, spot.y, spot.z, speed);
        }

        @Override
        public boolean canContinueToUse() {
            return cell.getTarget() == null && !cell.getNavigation().isDone();
        }
    }
}
