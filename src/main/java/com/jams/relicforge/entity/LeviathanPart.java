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

/**
 * A hitbox over one of the Leviathan's links, or its head (Abyss step 5), laid where its link is each tick on both
 * sides (the client's picks what you aim at). Blows land on the Leviathan through {@link Leviathan#hurtPart}.
 */
public class LeviathanPart extends PartEntity<Leviathan> {
    /** Which link it's over (0 the first), or {@link #HEAD}. */
    public static final int HEAD = -1;
    private final int link;
    /** Whether it's over a link of this body (a shorter body leaves its last slots parked). */
    private boolean live;

    public LeviathanPart(Leviathan parent, int link) {
        super(parent);
        this.link = link;
        this.noPhysics = true;
    }

    public int link() {
        return link;
    }

    public boolean live() {
        return live;
    }

    void place(AABB box) {
        live = true;
        setPosRaw((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
        setBoundingBox(box);
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
    }

    /** Out of use: shrunk to a point at {@code at} (its head), where nothing picks or meets it. */
    void park(net.minecraft.world.phys.Vec3 at) {
        place(new AABB(at, at));
        live = false;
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
        return live && getParent().isAlive();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return live && !isInvulnerableTo(source) && getParent().hurtPart(link, source, amount);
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
