package com.jams.relicforge.rite;

import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.core.rite.Rite;
import net.minecraft.world.entity.LivingEntity;

/**
 * What a rite kind does in the world (rf58): the Minecraft half of a core
 * {@link com.jams.relicforge.core.rite.RiteKind}. Register one per kind with {@link RiteRuntime#register};
 * a kind with none (a datapack one) runs its composed effects ({@link ComposedRiteHandler}).
 */
public interface RiteHandler {
    /**
     * The relic was cast and its delivery performs the rite (trigger {@link Rite#CAST}).
     *
     * @return what the cast hit, for its payloads (none: the rite was the whole cast)
     */
    default Targeting.Hit cast(CastContext ctx, Rite rite) {
        return Targeting.Hit.none();
    }

    /**
     * Something set the rite off: {@link Rite#KILL} (the relic killed {@code subject}), {@link Rite#MARKED}
     * ({@code subject} died with full stacks) or {@link Rite#CONSUME} (full stacks were spent on it).
     * {@code ctx} is cast as the relic's owner.
     */
    default void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {}
}
