package com.jams.relicforge.entity;

import com.jams.relicforge.core.blight.works.Rendering;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * A creature being taken apart over a Siphon's bore (rf219; the Works design section 6): only a marker of what (its
 * kind, a player's name and armour), whose Hive colour, and since when. The client draws the exploded diagram
 * ({@link Rendering}, client.blight.RenderingRenderer). The food was the Hive's when the remains arrived; this is
 * what it looks like. Not saved.
 */
public class BlightRendering extends Entity {
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(BlightRendering.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> WHO = SynchedEntityData.defineId(BlightRendering.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightRendering.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BORN = SynchedEntityData.defineId(BlightRendering.class, EntityDataSerializers.INT);

    /** Client: how many pieces the drawing found, and how many have left (for the chord going quiet). */
    public int pieces, heardLeave;

    public BlightRendering(EntityType<? extends BlightRendering> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** {@code who}: a player's effigy (Name, Id, Armour), or empty for a creature. */
    public void setup(String kind, CompoundTag who, int colour) {
        entityData.set(KIND, kind);
        entityData.set(WHO, who);
        entityData.set(COLOUR, colour);
        entityData.set(BORN, (int) level().getGameTime());
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(KIND, "");
        entityData.define(WHO, new CompoundTag());
        entityData.define(COLOUR, 0x46F0C8);
        entityData.define(BORN, 0);
    }

    public String kind() {
        return entityData.get(KIND);
    }

    public CompoundTag who() {
        return entityData.get(WHO);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    /** Ticks since it began. */
    public double age(float partial) {
        return (int) level().getGameTime() - entityData.get(BORN) + partial;
    }

    @Override
    public void tick() {
        super.tick();
        double t = age(0);
        if (level().isClientSide) {
            // Each piece that leaves takes a note of its chord with it, quieter each time.
            int left = Rendering.left(t, pieces);
            if (pieces > 0 && left > heardLeave) {
                heardLeave = left;
                float k = 1 - (float) left / (pieces + 1);
                level().playLocalSound(getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE,
                        0.25f + 0.5f * k, 0.5f + 0.3f * k, false);
            }
            return;
        }
        if (tickCount == 1) level().playSound(null, blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 0.8f, 0.5f);
        if (t >= Rendering.TICKS || tickCount > Rendering.TICKS + 40) discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96 * 96;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return new ClientboundAddEntityPacket(this);
    }
}
