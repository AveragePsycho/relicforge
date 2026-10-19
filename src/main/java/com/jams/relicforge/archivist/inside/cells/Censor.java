package com.jams.relicforge.archivist.inside.cells;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.cells.CellMix;
import com.jams.relicforge.effect.NullZones;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A Censor (ring two, blight/archivist-inside-design.md R3A): a black redaction bar that hangs in the Stacks' halls,
 * drifting slowly about its desk, and blanks a sphere {@link #RADIUS} round it where no relic works, its bearer's or
 * anyone's, until it's killed ({@link NullZones.Holder}: the cast paths' own null-zone check asks it). It doesn't fight;
 * it makes everything else's fight harder. The blank's edge shows as a faint cage (its model) and a dust of ink motes.
 */
public class Censor extends Cell implements NullZones.Holder {
    /** How far round it relics are dead. */
    public static final double RADIUS = 10;
    /** Where its slab hangs over its feet (as the model draws it). */
    public static final double SLAB = 1.6;
    /** How far from its post it drifts, across and up, and how fast. */
    static final double DRIFT = 5, DRIFT_UP = 2.5, SPEED = 0.012;

    private static final DustParticleOptions MOTE = new DustParticleOptions(new Vector3f(0.77f, 0.89f, 1.0f), 0.8f);

    /** Where it hangs about (its desk's hall, set when it's put out; x is round the ring, taken at the nearest copy). */
    private Vec3 post;
    private Vec3 to;

    public Censor(EntityType<? extends Censor> type, Level level) {
        super(type, level);
        xpReward = 10;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 36)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.1)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.9)
                .add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override
    public CellMix.Kind kind() {
        return CellMix.Kind.CENSOR;
    }

    @Override
    public double nullRadius() {
        return RADIUS;
    }

    @Override
    public Vec3 nullCenter() {
        return new Vec3(getX(), getY() + SLAB, getZ());
    }

    /** Sets where it hangs about. */
    void post(Vec3 at) {
        post = at;
        to = null;
    }

    @Override
    protected void registerGoals() {
        // no goals: it hangs and drifts (customServerAiStep), and never fights
    }

    /** Its blank's cage is drawn well past its body. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(RADIUS);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        setTarget(null);
        if (post == null) post = position();
        // drift: toward a spot about its post, a new one now and then
        double px = post.x + Math.round((getX() - post.x) / Bands.TWO_LEN) * (double) Bands.TWO_LEN;
        Vec3 home = new Vec3(px, post.y, post.z);
        if (to == null || random.nextInt(120) == 0 || position().distanceToSqr(to) < 0.5) {
            double a = random.nextDouble() * Math.PI * 2, r = random.nextDouble() * DRIFT;
            to = home.add(Math.cos(a) * r, random.nextDouble() * DRIFT_UP, Math.sin(a) * r);
        } else if (Math.abs(to.x - home.x) > DRIFT * 2) {
            to = to.add(home.x - to.x, 0, 0); // carried round the seam
        }
        Vec3 go = to.subtract(position());
        double len = go.length();
        if (len > 1e-3) setDeltaMovement(getDeltaMovement().scale(0.9).add(go.scale(SPEED / Math.max(1, len))));
        if (horizontalCollision) to = null;
        // turn slowly to face whoever's nearest
        ServerPlayer near = level() instanceof ServerLevel l ? (ServerPlayer) l.getNearestPlayer(this, RADIUS * 2) : null;
        if (near != null) getLookControl().setLookAt(near, 3, 3);
        if (tickCount % 4 == 0 && level() instanceof ServerLevel level) edge(level);
    }

    /** A few ink-blue motes on its blank's edge, so it shows where relics stop working. */
    private void edge(ServerLevel level) {
        Vec3 c = nullCenter();
        for (int i = 0; i < 6; i++) {
            double u = random.nextDouble() * 2 - 1, a = random.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - u * u);
            level.sendParticles(MOTE, c.x + Math.cos(a) * s * RADIUS, c.y + u * RADIUS, c.z + Math.sin(a) * s * RADIUS, 1, 0, 0, 0, 0);
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            // the blank lifts
            level.playSound(null, blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.5f, 1.4f);
            Vec3 c = nullCenter();
            level.sendParticles(MOTE, c.x, c.y, c.z, 80, RADIUS * 0.5, RADIUS * 0.4, RADIUS * 0.5, 0);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.BEACON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DEEPSLATE_TILES_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.DEEPSLATE_TILES_BREAK;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (post != null) {
            t.putDouble("PostX", post.x);
            t.putDouble("PostY", post.y);
            t.putDouble("PostZ", post.z);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("PostX")) post = new Vec3(t.getDouble("PostX"), t.getDouble("PostY"), t.getDouble("PostZ"));
        setNoGravity(true);
    }
}
