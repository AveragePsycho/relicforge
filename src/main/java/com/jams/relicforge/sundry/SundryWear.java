package com.jams.relicforge.sundry;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryRules;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Uses on a sundry's stack (S3 A): spending one, the wait between two, a Common or Uncommon crumbling with its last, a Rare
 * going dull and waking with the dawn, a Fabled or Mythic charging back while carried. Only what changed is written, so a
 * carried sundry doesn't rewrite its tag every tick.
 */
public final class SundryWear {
    private SundryWear() {}

    /** Whether it has a use and its wait is over; refuses with the thunk when not. */
    static boolean ready(ServerPlayer p, ItemStack stack) {
        if (p.getAbilities().instabuild) return true;
        if (SundryNbt.uses(stack) > 0 && p.level().getGameTime() >= SundryNbt.readyAt(stack)) return true;
        com.jams.relicforge.juice.Juice.refused(p, SundryCaster.NO_SEAT, com.jams.relicforge.core.juice.JuiceRules.Refusal.COOLDOWN);
        return false;
    }

    /**
     * One use spent: the wait starts; with none left a Common or Uncommon crumbles (the stack shrinks), a Rare goes dull. A
     * Mythic spent before it was full may let its calamity loose (S11 A), and that takes every use it has left.
     */
    static void spend(ServerPlayer p, ItemStack stack, SundryGenome g) {
        com.jams.relicforge.journey.Journeys.touch(p, "sundry");
        if (p.getAbilities().instabuild) return;
        long now = p.level().getGameTime();
        int uses = SundryNbt.uses(stack), max = SundryNbt.maxUses(stack);
        if (g.rarity() == Rarity.MYTHIC && uses < max && g.relic().rank().hasCalamity()
                && p.getRandom().nextDouble() < SundryRules.MYTHIC_HASTE_CALAMITY
                && com.jams.relicforge.rank.CalamityService.unleashLoose(p, g.relic())) {
            uses = 1; // the calamity takes the rest
        }
        SundryNbt.setUses(stack, uses - 1);
        SundryNbt.setWait(stack, now, SundryRules.cooldownTicks(SundryCaster.profile(g.relic()).cooldownTicks()));
        SundryKnowledge.used(p, g);
        if (SundryRules.wear(g.rarity()) == SundryRules.Wear.DULL) SundryNbt.setDullDay(stack, day(p.level())); // the next dawn gives one back
        com.jams.relicforge.advancement.CodeAdvancements.award(p, "workshop/sundry_first");
        if (uses - 1 > 0) {
            if (SundryRules.wear(g.rarity()) == SundryRules.Wear.RECHARGE && SundryNbt.chargeFrom(stack) <= 0) SundryNbt.setChargeFrom(stack, now);
            return;
        }
        switch (SundryRules.wear(g.rarity())) {
            case CRUMBLE -> crumble(p, stack, g);
            case DULL -> {
                SundryNbt.setDullDay(stack, day(p.level()));
                p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6f, 0.5f);
            }
            case RECHARGE -> { if (SundryNbt.chargeFrom(stack) <= 0) SundryNbt.setChargeFrom(stack, now); }
        }
    }

    /** Its last use gone: it breaks the way its body would (the figurine cracks, the stone powders, the food is eaten). */
    static void crumble(ServerPlayer p, ItemStack stack, SundryGenome g) {
        ServerLevel level = p.serverLevel();
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack.copyWithCount(1)), p.getX(), p.getEyeY() - 0.3, p.getZ(),
                14, 0.2, 0.2, 0.2, 0.08);
        level.playSound(null, p.blockPosition(), breakSound(g.chassis()), SoundSource.PLAYERS, 0.9f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        stack.shrink(1);
    }

    static SoundEvent breakSound(Chassis c) {
        return switch (c) {
            case FIGURINE -> SoundEvents.DECORATED_POT_SHATTER;
            case PACKET, CHARGE -> SoundEvents.GRAVEL_BREAK;
            case RATION -> SoundEvents.PLAYER_BURP;
            case FUSE -> SoundEvents.FIRE_EXTINGUISH;
            case STONE -> SoundEvents.AMETHYST_CLUSTER_BREAK;
            case LENS -> SoundEvents.GLASS_BREAK;
            case BELL -> SoundEvents.CHAIN_BREAK;
        };
    }

    /** While carried: a Rare short of uses gets one back each dawn; a Fabled or Mythic gets one back each recharge. */
    static void tick(ItemStack stack, Level level, SundryGenome g) {
        int uses = SundryNbt.uses(stack), max = SundryNbt.maxUses(stack);
        if (uses >= max) {
            if (SundryNbt.chargeFrom(stack) > 0) SundryNbt.setChargeFrom(stack, 0);
            return;
        }
        switch (SundryRules.wear(g.rarity())) {
            case DULL -> {
                if (day(level) > SundryNbt.dullDay(stack)) {
                    SundryNbt.setUses(stack, uses + 1);
                    SundryNbt.setDullDay(stack, day(level));
                }
            }
            case RECHARGE -> {
                long now = level.getGameTime(), from = SundryNbt.chargeFrom(stack);
                if (from <= 0) {
                    SundryNbt.setChargeFrom(stack, now);
                    return;
                }
                int every = SundryRules.rechargeTicks(g.rarity(), SundryCaster.profile(g.relic()).cost(),
                        SundryRules.quick(g.relic(), com.jams.relicforge.RelicContent.pool()));
                if (every > 0 && now - from >= every) {
                    SundryNbt.setUses(stack, uses + 1);
                    SundryNbt.setChargeFrom(stack, uses + 1 >= max ? 0 : from + every); // no drift from the once-a-second look
                }
            }
            default -> {}
        }
    }

    /** The world's day count; a new one starts at dawn. */
    static long day(Level level) {
        return Math.floorDiv(level.getDayTime(), 24000L);
    }
}
