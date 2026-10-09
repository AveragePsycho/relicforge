package com.jams.relicforge.entity;

import com.jams.relicforge.core.blight.Sovereign;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;

/** One part of a Sovereign you can hit: a leg, its trunk or its heart. Placed by the Sovereign each tick. */
public class SovereignPart extends PartEntity<BlightSovereign> {
    public final Sovereign.Part part;

    public SovereignPart(BlightSovereign parent, Sovereign.Part part) {
        super(parent);
        this.part = part;
        this.noPhysics = true;
    }

    void place(AABB box) {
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
        return getParent().isAlive();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return !isInvulnerableTo(source) && getParent().hurtPart(part, source, amount);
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
