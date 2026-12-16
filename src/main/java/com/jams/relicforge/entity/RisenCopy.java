package com.jams.relicforge.entity;

import com.jams.relicforge.bloom.RisenCopies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * What the Bloom raises from a player who died infected in a city (outbreak thread A, sheet approved by Jams 2026-12-15):
 * their own skin and armour look, mould over it and clouded eyes, the growths of the strain where they died at Rooted.
 * It carries nothing (its armour is only a look: nothing drops) and stays in the city like any Bloomed. The infection
 * thread decides when one rises and what killing your own does ({@link RisenCopies}).
 */
public class RisenCopy extends Monster implements com.jams.relicforge.bloom.moves.BloomBody {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(RisenCopy.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(RisenCopy.class, EntityDataSerializers.STRING);
    /** The kind (strain, biome; always Rooted) as a stamped seed's top byte, split in two ints (no long serializer). */
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(RisenCopy.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SLIM = SynchedEntityData.defineId(RisenCopy.class, EntityDataSerializers.BOOLEAN);

    public RisenCopy(EntityType<? extends RisenCopy> type, Level level) {
        super(type, level);
        xpReward = 10;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 26).add(Attributes.MOVEMENT_SPEED, 0.245)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(OWNER, Optional.empty());
        entityData.define(NAME, "");
        entityData.define(KIND, 0);
        entityData.define(SLIM, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // E8 A: the Rooted move of the strain whose district it rose in, beside its weapon habit.
        goalSelector.addGoal(1, moves().goal());
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** Makes it the copy of {@code dead}, grown as {@code kind}'s strain and biome (always Rooted), before it's in the world. */
    public void copyOf(ServerPlayer dead, BloomKind kind, boolean slim) {
        entityData.set(OWNER, Optional.of(dead.getUUID()));
        entityData.set(NAME, dead.getGameProfile().getName());
        entityData.set(SLIM, slim);
        setKind(new BloomKind(kind.strain(), 2, kind.biome()));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.ARMOR) continue;
            ItemStack worn = dead.getItemBySlot(slot);
            if (worn.isEmpty()) continue;
            // Only the look: no enchantments, nothing to drop.
            setItemSlot(slot, new ItemStack(worn.getItem()));
            setDropChance(slot, 0);
        }
        setPersistenceRequired();
    }

    private void setKind(BloomKind kind) {
        entityData.set(KIND, (int) (kind.stamp(0) >>> 56));
        BloomStats s = BloomStats.of(kind);
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        base(Attributes.FOLLOW_RANGE, s.follow());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        setHealth(getMaxHealth());
    }

    private void base(net.minecraft.world.entity.ai.attributes.Attribute a, double v) {
        AttributeInstance i = getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    /** Which season it rose in (bloom.RisenCopies: an older season's copy doesn't come back). */
    private int epoch;

    public int epoch() {
        return epoch;
    }

    public void setEpoch(int epoch) {
        this.epoch = epoch;
    }

    // --- its move (outbreak thread E, E8 A) ---------------------------------------------------------------------------

    @javax.annotation.Nullable
    private com.jams.relicforge.bloom.moves.BloomMoveSet moves;

    public com.jams.relicforge.bloom.moves.BloomMoveSet moves() {
        if (moves == null) moves = new com.jams.relicforge.bloom.moves.BloomMoveSet(this,
                m -> m.strain != null && m.stage == 2 && m.strain == kind().strain());
        return moves;
    }

    @Override
    public com.jams.relicforge.core.bloom.BloomMoves.Body moveBody() {
        int[] start = com.jams.relicforge.core.infected.BloomGrowths.grown(kind());
        return com.jams.relicforge.core.bloom.BloomMoves.Body.whole(start[0], start[1]);
    }

    @Override
    public int grownArms() {
        var s = kind().strain();
        return s == com.jams.relicforge.core.infected.BloomStrain.BULWARK || s == com.jams.relicforge.core.infected.BloomStrain.QUILLGUNNER ? 1 : 0;
    }

    @Override
    public double rangeScale() {
        return 1;
    }

    @Override
    public void showMove(@javax.annotation.Nullable com.jams.relicforge.core.facsimile.FacsimileKit.Move pose,
                         com.jams.relicforge.core.facsimile.FacsimileKit.Phase phase) {
        // A player's shape has no Facsimile poses: its tells are its sounds and growths.
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide()) amount = moves().hurt(source, amount);
        return super.hurt(source, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) moves().tick();
        // (A copy's own pace: by its id, as it has no body seed.)
        BloomedFacsimile.pace(this, getUUID().getLeastSignificantBits());
    }

    public BloomKind kind() {
        return BloomKind.of((long) entityData.get(KIND) << 56);
    }

    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    public String ownerName() {
        return entityData.get(NAME);
    }

    /** Whether the player it copies wore the slim (three-pixel arm) model. */
    public boolean slim() {
        return entityData.get(SLIM);
    }

    @Override
    protected Component getTypeName() {
        String name = ownerName();
        return name.isEmpty() ? super.getTypeName() : Component.translatable("entity.relicforge.risen_copy.of", name);
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide()) moves().died(source);
        super.die(source);
        if (!level().isClientSide() && source.getEntity() instanceof ServerPlayer killer
                && owner().map(killer.getUUID()::equals).orElse(false)) {
            RisenCopies.KILLED_BY_OWNER.accept(killer, this);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        owner().ifPresent(u -> tag.putUUID("Owner", u));
        tag.putString("OwnerName", ownerName());
        tag.putInt("Kind", entityData.get(KIND));
        tag.putBoolean("Slim", slim());
        tag.putInt("Epoch", epoch);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        entityData.set(NAME, tag.getString("OwnerName"));
        entityData.set(KIND, tag.getInt("Kind"));
        entityData.set(SLIM, tag.getBoolean("Slim"));
        epoch = tag.getInt("Epoch");
    }
}
