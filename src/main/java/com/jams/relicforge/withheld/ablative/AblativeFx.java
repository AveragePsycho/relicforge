package com.jams.relicforge.withheld.ablative;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.AblativeRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Ablative suite's payloads, motifs and deliveries in the world (Withheld Index S6): riveted (pinned to the block
 * behind it), stripped (armour off, stacking), scrap (a plate shed for the caster's stock), last_plate, the spall cone's
 * shrapnel and the rivet gun's pin.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AblativeFx {
    private AblativeFx() {}

    static final BlockParticleOption SHRAPNEL = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
    private static final UUID STRIP = UUID.fromString("3e1d9a77-5b20-4c6e-8f14-6a0c2d9b7e31");
    /** stripped: stacks on a creature, and when the last came. */
    private static final Map<UUID, int[]> STRIPS = new ConcurrentHashMap<>();

    /** Iron flying from {@code a} to {@code b}. */
    public static void shrapnel(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.max(2, Math.min(24, d.length() * 1.5));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.add(d.scale(i / (double) n));
            level.sendParticles(SHRAPNEL, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
        }
        SceneFx.play(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, b, 0.3f, 2); // was CRIT
    }

    /** riveted: pinned for {@code ticks} to the block behind it (from the caster), if one's within reach. */
    public static void rivet(CastContext ctx, LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level) || EffectPrimitives.boss(target)) return;
        Vec3 away = target.position().subtract(ctx.caster().position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1.0e-4) return;
        away = away.normalize();
        Vec3 c = target.getBoundingBox().getCenter();
        for (double d = 0.5; d <= AblativeRules.PIN + target.getBbWidth() / 2; d += 0.5) {
            BlockPos q = BlockPos.containing(c.add(away.scale(d)));
            if (!level.getBlockState(q).isSolidRender(level, q)) continue;
            Vec3 flush = Vec3.atCenterOf(q).subtract(away.scale(0.5 + target.getBbWidth() / 2));
            target.teleportTo(flush.x, target.getY(), flush.z);
            target.setDeltaMovement(0, 0, 0);
            target.hurtMarked = true;
            target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true), ctx.caster());
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, c, 0.3f, 3); // was CRIT
            RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.6f, 1.6f);
            return;
        }
    }

    /** stripped: two armour points off for {@code ticks}, stacking five times. */
    public static void strip(LivingEntity target, int ticks) {
        if (!(target.level() instanceof ServerLevel level)) return;
        AttributeInstance armour = target.getAttribute(Attributes.ARMOR);
        if (armour == null) return;
        int now = (int) level.getGameTime();
        int[] st = STRIPS.compute(target.getUUID(), (k, v) -> v == null ? new int[]{1, now} : new int[]{Math.min(AblativeRules.STRIP_MAX, v[0] + 1), now});
        armour.removeModifier(STRIP);
        armour.addTransientModifier(new AttributeModifier(STRIP, "Stripped", -AblativeRules.STRIP * st[0], AttributeModifier.Operation.ADDITION));
        level.sendParticles(SHRAPNEL, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 6 + 2 * st[0], 0.3, 0.3, 0.3, 0.05);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.8f, 0.6f);
        RelicScheduler.later(ticks, () -> {
            int[] cur = STRIPS.get(target.getUUID());
            if (cur == null || cur[1] != now) return;
            STRIPS.remove(target.getUUID());
            AttributeInstance a = target.getAttribute(Attributes.ARMOR);
            if (a != null) a.removeModifier(STRIP);
        });
    }

    /** scrap: a plate comes off it and flies to the caster, as plating stock. */
    public static void scrap(CastContext ctx, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        shrapnel(level, target.getBoundingBox().getCenter(), ctx.caster().getBoundingBox().getCenter());
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_BREAK, SoundSource.PLAYERS, 0.4f, 1.5f);
        AblativeService.addStock(ctx.caster(), 1);
    }

    /** last_plate: with one plate left, the hit lands again. */
    public static void lastPlate(CastContext ctx, LivingEntity target, double share) {
        if (AblativeService.plates(ctx.caster()) != 1) return;
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", share), target, target.position());
        if (target.level() instanceof ServerLevel level)
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.MILL_SPARK, new Vec3(target.getX(), target.getY() + 1, target.getZ()), 0.45f, 3); // was CRIT
    }

    /** spall: the cone's shrapnel, flying out at what it hit. */
    public static void spall(CastContext ctx, java.util.List<LivingEntity> hits, Vec3 from, Vec3 look, double range) {
        if (!(ctx.caster().level() instanceof ServerLevel level)) return;
        for (int i = 0; i < 8; i++) {
            Vec3 spread = look.add((level.random.nextDouble() - 0.5) * 0.8, (level.random.nextDouble() - 0.5) * 0.4, (level.random.nextDouble() - 0.5) * 0.8);
            shrapnel(level, from, from.add(spread.normalize().scale(range)));
        }
        for (LivingEntity e : hits) shrapnel(level, from, e.getBoundingBox().getCenter());
        RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.ANVIL_BREAK, SoundSource.PLAYERS, 0.7f, 1.2f);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        STRIPS.clear();
    }
}
