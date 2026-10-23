package com.jams.relicforge.fight;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.visual.PowerCue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * rf511: a knot holding a boss's phase ward up (core.fight.FightRead.ward; Jams 2026-10-23, "phase shields at each
 * stage"). A boss stopped on a stage line wards itself and calls these up round it: each one mends it while it lives,
 * and the ward breaks when the last is killed. A turning block of its boss's stuff, two cubes knotted through each
 * other (client.fight.WardKnotRenderer), circling it; no AI, no gravity, no knockback. It goes when its boss's ward does.
 */
public class WardKnot extends Mob implements Enemy {
    private static final EntityDataAccessor<Integer> BLOCK = SynchedEntityData.defineId(WardKnot.class, EntityDataSerializers.INT);

    /** Ticks it waits for its boss to come back (unloaded, or not yet loaded) before it goes. */
    static final int LOST_AFTER = 100;

    @Nullable
    private UUID boss;
    private int slot, of = 1, lost;
    /** The spot it circles (left where its boss's ward went up), or null to circle its boss. */
    @Nullable
    private Vec3 anchor;

    public WardKnot(EntityType<? extends WardKnot> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
        xpReward = 0;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    /** One of {@code of} knots for {@code boss}'s ward, {@code health} each, in its stuff. */
    void bind(LivingEntity boss, int slot, int of, double health, BlockState look, @Nullable Vec3 anchor) {
        this.boss = boss.getUUID();
        this.anchor = anchor;
        this.slot = slot;
        this.of = Math.max(1, of);
        entityData.set(BLOCK, Block.getId(look));
        var max = getAttribute(Attributes.MAX_HEALTH);
        if (max != null) max.setBaseValue(health);
        setHealth((float) health);
        place(boss);
    }

    public boolean holds(LivingEntity e) {
        return e.getUUID().equals(boss);
    }

    public BlockState look() {
        return Block.stateById(entityData.get(BLOCK));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BLOCK, Block.getId(Blocks.CRYING_OBSIDIAN.defaultBlockState()));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl) || !isAlive()) return;
        Entity e = boss == null ? null : sl.getEntity(boss);
        if (!(e instanceof LivingEntity b) || !b.isAlive()) {
            if (++lost >= LOST_AFTER || e != null) discard();
            return;
        }
        lost = 0;
        if (!BossFight.warded(b)) {
            discard();
            return;
        }
        place(b);
    }

    /** Its spot on its circle round the boss, turning slowly, bobbing. */
    private void place(LivingEntity b) {
        double turn = (level().getGameTime() % 360) / 360.0 * Math.PI * 2 + slot * Math.PI * 2 / of;
        double r = Math.min(6, b.getBbWidth()) * 0.5 + 3;
        double y = b.getY() + Math.min(4, b.getBbHeight()) * 0.6 + Math.sin(tickCount * 0.08 + slot) * 0.4;
        if (anchor != null) y += anchor.y - b.getY();
        double cx = anchor != null ? anchor.x : b.getX(), cz = anchor != null ? anchor.z : b.getZ();
        Vec3 to = new Vec3(cx + Math.cos(turn) * r, y, cz + Math.sin(turn) * r);
        setDeltaMovement(Vec3.ZERO);
        setPos(to.x, to.y, to.z);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel sl) {
            Visuals.tinted(sl, BossFight.WARD, PowerCue.FIGHT_KNOT, position().add(0, getBbHeight() * 0.5, 0), position(), 1, 1);
        }
    }

    @Override
    protected void tickDeath() {
        if (++deathTime >= 2 && !level().isClientSide()) remove(RemovalReason.KILLED);
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (boss != null) tag.putUUID("Boss", boss);
        tag.putInt("Slot", slot);
        tag.putInt("Of", of);
        if (anchor != null) {
            tag.putDouble("AnchorX", anchor.x);
            tag.putDouble("AnchorY", anchor.y);
            tag.putDouble("AnchorZ", anchor.z);
        }
        tag.putInt("Block", entityData.get(BLOCK));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        boss = tag.hasUUID("Boss") ? tag.getUUID("Boss") : null;
        slot = tag.getInt("Slot");
        of = Math.max(1, tag.getInt("Of"));
        anchor = tag.contains("AnchorX") ? new Vec3(tag.getDouble("AnchorX"), tag.getDouble("AnchorY"), tag.getDouble("AnchorZ")) : null;
        if (tag.contains("Block")) entityData.set(BLOCK, tag.getInt("Block"));
    }
}
