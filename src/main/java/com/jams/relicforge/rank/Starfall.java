package com.jams.relicforge.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.StarfallCalamity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Starfall (rf124, core.rank.StarfallCalamity): a mark on the ground where you look, a light growing in
 * the sky over it, then a meteor of the relic's own material comes down and gouges a crater. Everything
 * near takes the relic's payload at the impact's strength, falling off to the rim, and is flung away.
 * What the crater took grows back bottom up after {@link #REGROW_SECONDS} unless the relic keeps its
 * terrain (permanent_terrain), and never over anything put there since.
 */
final class Starfall {
    private Starfall() {}

    /** Ticks the meteor is seen falling before it lands. */
    static final int FALL_TICKS = 14;
    static final int REGROW_SECONDS = 45;
    /** How far the blast reaches, as crater radii. */
    static final double BLAST = 2.2;

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        double range = c.num("range", 48);
        HitResult hit = p.pick(range, 1f, false);
        if (!(hit instanceof BlockHitResult bh) || hit.getType() == HitResult.Type.MISS) {
            CalamityService.bar(p, Component.translatable("message.relicforge.calamity.starfall.nowhere"), ChatFormatting.GRAY);
            return false;
        }
        Vec3 at = bh.getLocation();
        int crater = c.integer("crater", 3);
        int delay = (int) Math.round(c.num("delay", 2.5) * 20);
        ServerLevel level = ctx.level();
        // Where it comes from: high behind the caster, so it's seen crossing the sky toward the mark.
        Vec3 back = new Vec3(p.getLookAngle().x, 0, p.getLookAngle().z);
        back = back.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : back.normalize();
        Vec3 from = at.add(back.scale(-26)).add(0, 52, 0);
        Visuals.send(level, VfxPacket.Kind.STAR_MARK, ctx.genome(), at, from, crater, delay);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5f, 0.5f);
        RelicScheduler.later(Math.max(1, delay - FALL_TICKS), () -> {
            Visuals.send(level, VfxPacket.Kind.STAR_FALL, ctx.genome(), from, at, crater, FALL_TICKS);
            RelicSounds.play(level, at.x, at.y + 20, at.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.PLAYERS, 3f, 0.4f);
        });
        RelicScheduler.later(delay, () -> {
            impact(ctx, c, at, crater);
            CalamityService.ended(p, ctx.genome());
        });
        return true;
    };

    private static void impact(CastContext ctx, Rite c, Vec3 at, int crater) {
        ServerLevel level = ctx.level();
        // The look first, while the blocks are still there to be thrown.
        Visuals.send(level, VfxPacket.Kind.STAR_IMPACT, ctx.genome(), at, at, crater, 0);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 4f, 0.5f);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2f, 0.5f);
        double blast = crater * BLAST, impact = c.num("impact", 2.5);
        for (LivingEntity e : Targeting.inArea(ctx, at, blast)) {
            double d = e.position().distanceTo(at);
            double falloff = 1 - 0.6 * Math.min(1, d / blast);
            PayloadApplier.applyTo(ctx.withIntensity(impact * falloff), e);
            Vec3 away = e.position().subtract(at);
            away = away.lengthSqr() < 1e-4 ? new Vec3(0, 1, 0) : away.normalize();
            e.push(away.x * 1.4 * falloff, 0.7 + 0.5 * falloff, away.z * 1.4 * falloff);
            e.hurtMarked = true;
        }
        dig(ctx, at, crater);
    }

    /** Takes out a bowl of ground and schedules it to grow back (Earthworks). */
    private static void dig(CastContext ctx, Vec3 at, int crater) {
        ServerLevel level = ctx.level();
        boolean fire = ElementBook.any(ctx.genome().elements(), "fire");
        // The bowl is a sphere sunk a little below the strike, so its lip sits at ground level.
        Vec3 centre = at.add(0, crater * 0.45, 0);
        BlockPos c = BlockPos.containing(centre);
        int r = crater + 1;
        List<BlockPos> bowl = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r - 1, -r), c.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceTo(centre) <= crater + 0.35) bowl.add(pos.immutable());
        }
        List<Earthworks.Taken> taken = Earthworks.take(ctx, bowl);
        if (taken.isEmpty()) return;
        // A scorched rim for a fire relic.
        if (fire) {
            for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, 1, r))) {
                if (level.random.nextFloat() < 0.15f && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                        && com.jams.relicforge.cast.Casters.mayEdit(ctx, pos.immutable(), Blocks.FIRE.defaultBlockState())) {
                    // rf295: fire spreads, so it asks the claims first, like any other placed block.
                    level.setBlock(pos, Blocks.FIRE.defaultBlockState(), 3);
                }
            }
        }
        if (!Earthworks.keeps(ctx)) Earthworks.regrow(ctx, taken, REGROW_SECONDS * 20);
    }

    static String id() {
        return StarfallCalamity.ID;
    }
}
