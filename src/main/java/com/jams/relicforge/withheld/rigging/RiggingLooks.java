package com.jams.relicforge.withheld.rigging;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectRunner;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.withheld.RiggingRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Rigging suite's two delivery looks (core.cast.DeliverySpec "flyline" and "sandbag"): where the cast comes from is
 * the roof over the aim, or the loft high above it in the open (RiggingFx#anchor).
 */
public final class RiggingLooks {
    private RiggingLooks() {}

    /** Flyline: a line drops from above onto the aim; what's under it is snatched up off its feet as the cast lands. */
    public static Targeting.Hit flyline(CastContext ctx, Vec3 point, double radius) {
        Vec3 top = RiggingFx.anchor(ctx.level(), point);
        Visuals.look(ctx, "flyline", top, point, radius, 0);
        RiggingFx.rope(ctx.level(), top, point);
        RelicSounds.play(ctx.level(), point.x, point.y, point.z, SoundEvents.LEASH_KNOT_PLACE, SoundSource.PLAYERS, 1f, 0.7f);
        List<LivingEntity> hit = Targeting.inArea(ctx, point, radius);
        for (LivingEntity e : hit) {
            if (e == ctx.caster() || com.jams.relicforge.cast.EffectPrimitives.boss(e)) continue;
            e.setDeltaMovement(e.getDeltaMovement().multiply(0.4, 0, 0.4).add(0, 0.55, 0));
            e.hurtMarked = true;
        }
        return new Targeting.Hit(hit, point, 1.0, false);
    }

    /**
     * Sandbag: a weight let go from the roof or the loft over the aim. It lands {@link RiggingRules#fallTicks} later on
     * what's there, harder the further it fell (RiggingRules#sandbagPower), and leaves the bag where it lands a moment.
     */
    public static void sandbag(CastContext ctx, Vec3 point, double radius) {
        Vec3 top = RiggingFx.anchor(ctx.level(), point);
        double drop = top.y - point.y;
        int ticks = RiggingRules.fallTicks(drop);
        double power = RiggingRules.sandbagPower(drop);
        Visuals.look(ctx, "sandbag", point, top, radius, 0);
        RelicSounds.play(ctx.level(), top.x, top.y, top.z, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.PLAYERS, 0.8f, 0.9f);
        RelicScheduler.later(ticks, () -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != ctx.level()) return;
            Visuals.look(ctx, "sandbag", point, point, radius, 1);
            RelicSounds.play(ctx.level(), point.x, point.y, point.z, SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1.6f, 0.5f);
            RelicSounds.play(ctx.level(), point.x, point.y, point.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 0.4f);
            CastContext hard = ctx.withIntensity(ctx.intensity() * power);
            List<LivingEntity> hit = Targeting.inArea(hard, point, radius);
            EffectRunner.resolve(hard, hit, point, false);
            if (ctx.caster() instanceof net.minecraft.server.level.ServerPlayer p) RiggingService.sandbagDown(p, point);
        });
    }
}
