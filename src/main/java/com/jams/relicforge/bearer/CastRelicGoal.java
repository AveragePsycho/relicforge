package com.jams.relicforge.bearer;

import com.jams.relicforge.core.bearer.BearerRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.Optional;

/**
 * The casting half of a relic bearer's AI. Every few ticks in a fight it weighs its relics (see
 * {@link BearerRules#choose}); when one is worth using it takes over movement and looking for the
 * wind-up and, for a channelled beam, while the beam is held. Otherwise the mob's own goals
 * (chase, melee, shoot) carry on as normal.
 */
public final class CastRelicGoal extends Goal {
    /** Ahead of melee and ranged attack goals (usually 1 to 4) so a wind-up isn't walked out of. */
    public static final int PRIORITY = 1;
    private static final int THINK_INTERVAL = 5;
    /** The shortest gap between two casts, so a mob with three relics doesn't unload them all at once. */
    private static final int MIN_GAP = 30;

    private final Mob mob;
    private int pending = -1;

    public CastRelicGoal(Mob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (mob.tickCount % THINK_INTERVAL != 0) return false;
        RelicBearer b = RelicBearer.get(mob).orElse(null);
        if (b == null || !b.bears() || b.busy()) return false; // rf258: busy counts a kit stepping on and a marked strike
        // A Facsimile in the middle of one of its own moves finishes it first.
        if (mob instanceof com.jams.relicforge.entity.Facsimile f && (f.move() != null || f.stilled())) return false;
        if (mob.level().getGameTime() - b.lastCast < MIN_GAP) return false;
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive()) return false;
        double distance = mob.distanceTo(target);
        BearerRules.Fight fight = new BearerRules.Fight(distance, mob.getHealth() / Math.max(1f, mob.getMaxHealth()),
                mob.getSensing().hasLineOfSight(target));
        Optional<BearerRules.Option> pick = BearerRules.choose(BearerService.options(mob, b), fight, mob.getRandom().nextDouble());
        if (pick.isEmpty()) return false;
        pending = pick.get().slot();
        return true;
    }

    @Override
    public void start() {
        int slot = pending;
        pending = -1;
        RelicBearer.get(mob).ifPresent(b -> {
            if (slot >= 0 && slot < b.count()) BearerService.begin(mob, b, slot);
        });
    }

    @Override
    public boolean canContinueToUse() {
        return RelicBearer.get(mob).map(b -> b.windingUp() || b.channeling >= 0).orElse(false);
    }

    @Override
    public void stop() {
        // An interrupted goal (another goal took over) lets the wind-up go without casting.
        RelicBearer.get(mob).ifPresent(b -> b.windupSlot = -1);
    }
}
