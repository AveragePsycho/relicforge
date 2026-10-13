package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Defences;
import com.jams.relicforge.core.blight.works.Defence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A mortar's shard (rf214; part 4 step 4): a crystal lobbed from a gallery in a fixed arc ({@link Defence#arc}) to a
 * spot on the ground, where a ring of light shows the whole flight long (its renderer); it bursts there in a ring.
 * Not saved: a shard in the air when the world closes is gone.
 */
public class BlightShard extends Entity {
    private static final EntityDataAccessor<Vector3f> FROM = SynchedEntityData.defineId(BlightShard.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> TO = SynchedEntityData.defineId(BlightShard.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightShard.class, EntityDataSerializers.INT);

    public long hive;
    public int strain;

    public BlightShard(EntityType<? extends BlightShard> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(Vec3 from, Vec3 to, int colour, long hive, int strain) {
        entityData.set(FROM, from.toVector3f());
        entityData.set(TO, to.toVector3f());
        entityData.set(COLOUR, colour);
        this.hive = hive;
        this.strain = strain;
        setPos(from);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(FROM, new Vector3f());
        entityData.define(TO, new Vector3f());
        entityData.define(COLOUR, 0x46F0C8);
    }

    public Vec3 from() {
        return new Vec3(entityData.get(FROM));
    }

    public Vec3 to() {
        return new Vec3(entityData.get(TO));
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    /** How far through its flight it is (0 to 1). */
    public double flight(float partial) {
        return Math.min(1, (tickCount + partial) / Defence.MORTAR_FLIGHT);
    }

    /** Where it is at a point of its flight. */
    public Vec3 at(double t) {
        Vec3 a = from(), b = to();
        double[] p = Defence.arc(new double[]{a.x, a.y, a.z}, new double[]{b.x, b.y, b.z}, t);
        return new Vec3(p[0], p[1], p[2]);
    }

    @Override
    public void tick() {
        super.tick();
        setPos(at(flight(0)));
        // rf312: a whistle at where it will land, a beat before it does (the burst itself is Defences.shardBurst's).
        if (level() instanceof ServerLevel sl && tickCount == Defence.MORTAR_FLIGHT - 16) {
            Vec3 to = to();
            MobVoice.playAt(sl, to.x, to.y, to.z, BlightVoices.SHARD_INCOMING, net.minecraft.sounds.SoundSource.HOSTILE, 1.4f, 1f);
        }
        if (level() instanceof ServerLevel sl && tickCount >= Defence.MORTAR_FLIGHT) {
            Defences.shardBurst(sl, this);
            discard();
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 128 * 128;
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
