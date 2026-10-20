package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.Guardians;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A ring's guardian (blight/archivist-inside-design.md G5A/G6A): woken at the ring's last battery before the spoke by
 * {@link Guardians}, fought in that battery's segment (its arena, {@link #arena} round its {@link #home}), and when it
 * dies it tells {@link Guardians#beaten}, which lights the battery and pays out (G7A). This base keeps it there: it never
 * despawns, takes no fall damage, is pulled back if it strays past its arena, and shows a boss bar to whoever is near.
 * Each guardian's own fight is its subclass.
 */
public abstract class Guardian extends Monster {
    /** How far past its arena it may stray before it's pulled home. */
    public static final double LEASH = 10;

    @Nullable
    protected Vec3 home;
    private final ServerBossEvent bar;

    protected Guardian(EntityType<? extends Guardian> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        noCulling = true;
        bar = new ServerBossEvent(getDisplayName(), barColor(), BossEvent.BossBarOverlay.NOTCHED_10);
    }

    /** Its ring, 1-3. */
    public abstract int ring();

    protected abstract BossEvent.BossBarColor barColor();

    /** How far round its home its arena runs. */
    public double arena() {
        return 22;
    }

    /** Where it's fought: the guarded battery (on the floor at its middle). */
    @Nullable
    public Vec3 home() {
        return home;
    }

    /** Woken at {@code battery}: stands where it should for its fight (by default on the battery). */
    public void wakeAt(Vec3 battery) {
        home = battery;
        moveTo(battery.x, battery.y, battery.z, 0, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        bar.setProgress(getHealth() / getMaxHealth());
        if (tickCount % 10 == 0) {
            Vec3 c = home != null ? home : position();
            double see = arena() + 16;
            for (ServerPlayer p : ((ServerLevel) level()).players()) {
                if (p.position().distanceToSqr(c) < see * see && isAlive()) bar.addPlayer(p);
                else bar.removePlayer(p);
            }
            if (home != null && position().distanceToSqr(home) > (arena() + LEASH) * (arena() + LEASH)) {
                moveTo(home.x, home.y, home.z, getYRot(), 0);
                getNavigation().stop();
                setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    @Override
    public void die(DamageSource cause) {
        boolean was = !isRemoved() && !dead;
        super.die(cause);
        if (was && level() instanceof ServerLevel) Guardians.beaten(this);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        bar.removeAllPlayers();
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bar.removePlayer(p);
    }

    @Override
    public boolean causeFallDamage(float distance, float mult, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (home != null) {
            t.putDouble("HomeX", home.x);
            t.putDouble("HomeY", home.y);
            t.putDouble("HomeZ", home.z);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("HomeX")) home = new Vec3(t.getDouble("HomeX"), t.getDouble("HomeY"), t.getDouble("HomeZ"));
    }
}
