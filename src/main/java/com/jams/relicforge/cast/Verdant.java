package com.jams.relicforge.cast;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.effect.VerdantRules;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The verdant element at work (rf96, {@link VerdantRules}): its hits root what they strike in vines that
 * burst out of the ground, and where it strikes the ground things grow for real, as bone meal would
 * (only where the caster could use bone meal, and only for players).
 */
public final class Verdant {
    private Verdant() {}

    private static final Map<UUID, Long> FREE_UNTIL = new ConcurrentHashMap<>();

    public static boolean is(CastContext ctx) {
        return ElementBook.any(ctx.genome().elements(), "verdant");
    }

    /** A verdant hit landed on {@code target}: vines hold it a moment, unless it only just broke free. */
    public static void entangle(CastContext ctx, LivingEntity target) {
        if (!is(ctx) || ctx.depth() > 0 || !target.isAlive() || EffectPrimitives.boss(target)) return;
        if (!VerdantRules.roots(ctx.intensity())) return;
        long now = ctx.level().getGameTime();
        Long free = FREE_UNTIL.get(target.getUUID());
        if (free != null && now < free) return;
        int ticks = com.jams.relicforge.stats.StatEffects.statusTicks(target, ModEffects.ROOTED.get(),
                VerdantRules.rootTicks(ctx.intensity(), ctx.sustained()));
        if (ticks <= 0) return;
        target.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, false, true));
        target.setDeltaMovement(target.getDeltaMovement().multiply(0, 1, 0));
        target.hurtMarked = true;
        FREE_UNTIL.put(target.getUUID(), now + ticks + VerdantRules.IMMUNE_TICKS);
        if (FREE_UNTIL.size() > 256) FREE_UNTIL.values().removeIf(t -> t < now);
        Visuals.vines(ctx, target, ticks);
    }

    /** A verdant power struck the ground at {@code point}: crops, saplings and grass round it grow. */
    public static void grow(CastContext ctx, Vec3 point, double radius) {
        if (!is(ctx) || ctx.depth() > 0) return;
        if (ctx.sustained() && ctx.caster().tickCount % VerdantRules.SUSTAINED_GROW_EVERY != 0) return;
        double r = VerdantRules.growRadius(radius);
        Visuals.sprout(ctx, point, r);
        if (!(ctx.caster() instanceof Player player)) return;
        ServerLevel level = ctx.level();
        BlockPos centre = BlockPos.containing(point);
        int reach = (int) Math.ceil(r);
        List<BlockPos> growable = new ArrayList<>();
        ItemStack meal = new ItemStack(Items.BONE_MEAL);
        for (BlockPos p : BlockPos.betweenClosed(centre.offset(-reach, -2, -reach), centre.offset(reach, 1, reach))) {
            if (p.distToCenterSqr(point) > r * r + 1) continue;
            BlockState state = level.getBlockState(p);
            if (!(state.getBlock() instanceof BonemealableBlock b) || !b.isValidBonemealTarget(level, p, state, false)) continue;
            if (!player.mayUseItemAt(p, Direction.UP, meal)) continue;
            growable.add(p.immutable());
        }
        Collections.shuffle(growable, new java.util.Random(level.getGameTime()));
        int grown = 0;
        for (BlockPos p : growable) {
            if (grown >= VerdantRules.GROW_LIMIT) break;
            BlockState state = level.getBlockState(p);
            if (!(state.getBlock() instanceof BonemealableBlock b) || !b.isValidBonemealTarget(level, p, state, false)) continue;
            if (b.isBonemealSuccess(level, level.random, p, state)) b.performBonemeal(level, level.random, p, state);
            level.levelEvent(1505, p, 0); // bone meal's own sparkle where it took
            grown++;
        }
    }
}
