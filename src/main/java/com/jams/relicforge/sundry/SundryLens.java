package com.jams.relicforge.sundry;

import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.core.sundry.SundryRules;
import com.jams.relicforge.effect.RelicScheduler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * A lens (S8 A): a beam, cone or channel roll, held like a spyglass. It pulses as a held relic would and spends a use as the
 * hold starts and every {@link SundryRules#LENS_TICKS_PER_USE} ticks after; letting go, running dry or being silenced ends it.
 */
final class SundryLens {
    private SundryLens() {}

    /** Tick {@code held} of a hold; false to stop it. */
    static boolean held(ServerPlayer p, ItemStack stack, SundryGenome g, int held) {
        if (held <= 0) return true;
        if (com.jams.relicforge.effect.NullZones.silenced(p) || com.jams.relicforge.effect.NullZones.nullified(p)) return false;
        if ((held - 1) % SundryRules.LENS_TICKS_PER_USE == 0) {
            if (!p.getAbilities().instabuild && SundryNbt.uses(stack) <= 0) return false;
            SundryWear.spend(p, stack, g);
        }
        int interval = SundryCaster.pulseTicks(g.relic());
        if (held % interval == 0) SundryCaster.pulse(p, g.relic(), interval);
        return !stack.isEmpty();
    }

    /** From the Kit: one use's worth of hold, with no hand on it. */
    static void loose(ServerPlayer p, ItemStack stack, SundryGenome g) {
        SundryWear.spend(p, stack, g);
        int interval = SundryCaster.pulseTicks(g.relic());
        for (int t = interval; t <= SundryRules.LENS_TICKS_PER_USE; t += interval) {
            RelicScheduler.later(t, () -> {
                if (!p.isAlive() || p.isRemoved() || com.jams.relicforge.effect.NullZones.silenced(p)) return;
                SundryCaster.pulse(p, g.relic(), interval);
            });
        }
    }
}
