package com.jams.relicforge.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;

/** A hitbox over one of a Hegemon's parts (which part changes as its pose does). Placed by the Hegemon each tick. */
public class HegemonPartEntity extends PartEntity<BlightHegemon> {
    /** The genome part it's over, or -1 when the Hegemon doesn't need it. */
    private int index = -1;

    public HegemonPartEntity(BlightHegemon parent) {
        super(parent);
        this.noPhysics = true;
    }

    public int index() {
        return index;
    }

    void place(int index, AABB box) {
        this.index = index;
        setPosRaw((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
        setBoundingBox(box);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
    }

    @Override
    protected AABB makeBoundingBox() {
        return getBoundingBox();
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean isPickable() {
        return index >= 0 && getParent().isAlive();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return index >= 0 && !isInvulnerableTo(source) && getParent().hurtPart(index, source, amount);
    }

    @Override
    public boolean is(Entity other) {
        return this == other || getParent() == other;
    }

    @Override
    @Nullable
    public ItemStack getPickResult() {
        return getParent().getPickResult();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        AABB b = getBoundingBox();
        return EntityDimensions.scalable((float) Math.max(b.getXsize(), b.getZsize()), (float) b.getYsize());
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
