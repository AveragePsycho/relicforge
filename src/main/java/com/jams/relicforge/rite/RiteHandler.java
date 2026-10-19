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
     * ({@code subject} died with full stacks), {@link Rite#CONSUME} (full stacks were spent on it) or
     * {@link Rite#HIT} (the relic hit it, rf63).
     * {@code ctx} is cast as the relic's owner.
     */
    default void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {}

    /**
     * What a cast of this rite could do right now (rf72), for {@link com.jams.relicforge.cast.PressBindings}:
     * a rite with more than one thing to do on a cast lists them here and reads which one the press
     * chose with {@code PressBindings.taken}. None (the default): the cast just performs the rite.
     */
    default java.util.List<com.jams.relicforge.core.cast.CastBindings.Action> actions(
            net.minecraft.server.level.ServerPlayer player, com.jams.relicforge.core.relic.RelicGenome genome, Rite rite) {
        return java.util.List.of();
    }

    /**
     * What this press would refuse with, asked before anything is paid (CastingService.press, after the cooldown): a
     * press of the rite's {@code action} (its {@link com.jams.relicforge.cast.PressBindings} id; null: no action of
     * the rite's own took the press) that would do nothing is turned away with this, and no Mana, resource or cooldown is
     * spent. Null (the default): the press goes ahead. Must not change state.
     */
    @javax.annotation.Nullable
    default net.minecraft.network.chat.Component refusal(net.minecraft.server.level.ServerPlayer player,
            com.jams.relicforge.core.relic.RelicGenome genome, Rite rite, @javax.annotation.Nullable String action) {
        return null;
    }

    /**
     * The chance that a hit on {@code target} sets off a {@link Rite#HIT} rite (rf64). By default the
     * rite's own {@code chance}; a kind may weigh it by the target (dominion: the weaker, the likelier).
     */
    default double hitChance(Rite rite, LivingEntity target) {
        return rite.num("chance", Rite.DEFAULT_HIT_CHANCE);
    }

    /**
     * A blow is about to kill the relic's bearer ({@code ctx.caster()}) and the rite fires on that
     * ({@link Rite#FATAL}, rf63). The bearer is still alive, at whatever health the blow left.
     *
     * @return whether the rite saved them: the death is then cancelled (the handler must leave them
     *         with some health); false lets it happen
     */
    default boolean fatal(CastContext ctx, Rite rite) {
        trigger(ctx, rite, Rite.FATAL, ctx.caster());
        return false;
    }

    /**
     * The page this rite adds to its relic's panel (rf83), or null for none: describe what the player
     * may set as widgets (core.ui.panel.Widgets) and {@link #apply} what they do. {@code view} is this
     * player's panel view (which room is open and the like); {@code stack} is the relic's own stack.
     */
    default com.jams.relicforge.core.ui.panel.Page panel(net.minecraft.server.level.ServerPlayer player,
            net.minecraft.world.item.ItemStack stack, com.jams.relicforge.core.relic.RelicGenome genome, Rite rite,
            java.util.Map<String, String> view) {
        return null;
    }

    /**
     * A player used the rite's panel page (rf83). {@code action} has already been checked against the
     * page as {@link #panel} builds it now, so it names a widget the page offers, enabled, with a value it
     * allows; the handler still checks anything that depends on the world.
     */
    default void apply(net.minecraft.server.level.ServerPlayer player, net.minecraft.world.item.ItemStack stack,
            com.jams.relicforge.core.relic.RelicGenome genome, Rite rite, com.jams.relicforge.core.ui.panel.PanelAction action,
            java.util.Map<String, String> view) {}
}
