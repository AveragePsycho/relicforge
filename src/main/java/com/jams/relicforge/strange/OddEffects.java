package com.jams.relicforge.strange;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Strange side step 3 (RM2, RM4, RM5, RM7): the Off-Plan floors' odd payloads that need no state of their own. Each is
 * reached through cast.EffectPrimitives, which has already spared bosses and anyone the caster may not harm.
 */
public final class OddEffects {
    private OddEffects() {}

    /** Upside Down: strong levitation for a moment, so it falls up (into the ceiling, or the sky) and then back down. */
    public static void fallUp(CastContext ctx, LivingEntity target, int ticks) {
        target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, Math.max(10, ticks), 3, false, false), ctx.caster());
        target.setDeltaMovement(target.getDeltaMovement().multiply(1, 0, 1).add(0, 0.45, 0));
        target.hurtMarked = true;
        RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.6f, 0.4f);
    }

    /** How far from a Crew-mate Wrong Number looks for whatever is fighting them. */
    static final double LINE_REACH = 16;

    /**
     * Wrong Number: the hit goes through to whatever is fighting one of the caster's Crew-mates in this dimension (one
     * picked at random), or, with nobody on the line, to the target after all. Two rings: one where it lands, one at the
     * caster.
     */
    public static void wrongNumber(CastContext ctx, LivingEntity target, double share) {
        double amount = ctx.profile().damage() * share;
        LivingEntity hit = target;
        if (ctx.caster() instanceof ServerPlayer p) {
            List<ServerPlayer> line = com.jams.relicforge.party.Crews.mates(p).stream()
                    .filter(m -> m.level() == p.level() && m.isAlive() && !m.isSpectator()).toList();
            if (!line.isEmpty()) {
                ServerPlayer mate = line.get(p.getRandom().nextInt(line.size()));
                LivingEntity foe = com.jams.relicforge.support.Allies.nearestFoe(mate, LINE_REACH);
                if (foe != null && Targeting.isValidTarget(ctx, foe)) hit = foe;
            }
        }
        ring(ctx.level(), hit.position());
        if (hit != target) ring(ctx.level(), ctx.caster().position());
        hit.invulnerableTime = 0;
        AfflictionService.damage(ctx, hit, amount);
    }

    private static void ring(ServerLevel level, Vec3 at) {
        RelicSounds.play(level, at.x, at.y, at.z, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.PLAYERS, 0.7f, 1.6f);
        com.jams.relicforge.effect.RelicScheduler.later(4, () ->
                RelicSounds.play(level, at.x, at.y, at.z, com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.PLAYERS, 0.7f, 1.6f));
    }

    /** How long a Head Count twin stands still among its own side before it turns. */
    static final int TWIN_WAIT = 60;

    /**
     * Head Count: a twin of the creature it hits stands up beside it, the caster's summon (no drops, gone on its own
     * clock), dazed for {@link #TWIN_WAIT} ticks so it stands among its own kind before it turns on them. Never a player's,
     * nor a twin's twin.
     */
    public static void headCount(CastContext ctx, LivingEntity target, int ticks) {
        if (!(target instanceof Mob) || target instanceof Player || com.jams.relicforge.effect.Summons.summoned(target)) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(target.getType());
        if (id == null) return;
        Vec3 side = ctx.caster().position().subtract(target.position()).cross(new Vec3(0, 1, 0));
        Vec3 at = target.position().add(side.lengthSqr() < 1e-4 ? new Vec3(1.2, 0, 0) : side.normalize().scale(1.2));
        for (LivingEntity twin : com.jams.relicforge.effect.Summons.summon(ctx, EffectSpec.of("summon", "entity", id.toString()), at, ticks)) {
            twin.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), TWIN_WAIT, 0, false, false));
            twin.setYRot(target.getYRot());
            twin.setYHeadRot(target.getYHeadRot());
        }
    }

    /**
     * Fold Over: what it hits lands at the mirror point on the caster's far side, as far off, facing away. Only where
     * there is room and the caster could see the spot (never folded through a wall); the height is the target's own, a
     * block up or down if that's what it takes.
     */
    public static void foldOver(CastContext ctx, LivingEntity target) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        Vec3 c = caster.position(), t = target.position();
        double dx = 2 * (c.x - t.x), dz = 2 * (c.z - t.z);
        for (double dy : new double[]{0, 1, -1, 2}) {
            Vec3 to = t.add(dx, dy, dz);
            AABB box = target.getBoundingBox().move(dx, dy, dz);
            if (!level.noCollision(target, box) || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(to))) continue;
            Vec3 eye = caster.getEyePosition(), mid = to.add(0, target.getBbHeight() / 2, 0);
            if (level.clip(new ClipContext(eye, mid, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType() != HitResult.Type.MISS) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(-(to.x - c.x), to.z - c.z)); // facing on, away from the caster
            RelicSounds.play(level, t.x, t.y, t.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.6f);
            if (target instanceof ServerPlayer p) p.teleportTo(level, to.x, to.y, to.z, yaw, p.getXRot());
            else {
                target.teleportTo(to.x, to.y, to.z);
                target.setYRot(yaw);
                target.setYHeadRot(yaw);
                target.setYBodyRot(yaw);
            }
            target.fallDistance = 0;
            RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0f, 0.8f);
            return;
        }
    }
}
