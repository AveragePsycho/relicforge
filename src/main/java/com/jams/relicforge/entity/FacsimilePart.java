package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.HitParts;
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
 * One piece of a Facsimile you can hit (a head, an arm, a leg, a trunk segment: core.facsimile.HitParts).
 * Its box is set by the Facsimile each tick, where that piece of its body is; a blow on it is a blow
 * on the Facsimile. A slot with no piece in it has no box and can't be hit.
 */
public class FacsimilePart extends PartEntity<Facsimile> {
    @Nullable
    private HitParts.Piece piece;

    /** Which of the Facsimile's pieces this box is (core.facsimile.HitParts order; gore's limb index). */
    final int slot;

    public FacsimilePart(Facsimile parent) {
        this(parent, -1);
    }

    public FacsimilePart(Facsimile parent, int slot) {
        super(parent);
        this.slot = slot;
        this.noPhysics = true;
    }

    /** Which piece this is, or null while the slot is empty. */
    @Nullable
    public HitParts.Piece piece() {
        return piece;
    }

    /** Puts the piece where it is now (null: the slot is empty). */
    void place(@Nullable HitParts.Piece piece, @Nullable AABB box) {
        Facsimile f = getParent();
        if (box == null) {
            // Empty: a point on it (not under the world: the server checks a blow's reach against the piece the
            // client hit, which it may not have placed). Left be while it hasn't moved.
            if (this.piece == null && getX() == f.getX() && getY() == f.getY() && getZ() == f.getZ()) return;
            this.piece = null;
            setPosRaw(f.getX(), f.getY(), f.getZ());
            setBoundingBox(new AABB(f.getX(), f.getY(), f.getZ(), f.getX(), f.getY(), f.getZ()));
        } else {
            this.piece = piece;
            setPosRaw((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
            setBoundingBox(box);
        }
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
    }

    @Override
    protected AABB makeBoundingBox() {
        // (Its box is the Facsimile's to set: nothing else moves it.)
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
        return piece != null && getParent().isPickable();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // (Not only while it has a box here: the client hit it where it saw it, which the server may not have placed.)
        // (Gore: the parent hears which piece took it, while the blow lands.)
        if (isInvulnerableTo(source)) return false;
        Facsimile f = getParent();
        int was = f.goreSlot;
        f.goreSlot = slot;
        try {
            return f.hurt(source, amount);
        } finally {
            f.goreSlot = was;
        }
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
