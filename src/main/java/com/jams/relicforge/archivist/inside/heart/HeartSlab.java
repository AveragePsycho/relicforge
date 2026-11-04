package com.jams.relicforge.archivist.inside.heart;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * A slab of iris plate the Fallen tore out of the floor and hurled (blight/archivist-inside-design.md P4A): it flies a
 * fixed arc from its hand to where its target was ({@link HeartMoves#arc}, {@link HeartMoves#SLAB_FLIGHT} ticks, a ring
 * on the floor showing where), turning as it goes, and shatters there, hurting whoever is within {@link HeartMoves#SLAB_R}.
 * The client draws it as a block of plate from the same arc, so it needs no physics.
 */
public class HeartSlab extends Entity {
    private static final EntityDataAccessor<Vector3f> FROM = SynchedEntityData.defineId(HeartSlab.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> TO = SynchedEntityData.defineId(HeartSlab.class, EntityDataSerializers.VECTOR3);

    @Nullable
    private UUID thrower;

    public HeartSlab(EntityType<? extends HeartSlab> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        noCulling = true;
    }

    /** A slab thrown by {@code heart} from {@code from} to land at {@code to}. */
    public static void launch(ServerLevel level, TheHeart heart, Vec3 from, Vec3 to) {
        HeartSlab s = HeartContent.SLAB.get().create(level);
        if (s == null) return;
        s.thrower = heart.getUUID();
        s.entityData.set(FROM, new Vector3f((float) from.x, (float) from.y, (float) from.z));
        s.entityData.set(TO, new Vector3f((float) to.x, (float) to.y, (float) to.z));
        s.moveTo(from.x, from.y, from.z, 0, 0);
        level.addFreshEntity(s);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(FROM, new Vector3f());
        entityData.define(TO, new Vector3f());
    }

    public Vec3 from() {
        Vector3f v = entityData.get(FROM);
        return new Vec3(v.x, v.y, v.z);
    }

    public Vec3 to() {
        Vector3f v = entityData.get(TO);
        return new Vec3(v.x, v.y, v.z);
    }

    /** Where it is {@code age} ticks into its flight (with the partial tick). */
    public Vec3 at(float age) {
        Vec3 a = from(), b = to();
        double h = Math.max(3, a.distanceTo(b) * 0.25);
        double[] p = HeartMoves.arc(a.x, a.y, a.z, b.x, b.y, b.z, h, age / HeartMoves.SLAB_FLIGHT);
        return new Vec3(p[0], p[1], p[2]);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 p = at(tickCount);
        setPos(p.x, p.y, p.z);
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount % 2 == 0) HeartCues.slabTrail(level, p);
        if (tickCount < HeartMoves.SLAB_FLIGHT) return;
        Vec3 at = to();
        HeartCues.slabShatter(level, at, HeartMoves.SLAB_R);
        level.playSound(null, BlockPos.containing(at), ArchivistSounds.PRESS, SoundSource.HOSTILE, 3f, 0.4f);
        level.playSound(null, BlockPos.containing(at), ArchivistSounds.BURST, SoundSource.HOSTILE, 2f, 0.8f);
        Entity by = thrower == null ? null : level.getEntity(thrower);
        for (Player q : level.getEntitiesOfClass(Player.class, new AABB(at, at).inflate(HeartMoves.SLAB_R, 3, HeartMoves.SLAB_R))) {
            if (!q.isAlive() || q.isCreative() || q.isSpectator()) continue;
            double d = Math.hypot(q.getX() - at.x, q.getZ() - at.z);
            if (d > HeartMoves.SLAB_R || Math.abs(q.getY() - at.y) > 3) continue;
            q.hurt(by instanceof TheHeart h ? damageSources().mobAttack(h) : damageSources().magic(), (float) (HeartMoves.SLAB_HIT * (1 - 0.4 * d / HeartMoves.SLAB_R)));
            Vec3 out = q.position().subtract(at).multiply(1, 0, 1);
            out = out.lengthSqr() < 1e-4 ? Vec3.ZERO : out.normalize();
            q.push(out.x * 0.8, 0.45, out.z * 0.8);
            q.hurtMarked = true;
        }
        discard();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 160 * 160;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        // a slab in flight isn't worth keeping across a reload
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
