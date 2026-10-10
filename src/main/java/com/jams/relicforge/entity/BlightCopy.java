package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Hives;
import com.jams.relicforge.core.blight.works.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.EnumSet;
import java.util.UUID;

/**
 * A printed copy of a player who died in a territory (rf219; the Works design section 6 "Printed copies"): a Salvaged
 * body in their armour that walks the routes they walked, mines where they mined (it swings at the block and breaks
 * nothing) and stands where they stood ({@link Pattern}), round and round. It isn't pretending to be them and it
 * doesn't care that you recognise it: it never attacks and never looks for you. It comes apart when its Hive dies.
 */
public class BlightCopy extends PathfinderMob {
    private static final EntityDataAccessor<CompoundTag> WHO = SynchedEntityData.defineId(BlightCopy.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightCopy.class, EntityDataSerializers.INT);

    private long hive;
    private long[] route = new long[0];
    private byte[] flags = new byte[0];
    private int next, dwell;

    public BlightCopy(EntityType<? extends BlightCopy> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 14).add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.FOLLOW_RANGE, 48);
    }

    /** From an effigy (Name, Id, Armour, Route, Flags) and its Hive. */
    public void setup(CompoundTag effigy, long hive, int colour) {
        this.hive = hive;
        CompoundTag who = new CompoundTag();
        who.putString("Name", effigy.getString("Name"));
        if (effigy.hasUUID("Id")) who.putUUID("Id", effigy.getUUID("Id"));
        entityData.set(WHO, who);
        entityData.set(COLOUR, colour);
        ListTag armour = effigy.getList("Armour", Tag.TAG_COMPOUND);
        EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
        for (int i = 0; i < Math.min(4, armour.size()); i++) setItemSlot(slots[i], ItemStack.of(armour.getCompound(i)));
        route = effigy.getLongArray("Route");
        flags = effigy.getByteArray("Flags");
        for (byte f : flags) {
            if (f == Pattern.MINE) {
                setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
                break;
            }
        }
        setCustomName(Component.literal(who.getString("Name")));
        setCustomNameVisible(false);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(WHO, new CompoundTag());
        entityData.define(COLOUR, 0x46F0C8);
    }

    public UUID who() {
        CompoundTag t = entityData.get(WHO);
        return t.hasUUID("Id") ? t.getUUID("Id") : getUUID();
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    public long hive() {
        return hive;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Route());
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
    }

    /** Walks its route point by point, staying a while where they mined or stood; then round again. */
    private final class Route extends Goal {
        Route() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return route.length > 0;
        }

        @Override
        public void tick() {
            if (next >= route.length) next = 0;
            BlockPos to = BlockPos.of(route[next]);
            byte flag = next < flags.length ? flags[next] : Pattern.WALK;
            double reach = flag == Pattern.MINE ? 2.5 : 1.2;
            if (distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) > reach * reach) {
                if (getNavigation().isDone() || tickCount % 40 == 0) {
                    if (!getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0) && ++dwell > 200) {
                        dwell = 0;
                        next++; // can't get there: on to the next
                    }
                }
                return;
            }
            getNavigation().stop();
            if (flag == Pattern.MINE) {
                getLookControl().setLookAt(to.getX() + 0.5, to.getY() + 0.5, to.getZ() + 0.5);
                if (dwell % 6 == 0) swing(InteractionHand.MAIN_HAND);
                if (dwell % 6 == 0 && level() instanceof ServerLevel sl) {
                    BlockState s = sl.getBlockState(to);
                    if (!s.isAir()) {
                        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), to.getX() + 0.5, to.getY() + 0.5, to.getZ() + 0.5, 4, 0.25, 0.25, 0.25, 0.05);
                        sl.playSound(null, to, s.getSoundType().getHitSound(), SoundSource.HOSTILE, 0.5f, 0.6f);
                    }
                }
            }
            if (++dwell >= Pattern.dwell(flag)) {
                dwell = 0;
                next++;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl) || tickCount % 100 != 0) return;
        if (Hives.of(sl).byId(hive) == null) {
            sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.01);
            sl.playSound(null, blockPosition(), SoundEvents.SCULK_CATALYST_BREAK, SoundSource.HOSTILE, 0.8f, 0.7f);
            discard();
        }
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putLong("Hive", hive);
        tag.put("Who", entityData.get(WHO));
        tag.putInt("Colour", colour());
        tag.putLongArray("Route", route);
        tag.putByteArray("Flags", flags);
        tag.putInt("Next", next);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        hive = tag.getLong("Hive");
        entityData.set(WHO, tag.getCompound("Who"));
        if (tag.contains("Colour")) entityData.set(COLOUR, tag.getInt("Colour"));
        route = tag.getLongArray("Route");
        flags = tag.getByteArray("Flags");
        next = tag.getInt("Next");
    }
}
