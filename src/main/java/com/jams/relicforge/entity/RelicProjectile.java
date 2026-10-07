package com.jams.relicforge.entity;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.DistExecutor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A relic in flight: bolts, lobbed flasks and thrown spears. It carries the relic's genome and
 * resolves the cast where it lands. Drawn by RelicProjectileRenderer (a glowing core and a ribbon
 * trail) plus a particle trail of the relic's own element sprites.
 */
public class RelicProjectile extends Projectile {
    /** The genome, synced so the client can draw the relic's own trail. */
    private static final EntityDataAccessor<CompoundTag> GENOME = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.INT);
    /** rf124: the conjured weapon form it flies as (Armoury of Ages), "" for an ordinary relic shot. */
    private static final EntityDataAccessor<String> ARMS = SynchedEntityData.defineId(RelicProjectile.class, EntityDataSerializers.STRING);

    public enum Kind {
        BOLT(1.6, 0.0, 0.0),
        FLASK(1.1, 0.05, 3.0),
        SPEAR(2.2, 0.02, 0.0),
        /** Conjured grenades: a heavier lob with a wider burst and no puddle. */
        GRENADE(1.0, 0.06, com.jams.relicforge.core.conjure.ConjuredSpec.GRENADE_RADIUS);

        final double speed;
        final double gravity;
        final double splashRadius;

        Kind(double speed, double gravity, double splashRadius) {
            this.speed = speed;
            this.gravity = gravity;
            this.splashRadius = splashRadius;
        }
    }

    private static final int MAX_LIFE = 100;

    private RelicGenome genome;
    private double intensity = 1.0;
    /** Echo projectiles never schedule another echo. Saved so the flag survives reloads. */
    private boolean echo;
    private int life;
    private CastContext cachedContext;
    private RelicGenome clientGenome;
    /** Client side: recent positions, newest last, for the renderer's ribbon trail. */
    private final java.util.ArrayDeque<Vec3> trailPoints = new java.util.ArrayDeque<>();
    public static final int TRAIL_LENGTH = 9;

    public RelicProjectile(EntityType<? extends RelicProjectile> type, Level level) {
        super(type, level);
    }

    /** Conjured forms pick their own flight: bows loose bolts, javelins fly flat, grenades lob. */
    public static Kind kindFor(RelicGenome genome) {
        return switch (genome.form()) {
            case "bow", "chakram" -> Kind.BOLT;
            case "javelin", "harpoon" -> Kind.SPEAR;
            case "flask" -> Kind.FLASK;
            case "grenade" -> Kind.GRENADE;
            default -> kindFor(genome.delivery());
        };
    }

    public static Kind kindFor(String delivery) {
        return switch (delivery) {
            case "lobbed_flask" -> Kind.FLASK;
            case "thrown_spear" -> Kind.SPEAR;
            default -> Kind.BOLT;
        };
    }

    /** Launches from the caster's hand along {@code direction}. */
    public static RelicProjectile launch(CastContext ctx, Vec3 direction, double intensity) {
        return launch(ctx, direction, intensity, 1.0);
    }

    /** {@code speedScale} below 1 for a weak throw or a half-drawn bow. */
    public static RelicProjectile launch(CastContext ctx, Vec3 direction, double intensity, double speedScale) {
        Vec3 start = ctx.eye().add(0, -0.2, 0).add(direction.scale(0.6));
        RelicProjectile p = launchFrom(ctx, start, direction, intensity);
        if (speedScale != 1.0) p.setDeltaMovement(p.getDeltaMovement().scale(speedScale));
        return p;
    }

    /** Launches from anywhere: sentinels fire from where they float. */
    public static RelicProjectile launchFrom(CastContext ctx, Vec3 start, Vec3 direction, double intensity) {
        LivingEntity caster = ctx.caster();
        Kind kind = kindFor(ctx.genome());
        RelicProjectile p = new RelicProjectile(ModEntities.RELIC_PROJECTILE.get(), ctx.level());
        p.setOwner(caster);
        p.genome = ctx.genome();
        p.intensity = intensity;
        p.echo = ctx.echo();
        p.cachedContext = ctx.withIntensity(intensity);
        p.entityData.set(KIND, kind.ordinal());
        p.entityData.set(GENOME, RelicNbt.write(ctx.genome()));
        p.setPos(start.x, start.y, start.z);
        double speed = kind.speed * (ctx.profile().range() / 24.0);
        p.shoot(direction.x, direction.y, direction.z, (float) speed, 0f);
        ctx.level().addFreshEntity(p);
        return p;
    }

    /**
     * A conjured weapon of {@code form} thrown from {@code start} (rf124, Armoury of Ages): flies flat like a
     * spear and is drawn as the weapon itself; it lands the relic's payload at {@code intensity}.
     */
    public static RelicProjectile launchArms(CastContext ctx, Vec3 start, Vec3 direction, double intensity, String form) {
        RelicProjectile p = new RelicProjectile(ModEntities.RELIC_PROJECTILE.get(), ctx.level());
        p.setOwner(ctx.caster());
        p.genome = ctx.genome();
        p.intensity = intensity;
        p.echo = true; // a calamity's weapons never echo
        p.cachedContext = ctx.withIntensity(intensity);
        p.entityData.set(KIND, Kind.SPEAR.ordinal());
        p.entityData.set(GENOME, RelicNbt.write(ctx.genome()));
        p.entityData.set(ARMS, form);
        p.setPos(start.x, start.y, start.z);
        p.shoot(direction.x, direction.y, direction.z, (float) (Kind.SPEAR.speed * 1.15), 0.6f);
        ctx.level().addFreshEntity(p);
        return p;
    }

    /** The conjured weapon form it flies as, "" for none. */
    public String arms() {
        return entityData.get(ARMS);
    }

    public Kind kind() {
        int i = entityData.get(KIND);
        return Kind.values()[Math.max(0, Math.min(Kind.values().length - 1, i))];
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(GENOME, new CompoundTag());
        entityData.define(KIND, 0);
        entityData.define(ARMS, "");
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();

        if (level().isClientSide()) {
            trail(motion);
        } else {
            if (++life > MAX_LIFE || genome == null) {
                discard();
                return;
            }
            if (com.jams.relicforge.effect.NullZones.nullified(level(), position())) {
                com.jams.relicforge.effect.NullZones.fizzle((net.minecraft.server.level.ServerLevel) level(), position());
                discard();
                return;
            }
            CastContext ctx = context();
            if (ctx != null && ctx.effects().homing()) motion = steer(ctx, motion);
            setDeltaMovement(motion);
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() != HitResult.Type.MISS && !ForgeEventFactory.onProjectileImpact(this, hit)) {
                onHit(hit);
            }
            if (isRemoved()) return;
        }

        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);
        setDeltaMovement(motion.scale(0.99).add(0, -kind().gravity, 0));
        ProjectileUtil.rotateTowardsMovement(this, 0.5f);
    }

    /** Client side: the genome, once synced. */
    @javax.annotation.Nullable
    public RelicGenome clientGenome() {
        return clientGenome;
    }

    /** Client side: recent positions, oldest first. */
    public java.util.Collection<Vec3> trailPoints() {
        return trailPoints;
    }

    /** Client side: the Lodestone trail, styled from the synced genome. */
    private void trail(Vec3 motion) {
        trailPoints.addLast(position());
        while (trailPoints.size() > TRAIL_LENGTH) trailPoints.removeFirst();
        if (clientGenome == null) {
            CompoundTag tag = entityData.get(GENOME);
            if (tag.isEmpty()) return;
            clientGenome = RelicNbt.read(tag).orElse(null);
            if (clientGenome == null) return;
        }
        RelicGenome g = clientGenome;
        Vec3 pos = position();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.jams.relicforge.client.vfx.RelicVfx.trail(g, pos, motion));
    }

    /** Gentle turn toward the nearest valid target ahead (homing modifier). */
    private Vec3 steer(CastContext ctx, Vec3 motion) {
        double speed = motion.length();
        LivingEntity target = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(12),
                        e -> Targeting.isValidTarget(ctx, e) && e.position().subtract(position()).dot(motion) > 0)
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
        if (target == null || speed < 1e-4) return motion;
        Vec3 wanted = target.getBoundingBox().getCenter().subtract(position()).normalize().scale(speed);
        return motion.lerp(wanted, 0.2).normalize().scale(speed);
    }

    /** Built lazily and reused; rebuilt if the owner entity changed (e.g. respawned). */
    private CastContext context() {
        if (genome == null || !(getOwner() instanceof LivingEntity owner) || level().isClientSide()) return null;
        if (cachedContext == null || cachedContext.caster() != owner) {
            cachedContext = CastContext.of(owner, genome, intensity);
        }
        return cachedContext;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        if (!super.canHitEntity(entity) || !(entity instanceof LivingEntity living)) return false;
        CastContext ctx = context();
        return ctx != null && Targeting.isValidTarget(ctx, living);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        impact(result.getLocation(), result.getEntity() instanceof LivingEntity living ? living : null);
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result); // lets blocks react, e.g. relic spikes shatter
        impact(result.getLocation(), null);
    }

    private void impact(Vec3 at, LivingEntity direct) {
        if (level().isClientSide() || isRemoved()) return;
        CastContext ctx = context();
        if (ctx != null) {
            double splash = kind().splashRadius;
            List<LivingEntity> targets = new ArrayList<>();
            if (splash > 0) {
                targets.addAll(Targeting.inArea(ctx, at, splash));
            } else if (direct != null) {
                targets.add(direct);
            }
            if (!arms().isEmpty()) {
                // rf124: a thrown weapon lodges where it struck the ground, or breaks on what it hit.
                Visuals.send((net.minecraft.server.level.ServerLevel) level(), com.jams.relicforge.network.VfxPacket.Kind.ARMS_LODGE,
                        ctx.genome(), at, getDeltaMovement(), com.jams.relicforge.core.rank.ArmouryCalamity.WEAPON_FORMS.indexOf(arms()),
                        direct != null ? 1 : 0);
            }
            Visuals.impact(ctx, at, getDeltaMovement(), splash);
            EffectRunner.resolve(ctx, targets, at);
            com.jams.relicforge.cast.ConjuredForms.onProjectileHit(ctx, at, direct);
            if (kind() == Kind.GRENADE && ctx.genome().activeMotifs().contains("aftershock")) {
                com.jams.relicforge.cast.ConjuredForms.aftershock(ctx, at);
            }
        }
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (genome != null) tag.put("Relic", RelicNbt.write(genome));
        tag.putDouble("Intensity", intensity);
        tag.putBoolean("Echo", echo);
        tag.putInt("Kind", entityData.get(KIND));
        tag.putInt("Life", life);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        genome = tag.contains("Relic") ? RelicNbt.read(tag.getCompound("Relic")).orElse(null) : null;
        intensity = tag.getDouble("Intensity");
        echo = tag.getBoolean("Echo");
        entityData.set(KIND, tag.getInt("Kind"));
        life = tag.getInt("Life");
        if (genome != null) entityData.set(GENOME, RelicNbt.write(genome));
    }
}
