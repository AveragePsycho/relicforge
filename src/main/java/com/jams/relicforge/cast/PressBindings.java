package com.jams.relicforge.cast;

import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.CastBindings.Action;
import com.jams.relicforge.core.cast.CastBindings.Bindings;
import com.jams.relicforge.core.cast.CastBindings.Input;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.rite.RiteRuntime;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What this press of the cast key means (rf72, {@link CastBindings}). Everything a relic could do
 * on a press right now (its rite's actions, its sneak-cast secondary) is listed in one place and
 * given its input once, so no handler checks sneak on its own and shadows another. CastingService
 * resolves the press here; a rite handler reads the action it was given with {@link #taken}.
 */
public final class PressBindings {
    private PressBindings() {}

    /** Who chose what this tick: player to (game time, action id). */
    private record Choice(long time, String action) {}

    private static final Map<UUID, Choice> CHOSEN = new ConcurrentHashMap<>();

    /** The relic's secondary sits below every rite action: a rite's own controls come first. */
    static final int SECONDARY_PRIORITY = 1;

    /**
     * @param secondaryUseful the relic has a secondary and it would do something now (a detonation
     *                        with nothing marked nearby wouldn't, so it doesn't take the input)
     */
    public static Bindings of(ServerPlayer player, RelicGenome genome, boolean secondaryUseful) {
        return of(player, genome, secondaryUseful, false);
    }

    /**
     * @param orbiting the relic is an orbit and its ring is up: sneak-cast hurls a construct (rf89), above the
     *                 secondary, which is used with the ring down
     */
    public static Bindings of(ServerPlayer player, RelicGenome genome, boolean secondaryUseful, boolean orbiting) {
        List<Action> actions = new ArrayList<>(riteActions(player, genome));
        // Hanging on this relic's grapple (rf97b): casting it again lets go (sneak-cast if a rite already holds the plain press).
        if (com.jams.relicforge.effect.ChainService.grappling(player, genome.seed())) {
            actions.add(Action.of(com.jams.relicforge.core.control.ChainRules.RELEASE_ACTION,
                    com.jams.relicforge.core.control.ChainRules.RELEASE_PRIORITY, Input.CAST, Input.SNEAK_CAST));
        }
        if (secondaryUseful) actions.add(Action.of(CastBindings.SECONDARY, SECONDARY_PRIORITY, Input.SNEAK_CAST));
        // Polish P10: a Ravenous Edge with a full enough belly gorges on sneak-cast, whatever its rite's trigger.
        actions.addAll(com.jams.relicforge.core.rite.RavenousRite.actions(com.jams.relicforge.ravenous.RavenousService.canGorge(player, genome)));
        // rf112: World Shaper: while you look at your standing model, cast raises the land there, sneak-cast lowers it.
        if (genome.delivery().equals("world_shaper") && com.jams.relicforge.nav.Shaper.aimed(player)) {
            actions.add(Action.of(com.jams.relicforge.core.nav.SurveyRules.SHAPE_RAISE, com.jams.relicforge.core.nav.SurveyRules.SHAPE_PRIORITY, Input.CAST));
            actions.add(Action.of(com.jams.relicforge.core.nav.SurveyRules.SHAPE_LOWER, com.jams.relicforge.core.nav.SurveyRules.SHAPE_PRIORITY, Input.SNEAK_CAST));
        }
        // rf107: a waymark relic's sneak-cast drives its stake.
        if (genome.delivery().equals("waymark")) actions.add(Action.of(com.jams.relicforge.core.nav.SurveyRules.WAYMARK_ACTION,
                com.jams.relicforge.core.nav.SurveyRules.WAYMARK_PRIORITY, Input.SNEAK_CAST));
        // rf122: with a metamorph relic on, sneak-cast is its arms' move.
        if (genome.delivery().equals(com.jams.relicforge.core.shape.ShapeRoll.DELIVERY) && com.jams.relicforge.shape.ShapeService.on(player, genome.seed())) {
            actions.add(Action.of(com.jams.relicforge.core.shape.ShapeRules.MOVE_ACTION, com.jams.relicforge.core.shape.ShapeRules.MOVE_PRIORITY, Input.SNEAK_CAST));
        }
        // The martial set: follow a launch, rupture rend's marks (sneak-cast), call a thrown weapon home (either press).
        if (com.jams.relicforge.cast.martial.Martial.is(genome)) {
            if (com.jams.relicforge.cast.martial.Strikes.canFollow(player, genome)) actions.add(Action.of(
                    com.jams.relicforge.core.martial.MartialRules.FOLLOW_ACTION, com.jams.relicforge.core.martial.MartialRules.FOLLOW_PRIORITY, Input.SNEAK_CAST));
            if (com.jams.relicforge.cast.martial.Strikes.hasMarks(player, genome)) actions.add(Action.of(
                    com.jams.relicforge.core.martial.MartialRules.REND_ACTION, com.jams.relicforge.core.martial.MartialRules.REND_PRIORITY, Input.SNEAK_CAST));
            if (com.jams.relicforge.cast.martial.Reach.isOut(player, genome)) actions.add(Action.of(
                    com.jams.relicforge.core.martial.MartialRules.RECALL_ACTION, com.jams.relicforge.core.martial.MartialRules.RECALL_PRIORITY,
                    Input.CAST, Input.SNEAK_CAST));
        }
        // rf236: a payload's own sneak move ("input": "sneak") sits below everything else that wants sneak-cast.
        if (com.jams.relicforge.core.cast.PressRules.sneaks(EffectPrimitives.payloadEffects(genome))) {
            actions.add(Action.of(com.jams.relicforge.core.cast.PressRules.SNEAK_ACTION, com.jams.relicforge.core.cast.PressRules.SNEAK_PRIORITY, Input.SNEAK_CAST));
        }
        if (orbiting) actions.add(Action.of(com.jams.relicforge.core.conjure.OrbitSpec.LOOSE_ACTION,
                com.jams.relicforge.core.conjure.OrbitSpec.LOOSE_PRIORITY, Input.SNEAK_CAST));
        return CastBindings.assign(actions);
    }

    /**
     * What letting go of a held kinesis cast means (rf99): bound to sneak, the mass is shaped
     * ({@link com.jams.relicforge.core.kinesis.KinesisRules#SHAPE_ACTION}); otherwise it's hurled (null).
     */
    @Nullable
    public static String releaseAction(ServerPlayer player) {
        return CastBindings.assign(List.of(Action.of(com.jams.relicforge.core.kinesis.KinesisRules.SHAPE_ACTION,
                com.jams.relicforge.core.kinesis.KinesisRules.SHAPE_PRIORITY, Input.SNEAK_CAST))).idFor(input(player));
    }

    public static Input input(ServerPlayer player) {
        return player.isShiftKeyDown() ? Input.SNEAK_CAST : Input.CAST;
    }

    private static List<Action> riteActions(ServerPlayer player, RelicGenome genome) {
        Rite rite = genome.signature().rite();
        if (rite.none() || !rite.trigger().equals(Rite.CAST)) return List.of();
        return RiteRuntime.handler(rite.kind()).actions(player, genome, rite);
    }

    /** Notes the action this press resolved to, for the rite handler the cast reaches. */
    public static void choose(ServerPlayer player, @Nullable String action) {
        if (action == null) CHOSEN.remove(player.getUUID());
        else CHOSEN.put(player.getUUID(), new Choice(player.level().getGameTime(), action));
    }

    /**
     * The action this tick's press chose for {@code player}, if any, else what a plain press of the
     * rite's own actions would do (a cast that didn't come through a press). Consumed.
     */
    @Nullable
    public static String taken(ServerPlayer player, RelicGenome genome) {
        Choice c = CHOSEN.remove(player.getUUID());
        if (c != null && c.time() == player.level().getGameTime()) return c.action();
        return CastBindings.assign(riteActions(player, genome)).idFor(input(player));
    }
}
