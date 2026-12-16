package com.jams.relicforge.entity;

import com.jams.relicforge.bloom.BloomKin;
import com.jams.relicforge.bloom.BloomPlayers;
import com.jams.relicforge.bloom.moves.BloomClouds;
import com.jams.relicforge.core.bloom.BloomMoveRules;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the Bloomed throw and shoot (outbreak thread E): a Ward's retched glob and torn-off sacs, a Stack's pods, a
 * Quillgunner's quills, pinning quills and puffballs. All bodily: wet lumps and stiff spines, drawn blocky
 * (client.bloom.BloomShotRenderer). Each lands as its move says: a slick, a cloud, a quill that stays in you.
 */
public class BloomShot extends ThrowableProjectile {
    public enum Kind { GLOB, SAC, POD, QUILL, PIN, PUFFBALL }

    private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(BloomShot.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> ASHEN = SynchedEntityData.defineId(BloomShot.class, EntityDataSerializers.BOOLEAN);

    private float damage = 2;

    public BloomShot(EntityType<? extends BloomShot> type, Level level) {
        super(type, level);
    }

    public BloomShot(Level level, LivingEntity owner, Kind kind, float damage, boolean ashen) {
        super(ModEntities.BLOOM_SHOT.get(), owner, level);
        this.damage = damage;
        entityData.set(KIND, (byte) kind.ordinal());
        entityData.set(ASHEN, ashen);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(KIND, (byte) 0);
        entityData.define(ASHEN, false);
    }

    public Kind kind() {
        int k = entityData.get(KIND);
        return k >= 0 && k < Kind.values().length ? Kind.values()[k] : Kind.GLOB;
    }

    public boolean ashen() {
        return entityData.get(ASHEN);
    }

    /** Quills fly nearly flat; wet things drop. */
    @Override
    protected float getGravity() {
        return switch (kind()) {
            case QUILL, PIN -> 0.008f;
            case POD, PUFFBALL -> 0.04f;
            default -> 0.03f;
        };
    }

    /** Fires it from {@code from} at {@code to}, arcing high when {@code lob}. */
    public void aim(Vec3 from, Vec3 to, float speed, float spread, boolean lob) {
        setPos(from.x, from.y, from.z);
        double dx = to.x - from.x, dz = to.z - from.z, dy = to.y - from.y;
        double flat = Math.sqrt(dx * dx + dz * dz);
        double g = getGravity();
        // Enough lift for the drop over its flight (flight ~ flat / speed ticks).
        double t = Math.max(1, flat / speed);
        double lift = lob ? 0.5 * g * t * t * 1.15 + flat * 0.35 : 0.5 * g * t * t;
        shoot(dx, dy + lift, dz, lob ? speed * 0.85f : speed, spread);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() && tickCount % 2 == 0 && kind() != Kind.QUILL && kind() != Kind.PIN) {
            level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, (ashen() ? Blocks.MUSHROOM_STEM : Blocks.BROWN_MUSHROOM_BLOCK)
                    .defaultBlockState()), getX(), getY(), getZ(), 0, 0, 0);
        }
        if (tickCount > 200) discard();
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(getOwner() instanceof LivingEntity o && BloomKin.kin(o) && BloomKin.spares(e));
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level().isClientSide() || !(hit.getEntity() instanceof LivingEntity victim)) return;
        Entity owner = getOwner();
        boolean hurt = victim.hurt(damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), damage);
        if (!hurt) return;
        switch (kind()) {
            case QUILL -> {
                // It stays in you a while (drawn as the stuck darts players already show), and carries a little Bloom.
                victim.setArrowCount(victim.getArrowCount() + 1);
                if (victim instanceof ServerPlayer p) BloomPlayers.spores(p, 0.6f);
            }
            case PIN -> {
                victim.addEffect(new MobEffectInstance(com.jams.relicforge.registry.ModEffects.ROOTED.get(), BloomMoveRules.PIN_TICKS, 0, false, false, true));
                victim.setArrowCount(victim.getArrowCount() + 1);
                if (victim instanceof ServerPlayer p) BloomPlayers.spores(p, 0.6f);
            }
            case GLOB -> {
                if (victim instanceof ServerPlayer p) BloomPlayers.spores(p, 1f);
            }
            default -> {}
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 at = position();
        boolean ashen = ashen();
        switch (kind()) {
            case GLOB -> {
                BloomClouds.bloom(level, BloomClouds.Kind.PUDDLE, ground(at), BloomMoveRules.RETCH_PUDDLE, 0.4, BloomMoveRules.RETCH_SECONDS, 1f, ashen);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 0.9f, 0.6f);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.HOSTILE, 0.7f, 0.6f);
            }
            case SAC, PUFFBALL -> {
                double r = kind() == Kind.SAC ? BloomMoveRules.SAC_RADIUS : 3;
                BloomClouds.bloom(level, BloomClouds.Kind.SPORE, ground(at), r, 2.5, BloomMoveRules.SAC_SECONDS, 1f, ashen);
                var burst = kind() == Kind.SAC ? com.jams.relicforge.bloom.dress.BloomSounds.SAC_BURST.get()
                        : com.jams.relicforge.bloom.dress.BloomSounds.PUFFBALL_POP.get();
                if (burst != null) level.playSound(null, at.x, at.y, at.z, burst, SoundSource.HOSTILE, 1.2f, 0.9f);
            }
            case POD -> {
                BloomClouds.bloom(level, BloomClouds.Kind.SPORE, ground(at), BloomMoveRules.POD_RADIUS, 2, BloomMoveRules.POD_SECONDS, 0.8f, ashen);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(BloomMoveRules.POD_RADIUS))) {
                    if (BloomKin.spares(e)) continue;
                    Vec3 push = e.position().subtract(at).multiply(1, 0, 1);
                    if (push.lengthSqr() < 1e-4) push = new Vec3(0, 0, 0.01);
                    e.push(push.normalize().x * BloomMoveRules.POD_KNOCK, 0.25, push.normalize().z * BloomMoveRules.POD_KNOCK);
                    e.hurtMarked = true;
                }
                var pop = com.jams.relicforge.bloom.dress.BloomSounds.PUFFBALL_POP.get();
                if (pop != null) level.playSound(null, at.x, at.y, at.z, pop, SoundSource.HOSTILE, 1.4f, 0.7f);
            }
            case QUILL, PIN -> level.playSound(null, at.x, at.y, at.z, SoundEvents.ARROW_HIT, SoundSource.HOSTILE, 0.6f, 0.6f);
        }
        if (kind() != Kind.QUILL && kind() != Kind.PIN) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, (ashen ? Blocks.MUSHROOM_STEM : Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState()),
                    at.x, at.y, at.z, 16, 0.2, 0.15, 0.2, 0.1);
        }
        discard();
    }

    /** The floor under a spot, at most four blocks down. */
    private Vec3 ground(Vec3 at) {
        net.minecraft.core.BlockPos.MutableBlockPos m = net.minecraft.core.BlockPos.containing(at).mutable();
        for (int i = 0; i < 4 && !level().getBlockState(m.below()).blocksMotion(); i++) m.move(0, -1, 0);
        return new Vec3(at.x, m.getY(), at.z);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
        tag.putByte("Kind", entityData.get(KIND));
        tag.putBoolean("Ashen", ashen());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
        entityData.set(KIND, tag.getByte("Kind"));
        entityData.set(ASHEN, tag.getBoolean("Ashen"));
    }
}
