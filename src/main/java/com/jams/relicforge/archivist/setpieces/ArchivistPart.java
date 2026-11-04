package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistSounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * A near part of the Archivist (design 6.2: "the near parts are real ... entities with part HP"): a blighted arm's wrist
 * on the ground, a thread-seam across a finger's joint, a pinned limb's tip, something climbing the wall, a sealed eye
 * on one of its rings, the Heart, or one of the eyes on its face that come into reach while it leans in. Each is a living thing so swords, arrows and relics all land on it; it never moves itself
 * ({@link SetPieces} places it), takes no knockback, effects or falls, and is only hurt while the set piece lets it be
 * ({@link #vulnerable}). Drawn by {@code client.archivist.setpieces.PartRenderer}.
 */
public class ArchivistPart extends LivingEntity {
    public static final int WRIST = 0, SEAM = 1, LIMB = 2, CLIMBER = 3, EYE = 4, HEART = 5, SOCKET = 6;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ArchivistPart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> INDEX = SynchedEntityData.defineId(ArchivistPart.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> OPEN = SynchedEntityData.defineId(ArchivistPart.class, EntityDataSerializers.BOOLEAN);
    /** For a wrist: whether someone Ascended has hold of it; for a limb: whether it is freed (still, turning on the others). */
    private static final EntityDataAccessor<Boolean> HELD = SynchedEntityData.defineId(ArchivistPart.class, EntityDataSerializers.BOOLEAN);

    public ArchivistPart(EntityType<? extends ArchivistPart> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, 100).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.ARMOR, 4);
    }

    /** Makes it the {@code index}th part of kind {@code kind}, with {@code health}. */
    public ArchivistPart setup(int kind, int index, float health) {
        entityData.set(KIND, kind);
        entityData.set(INDEX, index);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        setHealth(health);
        refreshDimensions();
        return this;
    }

    public int kind() {
        return entityData.get(KIND);
    }

    public int index() {
        return entityData.get(INDEX);
    }

    public boolean vulnerable() {
        return entityData.get(OPEN);
    }

    public void setVulnerable(boolean v) {
        if (v != vulnerable()) entityData.set(OPEN, v);
    }

    public boolean held() {
        return entityData.get(HELD);
    }

    public void setHeld(boolean v) {
        if (v != held()) entityData.set(HELD, v);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(KIND, SEAM);
        entityData.define(INDEX, 0);
        entityData.define(OPEN, false);
        entityData.define(HELD, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (KIND.equals(key)) refreshDimensions();
    }

    /** How big each kind is: a wrist like a house, seams a man's height, the Heart the size of a keep. */
    public static EntityDimensions size(int kind) {
        return switch (kind) {
            case WRIST -> EntityDimensions.fixed(9, 7);
            case SEAM -> EntityDimensions.fixed(2.4f, 2.4f);
            case LIMB -> EntityDimensions.fixed(10, 14);
            case CLIMBER -> EntityDimensions.fixed(2.6f, 2.6f);
            case EYE -> EntityDimensions.fixed(5, 4);
            case HEART -> EntityDimensions.fixed(16, 16);
            case SOCKET -> EntityDimensions.fixed(12, 9);
            default -> EntityDimensions.fixed(2, 2);
        };
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return size(kind());
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = getBoundingBox();
        // a pinned limb hangs from the sky; a wrist's arm runs up to it
        return kind() == LIMB || kind() == WRIST ? box.expandTowards(0, 200, 0).inflate(40, 0, 40) : box.inflate(2);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 1024 * 1024;
    }

    // ---- being hurt -----------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || isDeadOrDying()) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount); // /kill
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.FALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.CRAMMING)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.STARVE) || source.is(DamageTypes.FELL_OUT_OF_WORLD)) return false;
        Player by = source.getEntity() instanceof Player p ? p : null;
        if (!vulnerable()) {
            if (by != null && tickCount % 10 == 0) {
                level().playSound(null, getX(), getY() + getBbHeight() / 2, getZ(), ArchivistSounds.WARD, SoundSource.HOSTILE, 1.4f, 0.5f);
                if (by instanceof ServerPlayer sp) SetPieces.closed(sp, this);
            }
            if (source.getDirectEntity() instanceof Projectile pr) pr.discard();
            return false;
        }
        boolean hit = super.hurt(source, amount * SetPieces.takes(this));
        if (hit && by instanceof ServerPlayer sp) SetPieces.tookPart(sp);
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel sl) SetPieces.partDied(sl, this);
    }

    @Override
    protected void tickDeath() {
        // goes at once: the set piece shows its own breaking
        if (!level().isClientSide && !isRemoved()) remove(RemovalReason.KILLED);
    }

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity other) {}

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public void travel(net.minecraft.world.phys.Vec3 v) {
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }

    // ---- what a LivingEntity must have ----------------------------------------------------------------------------

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("PartKind", kind());
        t.putInt("PartIndex", index());
        t.putBoolean("PartOpen", vulnerable());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(KIND, t.getInt("PartKind"));
        entityData.set(INDEX, t.getInt("PartIndex"));
        entityData.set(OPEN, t.getBoolean("PartOpen"));
        refreshDimensions();
    }
}
