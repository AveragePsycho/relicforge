package com.jams.relicforge.archivist.inside.cells;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The pool of ink a Quill's stroke leaves on the page (ring three, T3A): flat and glossy, it runs out from where it
 * landed, lies {@link #LASTS} ticks, and dries back to nothing. Whatever of the Quill's foes stands in it is slowed
 * (players and gold cells for a blighted Quill's, blighted cells for a gold one's), as a Swarmer's net is
 * ({@link CellNets}). Drawn by {@code client.archivist.inside.cells.InkPoolRenderer}. Not saved: a pool at a restart is
 * just gone.
 */
public class InkPool extends Entity {
    /** How long it lies, how long it takes to run out and to dry, and how far it reaches. */
    public static final int LASTS = 160, RUNS = 8, DRIES = 40;
    public static final double RADIUS = 1.6;

    /** Whether a gold Quill left it (it slows the blighted then). */
    private boolean gold;

    public InkPool(EntityType<? extends InkPool> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** A pool on the page at {@code at}. */
    static void pour(ServerLevel level, Vec3 at, boolean gold) {
        InkPool p = CellContent.INK_POOL.get().create(level);
        if (p == null) return;
        p.gold = gold;
        p.moveTo(at.x, at.y, at.z, level.random.nextFloat() * 360f, 0);
        level.addFreshEntity(p);
    }

    /** How far it has run out (0..1), shrinking back as it dries, between ticks. */
    public float spread(float partial) {
        float age = tickCount + partial;
        return Math.max(0, Math.min(1, age / RUNS) * Math.min(1, (LASTS - age) / DRIES));
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (tickCount >= LASTS) {
            discard();
            return;
        }
        if (tickCount < RUNS || tickCount % 4 != 0) return;
        double r = RADIUS * spread(0);
        AABB box = new AABB(position(), position()).inflate(r, 1.0, r).move(0, 0.5, 0);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box, this::caught)) {
            if (e.position().distanceToSqr(getX(), e.getY(), getZ()) > r * r) continue;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 2, false, false, true));
            // a player's own client moves them; the slowness holds them. A creature is held here and now
            if (!(e instanceof Player)) e.setDeltaMovement(e.getDeltaMovement().multiply(0.5, 1, 0.5));
        }
    }

    /** Whether the pool holds {@code e}. */
    private boolean caught(LivingEntity e) {
        if (!e.isAlive() || Math.abs(e.getY() - getY()) > 1.2) return false;
        if (e instanceof Cell c) return c.gold() != gold;
        if (gold) return false;
        return e instanceof Player p && !p.isCreative() && !p.isSpectator();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
