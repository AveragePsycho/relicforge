package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Tenders;
import com.jams.relicforge.core.blight.works.Tender;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Tender (rf211; part 4, the Works, step 3; project file blight/blight-works-design.md section 8): one of the Hive's
 * hands, half a block across, unfolded out of a sleeper panel in its walls. It walks on walls the way a spider does,
 * steps on the Hive's beat, and folds back into the nearest Blight wall when its work is done. Its kind is its tool;
 * what it does is driven by {@link Tenders} (the Hive hands out the work) and its own task here.
 */
public class BlightTender extends PathfinderMob {
    private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> ARMS = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.INT);
    /** When its fold began (the level's time) and which way: 1 unfolding out of a wall, -1 folding into one, 0 neither. */
    private static final EntityDataAccessor<Integer> FOLD_AT = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> FOLD = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    /** The face of the wall it folds out of or into (pointing out of the wall). */
    private static final EntityDataAccessor<Byte> FACE = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<ItemStack> CARRY = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.ITEM_STACK);
    /** Working its tool (mending, striking, sealing), 0 to 1 in 20ths. */
    private static final EntityDataAccessor<Byte> ACT = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> FLAGS = SynchedEntityData.defineId(BlightTender.class, EntityDataSerializers.BYTE);
    private static final int CLIMB = 1, CLING = 2;

    /** Its Hive. */
    public long hive;
    /** What it is doing (server; see {@link Tenders}). */
    public final Tenders.Task task = new Tenders.Task();
    /** Ticks with nothing to do, ticks it has worked its task, ticks its way has been blocked. */
    public int idle, worked, stuck;
    /** The socket it came out of and folds back into when its work is done (rf222); null for one printed or rebuilt. */
    public BlockPos home;
    /** A Crucible's Tender (rf263): the hall it serves (-1: a Hive's), and for a Mender the conduit it mends. */
    public int crucible = -1, conduit = -1;
    /** What it carries beyond the item (a creature's remains: its kind and the food in it). */
    public String remains = "";
    public int remainsFood;

    public BlightTender(EntityType<? extends BlightTender> type, Level level) {
        super(type, level);
        xpReward = 1;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 2)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(KIND, (byte) 0);
        entityData.define(ARMS, (byte) 6);
        entityData.define(COLOUR, 0x46F0C8);
        entityData.define(FOLD_AT, 0);
        entityData.define(FOLD, (byte) 0);
        entityData.define(FACE, (byte) Direction.UP.get3DDataValue());
        entityData.define(CARRY, ItemStack.EMPTY);
        entityData.define(ACT, (byte) 0);
        entityData.define(FLAGS, (byte) 0);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new TenderNavigation(this, level);
    }

    /** Sets it up as a Tender of a Hive, folded in the wall whose face points {@code face}, starting to unfold. */
    public void setup(Tender.Kind kind, int arms, int colour, long hive, Direction face) {
        entityData.set(KIND, (byte) kind.ordinal());
        entityData.set(ARMS, (byte) Math.max(3, Math.min(7, arms)));
        entityData.set(COLOUR, colour);
        entityData.set(FACE, (byte) face.get3DDataValue());
        this.hive = hive;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(kind.health);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(Math.max(0.01, kind.speed));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(kind.damage);
        setHealth(kind.health);
        fold(1);
        if (kind == Tender.Kind.SEER || face == Direction.DOWN) flag(CLING, kind == Tender.Kind.SEER);
    }

    public Tender.Kind kind() {
        return Tender.Kind.byId(entityData.get(KIND));
    }

    public int arms() {
        return entityData.get(ARMS);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    public Direction face() {
        return Direction.from3DDataValue(entityData.get(FACE));
    }

    public void face(Direction d) {
        entityData.set(FACE, (byte) d.get3DDataValue());
    }

    public ItemStack carried() {
        return entityData.get(CARRY);
    }

    public void carry(ItemStack s) {
        entityData.set(CARRY, s.copy());
    }

    public float act() {
        return entityData.get(ACT) / 20f;
    }

    public void act(float a) {
        entityData.set(ACT, (byte) Math.round(Math.max(0, Math.min(1, a)) * 20));
    }

    public boolean clinging() {
        return flag(CLING);
    }

    private boolean flag(int f) {
        return (entityData.get(FLAGS) & f) != 0;
    }

    private void flag(int f, boolean on) {
        byte b = entityData.get(FLAGS);
        entityData.set(FLAGS, (byte) (on ? b | f : b & ~f));
    }

    /** Starts folding out of (1) or into (-1) its wall. */
    public void fold(int dir) {
        entityData.set(FOLD, (byte) dir);
        entityData.set(FOLD_AT, (int) level().getGameTime());
    }

    public int folding() {
        return entityData.get(FOLD);
    }

    /** How far it is unfolded out of its wall now (0 in it, 1 standing). */
    public float unfold(float partial) {
        int dir = entityData.get(FOLD);
        float t = Math.max(0, Math.min(1, ((level().getGameTime() - entityData.get(FOLD_AT)) + partial) / Tender.UNFOLD));
        return dir > 0 ? t : dir < 0 ? 1 - t : 1;
    }

    /** Whether a fold or unfold has run its course. */
    public boolean foldDone() {
        return level().getGameTime() - entityData.get(FOLD_AT) >= Tender.UNFOLD;
    }

    @Override
    public boolean onClimbable() {
        return flag(CLIMB);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) flag(CLIMB, horizontalCollision && !clinging());
        // rf329: its legs step on the ground it covers (backing up steps back); on a wall or ceiling, any way it goes.
        double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo, a = Math.toRadians(yBodyRot);
        double moved = Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 2 ? 0
                : clinging() ? Math.sqrt(dx * dx + dy * dy + dz * dz) : dx * -Math.sin(a) + dz * Math.cos(a);
        strodeO = strode;
        paceO = pace;
        strode += moved;
        pace += (Math.min(1, Math.abs(moved) / 0.03) - pace) * 0.3;
        if (Math.abs(strode) > 1e4) {
            double k = Math.rint(strode / Tender.TENDER_CYCLE) * Tender.TENDER_CYCLE;
            strode -= k;
            strodeO -= k;
        }
    }

    /** How far it has walked and how fully it strides (0-1, eased): its legs' cycle. */
    private double strode, strodeO, pace, paceO;

    /** Its legs' cycle at {@code partial}, in radians: a whole turn per {@link Tender#TENDER_CYCLE} walked. */
    public double walkPhase(float partial) {
        return (strodeO + (strode - strodeO) * partial) * 2 * Math.PI / Tender.TENDER_CYCLE;
    }

    public double stride(float partial) {
        return paceO + (pace - paceO) * partial;
    }

    @Override
    public void aiStep() {
        if (clinging()) {
            setDeltaMovement(Vec3.ZERO);
            setNoGravity(true);
        }
        super.aiStep();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (level() instanceof ServerLevel sl) Tenders.think(sl, this);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && level() instanceof ServerLevel sl && source.getEntity() instanceof Player p) Tenders.struck(sl, this, p);
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel sl) Tenders.died(sl, this);
        super.die(source);
    }

    @Override
    public boolean isPushable() {
        return !clinging();
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    public MobType getMobType() {
        return MobType.ARTHROPOD;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.METAL_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SCULK_SHRIEKER_BREAK;
    }

    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        // It clicks on the beat, not on every step (Tenders.think).
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("Kind", entityData.get(KIND));
        tag.putByte("Arms", entityData.get(ARMS));
        tag.putInt("Colour", colour());
        tag.putLong("Hive", hive);
        tag.putBoolean("Cling", clinging());
        if (!carried().isEmpty()) tag.put("Carry", carried().save(new CompoundTag()));
        tag.putString("Remains", remains);
        tag.putInt("RemainsFood", remainsFood);
        if (home != null) tag.putLong("Home", home.asLong());
        if (crucible >= 0) {
            tag.putInt("Crucible", crucible);
            tag.putInt("Conduit", conduit);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(KIND, tag.getByte("Kind"));
        entityData.set(ARMS, tag.contains("Arms") ? tag.getByte("Arms") : 6);
        entityData.set(COLOUR, tag.getInt("Colour"));
        hive = tag.getLong("Hive");
        flag(CLING, tag.getBoolean("Cling"));
        if (tag.contains("Carry")) carry(ItemStack.of(tag.getCompound("Carry")));
        remains = tag.getString("Remains");
        remainsFood = tag.getInt("RemainsFood");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        crucible = tag.contains("Crucible") ? tag.getInt("Crucible") : -1;
        conduit = tag.contains("Conduit") ? tag.getInt("Conduit") : -1;
        entityData.set(FOLD, (byte) 0);
    }

    /** Whether it would go for {@code e} (Lancets only, and never the Blight's own). */
    public boolean hostileTo(LivingEntity e) {
        return kind() == Tender.Kind.LANCET && e instanceof Player p && !p.isCreative() && !p.isSpectator();
    }
}
