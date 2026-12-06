package com.jams.relicforge.entity;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A tether post's filament (rf214; part 4 step 4): a lit thread from the post to someone it holds rooted, with a knot
 * a little way along it from them that can be struck (or shot) to cut it. It snaps on its own when its time is up,
 * when they get away from the post, or when the post is broken. Not saved.
 */
public class BlightFilament extends Entity {
    private static final EntityDataAccessor<BlockPos> POST = SynchedEntityData.defineId(BlightFilament.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> HELD = SynchedEntityData.defineId(BlightFilament.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(BlightFilament.class, EntityDataSerializers.INT);

    private int hold;

    public BlightFilament(EntityType<? extends BlightFilament> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(BlockPos post, LivingEntity held, int colour, int hold) {
        entityData.set(POST, post.immutable());
        entityData.set(HELD, held.getId());
        entityData.set(COLOUR, colour);
        this.hold = hold;
        setPos(knot(held));
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(POST, BlockPos.ZERO);
        entityData.define(HELD, -1);
        entityData.define(COLOUR, 0x46F0C8);
    }

    public BlockPos post() {
        return entityData.get(POST);
    }

    /** The post's tip, where the thread starts. */
    public Vec3 tip() {
        return Vec3.atLowerCornerOf(post()).add(0.5, 0.9, 0.5);
    }

    public int heldId() {
        return entityData.get(HELD);
    }

    public int colour() {
        return entityData.get(COLOUR);
    }

    /** Where its knot is: a block and a bit from the one it holds, toward the post, at their chest. */
    private Vec3 knot(Entity held) {
        Vec3 chest = held.position().add(0, held.getBbHeight() * 0.6, 0);
        Vec3 d = tip().subtract(chest);
        double len = d.length();
        return len < 1e-3 ? chest : chest.add(d.scale(Math.min(1.3, len * 0.5) / len));
    }

    @Override
    public void tick() {
        super.tick();
        Entity held = level().getEntity(heldId());
        if (held != null) setPos(knot(held));
        if (!(level() instanceof ServerLevel sl)) return;
        boolean postGone = !sl.getBlockState(post()).is(com.jams.relicforge.registry.ModBlocks.BLIGHT_TETHER.get());
        if (!(held instanceof LivingEntity l) || !l.isAlive() || tickCount > hold || postGone
                || l.position().distanceTo(tip()) > com.jams.relicforge.core.blight.works.Defence.TETHER_RANGE + 6) {
            snap(sl, held instanceof LivingEntity l2 ? l2 : null);
            return;
        }
        // Held: rooted while it lasts.
        l.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), 6, 0, false, false, true));
    }

    /** Cut, or let go: the one held walks again. */
    public void snap(ServerLevel level, LivingEntity held) {
        if (held != null) held.removeEffect(ModEffects.ROOTED.get());
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_BREAK, SoundSource.HOSTILE, 1f, 1.4f);
        SceneFx.play(level, SceneVerb.FLICKER, SceneLook.CHITIN, new Vec3(getX(), getY(), getZ()), 0.3f, 4); // was ELECTRIC_SPARK
        discard();
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isRemoved()) return false;
        if (level() instanceof ServerLevel sl && source.getEntity() != null) {
            snap(sl, level().getEntity(heldId()) instanceof LivingEntity l ? l : null);
        }
        return true;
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
