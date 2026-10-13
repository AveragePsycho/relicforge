package com.jams.relicforge.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

/**
 * What a Mutant Facsimile's own moves do (FacsimileCombat runs their timing): a shockwave along the
 * ground, a leap, a roar, a throw. Server side.
 */
final class MutantMoves {
    private MutantMoves() {}

    /** In an ordinary body's blocks (times the mutant's range scale). */
    static final double SLAM_RADIUS = 3.6, LAND_RADIUS = 2.6, ROAR_RADIUS = 6.5;
    /** Blocks the roar shatters (glass, panes, leaves, lights), when mob griefing is on. */
    static final TagKey<Block> ROAR_BREAKS = TagKey.create(Registries.BLOCK, com.jams.relicforge.RelicForge.id("roar_breakable"));

    /**
     * A shockwave out from {@code at}: everything within {@code radius} takes {@code damage},
     * falling off a little towards the edge, and is thrown out and up.
     *
     * @param groundOnly only what's standing on the ground (a slam's wave runs along it: jump it)
     */
    static void shockwave(Facsimile f, Vec3 at, double radius, float damage, double throwUp, boolean groundOnly) {
        if (!(f.level() instanceof ServerLevel sl)) return;
        AABB box = new AABB(at.x - radius, at.y - 1.5, at.z - radius, at.x + radius, at.y + 2.5, at.z + radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !FacsimileCombat.spares(f, e)
                && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            Vec3 to = e.position().subtract(at);
            double flat = Math.sqrt(to.x * to.x + to.z * to.z);
            if (flat > radius + e.getBbWidth() / 2) continue;
            if (groundOnly && !e.onGround()) continue; // jumped it
            float falloff = (float) (1 - 0.4 * Math.min(1, flat / radius));
            if (e.hurt(f.damageSources().mobAttack(f), damage * falloff)) {
                Vec3 out = flat < 1e-3 ? new Vec3(0, 0, 0) : new Vec3(to.x / flat, 0, to.z / flat);
                e.setDeltaMovement(e.getDeltaMovement().add(out.x * 0.9 * falloff, throwUp * falloff, out.z * 0.9 * falloff));
                e.hurtMarked = true;
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), f);
            }
        }
        dust(sl, at, radius);
    }

    /** The ground breaking up in a ring, and a puff of dust at the middle (rf127: a Behemoth's slam too). */
    static void dust(ServerLevel sl, Vec3 at, double radius) {
        BlockPos below = BlockPos.containing(at.x, at.y - 0.5, at.z);
        BlockState ground = sl.getBlockState(below);
        if (ground.isAir()) ground = sl.getBlockState(below.below());
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, ground.isAir() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : ground);
        for (int ring = 1; ring <= 3; ring++) {
            double r = radius * ring / 3;
            int n = (int) (10 * r);
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n;
                sl.sendParticles(dust, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r, 2, 0.1, 0.05, 0.1, 0.15);
            }
        }
        sl.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 2, radius * 0.2, 0.1, radius * 0.2, 0);
        sl.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.2, at.z, 30, radius * 0.4, 0.1, radius * 0.4, 0.05);
    }

    /** Launches it in an arc to land on {@code target}. */
    static void leap(Facsimile f, Vec3 target) {
        Vec3 d = target.subtract(f.position());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        // Up about a third of the distance (at least two blocks), ballistic under mob gravity (0.08/tick, drag 0.98).
        double up = Math.min(1.4, 0.55 + flat * 0.045 + Math.max(0, d.y) * 0.08);
        double airTicks = Math.max(8, 2 * up / 0.08);
        double speed = Math.min(2.2, flat / airTicks * 1.1);
        Vec3 dir = flat < 1e-3 ? Vec3.ZERO : new Vec3(d.x / flat, 0, d.z / flat);
        f.setDeltaMovement(dir.x * speed, up, dir.z * speed);
        f.hasImpulse = true;
        f.getNavigation().stop();
        if (f.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.POOF, f.getX(), f.getY() + 0.2, f.getZ(), 20, f.getBbWidth() * 0.4, 0.1, f.getBbWidth() * 0.4, 0.04);
        }
    }

    /**
     * A roar: everything near is shoved back, a raised shield is knocked aside and can't be raised
     * for a few seconds, and the dark closes in; glass, panes, leaves and lights near it shatter.
     */
    static void roar(Facsimile f, double radius) {
        if (!(f.level() instanceof ServerLevel sl)) return;
        Vec3 at = f.position();
        AABB box = f.getBoundingBox().inflate(radius, 2, radius);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !FacsimileCombat.spares(f, e)
                && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            Vec3 to = e.position().subtract(at);
            double flat = Math.sqrt(to.x * to.x + to.z * to.z);
            if (flat > radius + f.getBbWidth() / 2) continue;
            double push = 1.1 * (1 - 0.5 * flat / (radius + f.getBbWidth() / 2));
            Vec3 out = flat < 1e-3 ? new Vec3(1, 0, 0) : new Vec3(to.x / flat, 0, to.z / flat);
            e.setDeltaMovement(e.getDeltaMovement().add(out.x * push, 0.35, out.z * push));
            e.hurtMarked = true;
            if (e instanceof Player p) {
                if (p.isBlocking()) p.disableShield(true);
                else p.getCooldowns().addCooldown(net.minecraft.world.item.Items.SHIELD, 60);
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false), f);
            }
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0), f);
        }
        if (ForgeEventFactory.getMobGriefingEvent(sl, f)) {
            int r = (int) Math.ceil(Math.min(radius, 5));
            BlockPos c = f.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -1, -r), c.offset(r, (int) Math.ceil(f.getBbHeight()) + 1, r))) {
                if (p.distSqr(c) > r * r) continue;
                BlockState st = sl.getBlockState(p);
                if (st.is(ROAR_BREAKS)) sl.destroyBlock(p.immutable(), true, f);
            }
        }
        for (int i = 0; i < 3; i++) {
            sl.sendParticles(ParticleTypes.SONIC_BOOM, at.x, f.getEyeY() - 0.3, at.z, 1, 0, 0, 0, 0);
        }
        sl.sendParticles(ParticleTypes.SCULK_SOUL, at.x, f.getY(0.6), at.z, 24, f.getBbWidth() * 0.5, f.getBbHeight() * 0.3, f.getBbWidth() * 0.5, 0.06);
    }

    /** Hurls what it holds: away in front of it and up, hard. The landing does the rest. */
    static void hurl(Facsimile f, LivingEntity v, float damage) {
        Vec3 look = f.getLookAngle();
        double flat = Math.sqrt(look.x * look.x + look.z * look.z);
        Vec3 out = flat < 1e-3 ? new Vec3(0, 0, 1) : new Vec3(look.x / flat, 0, look.z / flat);
        v.hurt(f.damageSources().mobAttack(f), damage);
        v.setDeltaMovement(out.x * 1.9, 0.75, out.z * 1.9);
        v.hurtMarked = true;
        f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }
}
