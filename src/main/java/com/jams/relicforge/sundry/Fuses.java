package com.jams.relicforge.sundry;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.role.Triggers;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SundryGenome;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Armed fuses (design v2.1, a reactive roll): carried anywhere in the inventory or the Kit, an armed fuse hears the moments
 * gear rules hear (artifact.ArtifactRules.fire: struck, low health, a hard landing, a sprint starting, a dodge) and goes off
 * once on its own trigger, spending a use and disarming. Arming again is a right-click.
 */
public final class Fuses {
    private Fuses() {}

    /** Called from ArtifactRules.fire with every moment it hears. */
    public static void heard(ServerPlayer p, String when, @Nullable LivingEntity target, @Nullable Vec3 at) {
        if (!p.isAlive() || p.isSpectator() || com.jams.relicforge.party.CrewDowned.down(p)
                || p.hasEffect(com.jams.relicforge.registry.ModEffects.STUNNED.get())
                || com.jams.relicforge.effect.NullZones.silenced(p) || com.jams.relicforge.effect.NullZones.nullified(p)) return;
        for (ItemStack stack : SundryItem.carried(p)) {
            if (!(stack.getItem() instanceof SundryItem item) || item.chassis() != Chassis.FUSE || !SundryNbt.armed(stack)) continue;
            SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
            if (g == null) continue;
            Triggers.Spec t = Triggers.of(g.relic().trigger(), RelicContent.pool());
            if (!t.event().equals(when)) continue;
            if (when.equals("low_health") && p.getHealth() >= p.getMaxHealth() * t.health()) continue;
            if (p.level().getGameTime() < SundryNbt.readyAt(stack) || SundryNbt.uses(stack) <= 0) continue;
            if (!SundryCaster.fireReactive(p, g.relic(), target, at)) continue;
            SundryNbt.setArmed(stack, false);
            p.serverLevel().sendParticles(ParticleTypes.SMALL_FLAME, p.getX(), p.getY() + 1, p.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            p.level().playSound(null, p.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 0.5f, 1.8f);
            SundryWear.spend(p, stack, g);
            Kit.settle(p);
            return; // one fuse a moment
        }
    }
}
