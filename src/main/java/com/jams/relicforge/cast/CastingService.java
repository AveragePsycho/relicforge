package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastMode;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.cast.ResourcePool;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.juice.JuiceRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Server-side casting. Three modes (see {@link CastMode}):
 *  - INSTANT: pay the cost, fire once, start the cooldown.
 *  - CHANNEL: hold the cast key. Drains per tick and pulses every 5 ticks until released,
 *             out of resource, or the relic leaves its slot.
 *  - TOGGLE:  press to switch on, press again to switch off. Drains per tick and pulses every
 *             second (orbits every half second) until switched off or out of resource.
 * Sustained effects start their cooldown when they end.
 *
 * Motif hooks: overcharge turns an instant cast into press-to-charge, release-to-fire;
 * secondary activation is sneak + cast.
 */
public final class CastingService {
    private CastingService() {}

    private static final int CHANNEL_PULSE = 5;
    private static final int TOGGLE_PULSE = 20;
    private static final int ORBIT_PULSE = 10;
    private static final int STATE_SYNC_INTERVAL = 4;
    /** Even unchanged, the bars are sent again this often (a lost packet heals itself). */
    private static final int STATE_REFRESH_INTERVAL = 40;
    private static final int SECONDARY_COOLDOWN = com.jams.relicforge.core.cast.DeliveryRules.SECONDARY_COOLDOWN_TICKS;
    private static final double SECONDARY_RADIUS = 24;

    public static void press(ServerPlayer player, SpatialCore core, int slot) {
        // rf404: a spectator (a scrying sight among them) casts nothing.
        if (player.isSpectator()) return;
        // Crews: a downed player casts nothing; the refusal's thunk is all they get.
        if (com.jams.relicforge.party.CrewDowned.down(player)) {
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // rf127: riding what you possess or a Behemoth, a press is its strike; beside your siege engine, its shot.
        if (com.jams.relicforge.rank.Possession.press(player) || com.jams.relicforge.rank.Behemoth.press(player)
                || com.jams.relicforge.rank.SiegeEngine.press(player, core, slot)
                // With an Exosuit on, its relic's press fires the suit's weapons (or folds it away).
                || com.jams.relicforge.exo.Exosuits.press(player, core, slot)) return;
        RelicGenome genome = core.genome(slot);
        CastProfile profile = core.profile(slot);
        if (genome == null || profile == null) {
            actionBar(player, Component.translatable("message.relicforge.empty_slot", com.jams.relicforge.core.emblem.Seats.slot(slot) + 1));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // New Leaf, Few Relics: a seat past the first three slots sits dark.
        if (core.leafDark(slot)) {
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        if (!genome.isActive()) {
            // Reactive and passive relics work by themselves while they sit in the core (core.role.Roles).
            actionBar(player, Component.translatable("message.relicforge.not_cast").withStyle(ChatFormatting.GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // rf124: a bargained neighbour's price (core.rank.Bargains.SEALED).
        if (com.jams.relicforge.rank.BargainService.sealed(core, slot)) {
            actionBar(player, Component.translatable("message.relicforge.bargain.sealed", com.jams.relicforge.core.emblem.Seats.slot(slot) + 1).withStyle(ChatFormatting.DARK_RED));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // Transcendent (10A): a Transcendent relic answers only to the bearer it was raised for; anyone else gets the thunk.
        var bound = core.seatStack(slot).getTag();
        if (bound != null && bound.hasUUID(com.jams.relicforge.core.rank.Transcendence.BOUND_TAG)
                && !bound.getUUID(com.jams.relicforge.core.rank.Transcendence.BOUND_TAG).equals(player.getUUID())) {
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        if (player.hasEffect(com.jams.relicforge.registry.ModEffects.STUNNED.get())) {
            actionBar(player, Component.translatable("message.relicforge.stunned").withStyle(ChatFormatting.GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        EffectProfile fx = EffectProfile.of(genome, RelicContent.pool(), core.book(), CastContext.level(player));
        // What this press means (rf72): the rite's actions and the sneak-cast secondary get their inputs
        // in one place (PressBindings), so neither shadows the other.
        // A detonation with nothing to detonate would waste the press, so it doesn't take sneak-cast then:
        // holding sneak can't silently stop you building stacks.
        boolean nothingToDetonate = fx.secondary() == com.jams.relicforge.core.effect.SecondaryKind.DETONATE
                && AfflictionService.carriersNear(player.serverLevel(), player.position(), SECONDARY_RADIUS, genome.seed(), player) == 0;
        boolean orbiting = profile.mode() == CastMode.TOGGLE && core.isToggled(slot) && Orbits.up(player, genome);
        var bindings = PressBindings.of(player, genome, fx.secondary() != null && !nothingToDetonate, orbiting);
        String action = bindings.idFor(PressBindings.input(player));
        // rf89: sneak-cast while an orbit is up hurls one of its constructs.
        if (com.jams.relicforge.core.conjure.OrbitSpec.LOOSE_ACTION.equals(action)) {
            Orbits.loose(player, genome, profile);
            return;
        }
        // Hanging on this relic's grapple: the press lets go, whatever the cooldown (rf97b).
        if (com.jams.relicforge.core.control.ChainRules.RELEASE_ACTION.equals(action)) {
            com.jams.relicforge.effect.ChainService.letGo(player);
            return;
        }
        // rf112: World Shaper pushing or pulling the land through its model (Mana a block, even while it recharges).
        if (com.jams.relicforge.core.nav.SurveyRules.SHAPE_RAISE.equals(action) || com.jams.relicforge.core.nav.SurveyRules.SHAPE_LOWER.equals(action)) {
            com.jams.relicforge.nav.Shaper.shape(player, com.jams.relicforge.core.nav.SurveyRules.SHAPE_RAISE.equals(action));
            return;
        }
        // rf101: sneak-cast with a survey relic drives the waymark (free, even while it recharges).
        if (com.jams.relicforge.core.nav.SurveyRules.WAYMARK_ACTION.equals(action)) {
            com.jams.relicforge.nav.Survey.mark(player);
            return;
        }
        // rf445: sneak-cast with a Nullspace relic sets a pull or push point, field up or not (it pays its own Mana and
        // ignores the cooldown; but a point is a power, so silence and null zones stop it as they stop any cast).
        if (com.jams.relicforge.core.rite.NullspaceRite.POINT_ACTION.equals(action)) {
            if (stilled(player, slot)) return;
            com.jams.relicforge.nullspace.NullspaceService.point(player, core, slot, genome);
            return;
        }
        // rf122: sneak-cast with a metamorph relic on makes its arms' move (it has its own cooldown).
        if (com.jams.relicforge.core.shape.ShapeRules.MOVE_ACTION.equals(action)) {
            com.jams.relicforge.shape.ShapeService.special(player, core, slot);
            return;
        }
        // Transmutation: sneak-cast readies the next circle drawn in the relic's book (free, even while it rests).
        if (com.jams.relicforge.core.rite.TransmutationRite.NEXT.equals(action)) {
            com.jams.relicforge.transmute.TransmuteService.next(player, genome);
            return;
        }
        // The martial set: an air strike after a launch, rupturing rend's marks, calling a thrown weapon home. Free and
        // available while the relic recharges: the cast that set them up paid.
        if (com.jams.relicforge.core.martial.MartialRules.FOLLOW_ACTION.equals(action)) {
            com.jams.relicforge.cast.martial.Strikes.follow(player);
            return;
        }
        if (com.jams.relicforge.core.martial.MartialRules.REND_ACTION.equals(action)) {
            com.jams.relicforge.cast.martial.Strikes.rupture(player);
            return;
        }
        if (com.jams.relicforge.core.martial.MartialRules.RECALL_ACTION.equals(action)) {
            com.jams.relicforge.cast.martial.Reach.recall(player);
            return;
        }
        // Manifest: steering a spirit that is out (send, call back, guard, withdraw) is free and works while the relic
        // recharges; only calling it and rushing pay.
        if (action != null && com.jams.relicforge.core.manifest.StandRules.FREE.contains(action)) {
            com.jams.relicforge.manifest.ManifestService.command(player, genome, action);
            return;
        }
        // rf444 Puppetry: with the troupe out, sending it and pulling it back are free and work while the relic
        // recharges, as a spirit's steering is; only unfurling it pays. Aimed at nothing, the press thunks.
        if (com.jams.relicforge.core.rite.PuppetryRite.STRIKE.equals(action) || com.jams.relicforge.core.rite.PuppetryRite.RECALL.equals(action)) {
            if (!com.jams.relicforge.puppet.PuppetService.command(player, genome, action)) refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // The Swarm cornerstone: calling squads back, redirecting them, and using or letting go of a shape are free and
        // ignore the cooldown; sending a squad from home and taking a shape are casts. Steering stays free under silence,
        // but using a shape (the spear, the shield's bash, the wings, the scattered surge) is a power and is stopped.
        if (action != null && com.jams.relicforge.core.swarm.SwarmRules.ACTIONS.contains(action)
                && com.jams.relicforge.swarm.SwarmService.free(player, genome, action)) {
            if (com.jams.relicforge.core.swarm.SwarmRules.USE.equals(action) && stilled(player, slot)) return;
            com.jams.relicforge.swarm.SwarmService.act(player, genome, action);
            return;
        }
        // Polish P10: a Ravenous Edge's gorge spends its stored meals in one bite. Free and off the cooldown (the meals are its
        // price), but a power, so silence stops it; nothing in reach and nothing is spent.
        if (com.jams.relicforge.core.rite.RavenousRite.GORGE.equals(action)) {
            if (stilled(player, slot)) return;
            if (!com.jams.relicforge.ravenous.RavenousService.gorge(player, genome)) refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // Sneak + cast on the secondary: available even while the relic recharges.
        if (com.jams.relicforge.core.cast.CastBindings.SECONDARY.equals(action)) {
            secondary(player, core, slot, genome, profile, fx);
            return;
        }
        if (player.isShiftKeyDown() && fx.secondary() != null && nothingToDetonate && action == null) {
            actionBar(player, Component.translatable("message.relicforge.secondary_nothing", fx.stackName()).withStyle(ChatFormatting.GRAY));
        }
        PressBindings.choose(player, action);
        // Switching a toggle off is always allowed, even on cooldown.
        if (profile.mode() == CastMode.TOGGLE && core.isToggled(slot)) {
            endSustained(player, core, slot, profile, null);
            return;
        }
        if (stilled(player, slot)) return; // rf289: Do Not Disturb, or a null zone
        if (core.cooldown(slot) > 0) {
            actionBar(player, Component.translatable("message.relicforge.cooldown",
                    genome.name(), String.format(Locale.ROOT, "%.1f", core.cooldown(slot) / 20.0)));
            refuse(player, slot, JuiceRules.Refusal.COOLDOWN);
            return;
        }
        // A cornerstone press that would do nothing (no circle drawn, nothing readied, no one aimed at, too bright...):
        // no cast, nothing spent, and the cooldown doesn't start (RiteHandler.refusal).
        Component idle = com.jams.relicforge.rite.RiteRuntime.refusal(player, genome, action);
        if (idle != null) {
            actionBar(player, idle.copy().withStyle(ChatFormatting.GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        // rf99: kinesis needs its material near (Jams): no water by a water relic, no cast, nothing spent.
        if (Kinesis.is(genome) && !Kinesis.available(player, genome, profile)) {
            actionBar(player, Component.translatable("message.relicforge.kinesis_nothing."
                    + com.jams.relicforge.core.kinesis.KinesisRules.material(genome.elements()).id()).withStyle(ChatFormatting.GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        ResourcePool pool = core.pool(profile.resource());
        // blood_pact (and any composed cost_to_health): instant casts are paid in health instead.
        double bloodShare = profile.mode() == CastMode.INSTANT ? MotifRuntime.costToHealth(fx) : 0;
        // rf454: a hemomancy relic's instant casts are paid in blood (fireInstant): no Mana check before them.
        if (profile.mode() == CastMode.INSTANT && com.jams.relicforge.hemo.Hemomancy.paysInBlood(genome)) bloodShare = Math.max(bloodShare, 1e-6);
        // rf236: more inputs (core.cast.PressRules): a plain sneak-cast nothing else took, aim then confirm, tap or hold.
        java.util.List<com.jams.relicforge.core.compose.EffectSpec> moves = EffectPrimitives.payloadEffects(genome);
        // rf251: only a relic with a sneak move has a sneak press; on any other, shift+cast is a plain cast (a tap, or a hold).
        boolean sneakPress = com.jams.relicforge.core.cast.PressRules.SNEAK_ACTION.equals(action);
        // A kit's later steps are free (rf251: so they don't ask for the cost either).
        boolean paid = profile.mode() != CastMode.INSTANT || kitStep(player, slot, genome) <= 1;
        Presses.Mark mark = null;
        if (profile.mode() == CastMode.INSTANT) {
            var aim = com.jams.relicforge.core.cast.PressRules.aim(moves);
            if (aim != null) {
                aim = com.jams.relicforge.core.compose.Scaling.resolve(aim, scale(player, genome)); // rf251: range and window grow too
                mark = Presses.mark(player, slot, genome.seed());
                // Sneak-cast lets the mark go: the relic's sneak move, or a sneak-cast nothing else took.
                if (mark != null && (sneakPress || player.isShiftKeyDown() && action == null)) {
                    Presses.unmark(player, slot);
                    actionBar(player, Component.translatable("message.relicforge.aim.released", genome.name()).withStyle(ChatFormatting.GRAY));
                    return;
                }
                if (mark == null) {
                    if (paid && bloodShare <= 0 && !com.jams.relicforge.hemo.Hemomancy.affords(player, genome, profile, pool)) {
                        tooDear(player, slot, profile.resource(), profile.cost());
                        return;
                    }
                    if (Resources.pay(player, core, genome, null, true) < 0) return; // rf238: overheated, or short of its resource
                    Presses.aim(player, slot, genome, profile, aim);
                    return;
                }
            }
        }
        // Overcharge: pressing starts charging; the cast fires on release (see releaseCharge). The charged martial arts
        // (heavy blow, severance) always work this way: the press draws back, the release strikes.
        boolean drawn = com.jams.relicforge.cast.martial.Martial.charged(genome);
        boolean timed = profile.mode() == CastMode.INSTANT && mark == null && !sneakPress
                && com.jams.relicforge.core.cast.PressRules.holds(moves);
        if (profile.mode() == CastMode.INSTANT && mark == null && (fx.overcharge() || drawn)) {
            if (paid && bloodShare <= 0 && !com.jams.relicforge.hemo.Hemomancy.affords(player, genome, profile, pool)) {
                tooDear(player, slot, profile.resource(), profile.cost());
                return;
            }
            if (Resources.pay(player, core, genome, null, true) < 0) return;
            core.startCharging(slot, player.level().getGameTime());
            com.jams.relicforge.juice.Juice.charge(player, slot, true, EffectProfile.OVERCHARGE_MAX_TICKS);
            if (drawn) com.jams.relicforge.cast.martial.Martial.draw(player, genome);
            sound(player, drawn ? SoundEvents.ARMOR_EQUIP_CHAIN : SoundEvents.EVOKER_PREPARE_ATTACK, drawn ? 0.7f : 1.2f);
            actionBar(player, Component.translatable("message.relicforge.charging", genome.name()).withStyle(ChatFormatting.YELLOW));
            return;
        }
        // rf236: a relic with a held move waits to see how long the key stays down (released in release or tickHolds).
        if (timed) {
            if (paid && bloodShare <= 0 && !com.jams.relicforge.hemo.Hemomancy.affords(player, genome, profile, pool)) {
                tooDear(player, slot, profile.resource(), profile.cost());
                return;
            }
            if (Resources.pay(player, core, genome, null, true) < 0) return;
            Presses.startHold(player, slot, genome.seed());
            return;
        }
        if (profile.mode() == CastMode.INSTANT) {
            fireInstant(player, core, slot, genome, profile, sneakPress ? com.jams.relicforge.core.cast.PressRules.SNEAK
                    : com.jams.relicforge.core.cast.PressRules.TAP, mark);
            return;
        }
        // rf238: a sustained relic pays its data resources once, as it starts.
        if (Resources.pay(player, core, genome, com.jams.relicforge.core.cast.PressRules.Press.PLAIN, true) < 0) return;
        com.jams.relicforge.hemo.Hemomancy.coverMana(player, genome, profile, pool); // rf454: Mythic hemomancy's sovereign Mana
        if (!pool.trySpend(profile.cost())) {
            tooDear(player, slot, profile.resource(), profile.cost());
            return;
        }
        Resources.pay(player, core, genome, com.jams.relicforge.core.cast.PressRules.Press.PLAIN, false);
        castSideEffects(player, core, slot, true);

        switch (profile.mode()) {
            case CHANNEL -> {
                int previous = core.channeling();
                if (previous >= 0 && previous != slot) endSustained(player, core, previous, core.profile(previous), null);
                core.setChanneling(slot);
                sound(player, SoundEvents.BEACON_POWER_SELECT, 1.6f);
            }
            case TOGGLE -> {
                core.setToggled(slot, true);
                sound(player, SoundEvents.BEACON_ACTIVATE, 1.4f);
                actionBar(player, Component.translatable("message.relicforge.toggled_on", genome.name())
                        .withStyle(ChatFormatting.GREEN));
            }
            default -> {}
        }
    }

    /**
     * What every cast sets off besides itself. A kit's later steps ({@code first} false) still break a form and give
     * you away, but are one cast with the first step: seals, echoes and blessings come once (rf251).
     */
    private static void castSideEffects(ServerPlayer player, SpatialCore core, int slot, boolean first) {
        core.markStateDirty();
        // An intangible form breaks when anything but the form's own relic goes off (rf87).
        com.jams.relicforge.form.FormService.breakForm(player, slot, true);
        com.jams.relicforge.stealth.Vanish.reveal(player, slot);
        com.jams.relicforge.backrooms.LibraryNoise.cast(player, core.genome(slot)); // rf291: the Archivist hears it
        if (!first) return;
        // Strange side (RM15): an Unread relic reads a little more with each cast (on its own stack; an emblem's goes back in).
        com.jams.relicforge.core.relic.RelicGenome read = core.genome(slot);
        if (read != null && com.jams.relicforge.strange.Unread.cast(core.seatStack(slot), read)) core.markContentsDirty();
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/cast");
        com.jams.relicforge.effect.SignatureService.gainBlessing(player, "cast");
        com.jams.relicforge.effect.TenetService.onCast(player, core, slot); // rf119: bonds' echoes, a caster's legacy
        com.jams.relicforge.alchemy.Seals.cast(player); // rf114: casting seals go off
        com.jams.relicforge.rune.BodyArrays.cast(player); // worn and flesh arrays hear it
        Resources.event(player, "cast"); // rf238: resources that fill as you cast
        com.jams.relicforge.leaf.margin.MarginLive.cast(player, core.genome(slot), core.profile(slot)); // the Margin's "just after casting" and elements
        // A Blight-touched relic (the Annex, step 7c): flakes rise off your hands as it goes.
        com.jams.relicforge.core.relic.RelicGenome g = core.genome(slot);
        if (g != null && g.rank().hasGraft() && player.level() instanceof net.minecraft.server.level.ServerLevel level) {
            net.minecraft.world.phys.Vec3 hand = player.position().add(player.getLookAngle().scale(0.4)).add(0, player.getBbHeight() * 0.55, 0);
            Visuals.cue(level, g, com.jams.relicforge.core.visual.PowerCue.GRAFT, hand, hand, 0, 0);
        }
    }

    /**
     * Pays for and fires an instant cast as {@code input}: the step of the relic's kit it is (rf236; only the first
     * step pays, and only the last starts the full cooldown), at the aimed {@code mark} if it has one.
     */
    private static void fireInstant(ServerPlayer player, SpatialCore core, int slot, RelicGenome genome, CastProfile profile,
                                    String input, @javax.annotation.Nullable Presses.Mark mark) {
        int steps = com.jams.relicforge.core.cast.PressRules.steps(EffectPrimitives.payloadEffects(genome));
        int step = Presses.nextStep(player, slot, genome.seed(), steps);
        var press = new com.jams.relicforge.core.cast.PressRules.Press(input, step);
        // rf238: data resources are checked before the relic's own cost, and taken after it.
        if (Resources.pay(player, core, genome, press, true) < 0) return;
        if (step <= 1) {
            ResourcePool pool = core.pool(profile.resource());
            double bloodShare = MotifRuntime.costToHealth(EffectProfile.of(genome, RelicContent.pool(), core.book(), CastContext.level(player)));
            if (com.jams.relicforge.hemo.Hemomancy.paysInBlood(genome)) {
                // rf454: hemomancy: pools, the reservoir, then health (Hemomancy.pay says why when it can't).
                if (!com.jams.relicforge.hemo.Hemomancy.pay(player, genome, profile.cost())) {
                    refuse(player, slot, JuiceRules.Refusal.HEALTH);
                    return;
                }
            } else if (bloodShare > 0) {
                if (!MotifRuntime.payHealth(player, bloodShare)) {
                    actionBar(player, Component.translatable("message.relicforge.not_enough_health"));
                    refuse(player, slot, JuiceRules.Refusal.HEALTH);
                    return;
                }
            } else {
                com.jams.relicforge.hemo.Hemomancy.coverMana(player, genome, profile, pool); // rf454: Mythic hemomancy's sovereign Mana
                if (!pool.trySpend(profile.cost())) {
                    tooDear(player, slot, profile.resource(), profile.cost());
                    return;
                }
            }
        }
        double power = Resources.pay(player, core, genome, press, false);
        if (power < 0) return;
        castSideEffects(player, core, slot, step <= 1);
        if (mark != null) Presses.unmark(player, slot);
        // rf124: a usurping relic casts the relic it borrowed, and waits that relic's cooldown too.
        var borrowed = com.jams.relicforge.rank.Usurp.borrowed(player, genome);
        int cooldown = profile.cooldownTicks();
        if (borrowed != null) {
            EffectRunner.fire(CastContext.of(player, borrowed.genome(), borrowed.profile(), power, false, 0));
            cooldown = Math.max(cooldown, borrowed.profile().cooldownTicks());
        } else {
            CastContext ctx = CastContext.of(player, genome, profile, power, false, 0).pressed(press);
            if (mark != null) EffectRunner.fireAt(ctx, mark.at());
            else EffectRunner.fire(ctx); // the cast visual carries its sound
        }
        stepped(player, core, slot, genome, step, steps, cooldown);
        if (step <= 1) {
            com.jams.relicforge.rank.Conduit.fired(player, core, slot, genome); // rf124: the neighbours fire too
            com.jams.relicforge.rank.TwinBond.resonate(player, core, slot); // rf127: and its twin in this core echoes it
        }
    }

    /** After step {@code step} of a {@code steps}-step kit (1 of 1 for a relic that isn't one): its cooldown. */
    private static void stepped(ServerPlayer player, SpatialCore core, int slot, RelicGenome genome, int step, int steps, int cooldown) {
        if (step < steps) {
            // A kit mid-way: the next step comes soon; the full wait comes after the last (or when it lapses).
            Presses.stepped(player, slot, genome.seed(), step, steps);
            core.setCooldown(slot, Math.min(cooldown, com.jams.relicforge.core.cast.PressRules.COMBO_GAP_TICKS));
            actionBar(player, Component.translatable("message.relicforge.kit_step", genome.name(), step, steps)
                    .withStyle(ChatFormatting.AQUA));
            // rf256: pips round the hand, those done lit, and a chime that climbs with each step.
            Vec3 hand = Casters.hand(player);
            Visuals.cue(player.serverLevel(), genome, com.jams.relicforge.core.visual.PowerCue.KIT_STEP, hand, hand, step, steps);
        } else {
            Presses.endCombo(player, slot);
            core.setCooldown(slot, cooldown);
            if (steps > 1) {
                Vec3 hand = Casters.hand(player);
                Visuals.cue(player.serverLevel(), genome, com.jams.relicforge.core.visual.PowerCue.KIT_FINISH, hand, hand, steps, 0);
            }
        }
    }

    /** The step of its kit the next press of {@code genome} would be (1 when it isn't one). */
    private static int kitStep(ServerPlayer player, int slot, RelicGenome genome) {
        int steps = com.jams.relicforge.core.cast.PressRules.steps(EffectPrimitives.payloadEffects(genome));
        return steps <= 1 ? 1 : Presses.nextStep(player, slot, genome.seed(), steps);
    }

    private static com.jams.relicforge.core.compose.Scaling.Scale scale(ServerPlayer player, RelicGenome genome) {
        return new com.jams.relicforge.core.compose.Scaling.Scale(com.jams.relicforge.core.rank.Transcendence.tier(genome), CastContext.level(player));
    }

    /** rf236: the key came up on a timed press: a tap or a hold, by how long it was down. */
    private static void releaseHold(ServerPlayer player, SpatialCore core, int slot) {
        Presses.Hold h = Presses.endHold(player, slot);
        RelicGenome genome = core.genome(slot);
        CastProfile profile = core.profile(slot);
        if (h == null || genome == null || profile == null || genome.seed() != h.seed()) return;
        if (com.jams.relicforge.effect.NullZones.nullified(player) || com.jams.relicforge.effect.NullZones.silenced(player)
                || core.cooldown(slot) > 0) return;
        fireInstant(player, core, slot, genome, profile, com.jams.relicforge.core.cast.PressRules.timed(player.level().getGameTime() - h.start()), null);
    }

    /** A timed press: the hold registers with a click and gathering sparks, and goes off by itself if kept down. */
    private static void tickHolds(ServerPlayer player, SpatialCore core) {
        for (int slot = 0; slot < SpatialCore.SEATS; slot++) {
            Presses.Hold h = Presses.holding(player, slot);
            if (h == null) continue;
            RelicGenome genome = core.genome(slot);
            if (!player.isAlive() || genome == null || genome.seed() != h.seed()) {
                Presses.endHold(player, slot);
                continue;
            }
            long held = player.level().getGameTime() - h.start();
            if (held >= com.jams.relicforge.core.cast.PressRules.HOLD_MAX_TICKS) {
                releaseHold(player, core, slot);
                continue;
            }
            if (held == com.jams.relicforge.core.cast.PressRules.HOLD_TICKS) {
                // rf256: the hold has gathered: light snaps into the hand with a chime of its own.
                CastContext ctx = CastContext.of(player, genome, 1.0);
                Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.HOLD_READY, ctx.hand(), ctx.hand(), 0, 0);
            }
            if (held >= com.jams.relicforge.core.cast.PressRules.HOLD_TICKS && held % 3 == 0) {
                CastContext ctx = CastContext.of(player, genome, 1.0);
                Visuals.charge(ctx, ctx.hand(), (float) Math.min(1.0, held / (double) com.jams.relicforge.core.cast.PressRules.HOLD_MAX_TICKS));
            }
        }
        // A kit whose window lapsed waits out the rest of its cooldown; an aim mark left too long fades.
        Presses.lapse(player, core);
    }

    public static void release(ServerPlayer player, SpatialCore core, int slot) {
        if (core.channeling() == slot && core.genome(slot) != null && Kinesis.is(core.genome(slot))) {
            // rf99: letting go of a kinesis hold throws its mass, or (bound to sneak) shapes it.
            boolean shape = com.jams.relicforge.core.kinesis.KinesisRules.SHAPE_ACTION.equals(PressBindings.releaseAction(player));
            Kinesis.release(player, core.genome(slot), core.profile(slot), shape);
        }
        if (core.channeling() == slot) endSustained(player, core, slot, core.profile(slot), null);
        if (core.chargingSlot() == slot) releaseCharge(player, core, slot);
        if (Presses.holding(player, slot) != null) releaseHold(player, core, slot);
    }

    /** Fires an overcharged instant cast: up to double damage for up to double cost. */
    private static void releaseCharge(ServerPlayer player, SpatialCore core, int slot) {
        core.stopCharging();
        com.jams.relicforge.juice.Juice.charge(player, slot, false, 0);
        RelicGenome genome = core.genome(slot);
        CastProfile profile = core.profile(slot);
        if (genome == null || profile == null) return;
        // rf290: silenced or nullified while it gathered (Do Not Disturb landing mid-charge), the charge comes to
        // nothing, as a press, a timed hold or a sustained cast would; nothing is paid.
        boolean silenced = com.jams.relicforge.effect.NullZones.silenced(player);
        if (silenced || com.jams.relicforge.effect.NullZones.nullified(player)) {
            actionBar(player, Component.translatable(silenced ? "message.relicforge.silenced" : "message.relicforge.nullified").withStyle(ChatFormatting.DARK_GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            com.jams.relicforge.effect.NullZones.fizzle(player.serverLevel(), player.getEyePosition().add(0, -0.3, 0)
                    .add(player.getLookAngle().scale(0.6)));
            return;
        }
        long held = player.level().getGameTime() - core.chargeStart();
        double factor = 1 + Math.min(1.0, held / (double) EffectProfile.OVERCHARGE_MAX_TICKS);
        // rf251: a charged relic can be a kit too: each release is its next step.
        int steps = com.jams.relicforge.core.cast.PressRules.steps(EffectPrimitives.payloadEffects(genome));
        int step = Presses.nextStep(player, slot, genome.seed(), steps);
        var press = new com.jams.relicforge.core.cast.PressRules.Press(com.jams.relicforge.core.cast.PressRules.timed(held), step);
        if (Resources.pay(player, core, genome, press, true) < 0) return; // rf238
        ResourcePool pool = core.pool(profile.resource());
        double bloodShare = MotifRuntime.costToHealth(EffectProfile.of(genome, RelicContent.pool(), core.book(), CastContext.level(player)));
        if (step > 1) {
            // A later step is free; only the charge beyond a plain cast is paid (as far as you can).
            double extra = (factor - 1) * profile.cost();
            if (bloodShare > 0) {
                double affordable = (player.getHealth() - 1.01) / Math.max(1e-6, player.getMaxHealth() * bloodShare);
                factor = 1 + Math.max(0, Math.min(factor - 1, affordable));
                if (factor > 1) MotifRuntime.payHealth(player, bloodShare * (factor - 1));
            } else {
                factor = 1 + Math.max(0, Math.min(extra, pool.current()) / Math.max(1e-6, profile.cost()));
                if (factor > 1) pool.trySpend((factor - 1) * profile.cost());
            }
        } else if (com.jams.relicforge.hemo.Hemomancy.paysInBlood(genome)) {
            // rf454: hemomancy pays the charged cost in blood (pools, the reservoir, then health).
            if (!com.jams.relicforge.hemo.Hemomancy.pay(player, genome, profile.cost() * factor)) {
                refuse(player, slot, JuiceRules.Refusal.HEALTH);
                return;
            }
        } else if (bloodShare > 0) {
            // Paid in health, scaled by the charge, but never more than you can survive.
            double affordable = (player.getHealth() - 1.01) / Math.max(1e-6, player.getMaxHealth() * bloodShare);
            factor = Math.min(factor, affordable);
            if (factor < 1 || !MotifRuntime.payHealth(player, bloodShare * factor)) {
                actionBar(player, Component.translatable("message.relicforge.not_enough_health"));
                    refuse(player, slot, JuiceRules.Refusal.HEALTH);
                return;
            }
        } else {
            com.jams.relicforge.hemo.Hemomancy.coverMana(player, genome, profile, pool); // rf454: sovereign Mana covers the plain cost
            factor = Math.min(factor, pool.current() / profile.cost());   // charge only as far as you can pay
            if (factor < 1 || !pool.trySpend(profile.cost() * factor)) {
                tooDear(player, slot, profile.resource(), profile.cost());
                return;
            }
        }
        double power = Resources.pay(player, core, genome, press, false);
        if (power < 0) return;
        castSideEffects(player, core, slot, step <= 1);
        // rf236: a charged release long enough counts as a hold, for the effects gated on it.
        EffectRunner.fire(CastContext.of(player, genome, profile, factor * Math.max(1, power), false, 0).pressed(press));
        stepped(player, core, slot, genome, step, steps, profile.cooldownTicks());
        // Overcharged release: a deep crack (a martial art makes its own sound as it lands).
        if (!com.jams.relicforge.cast.martial.Martial.is(genome)) sound(player, SoundEvents.WARDEN_SONIC_BOOM, (float) (2.0 - 0.4 * factor));
    }

    private static void secondary(ServerPlayer player, SpatialCore core, int slot, RelicGenome genome,
                                  CastProfile profile, EffectProfile fx) {
        if (core.secondaryCooldown(slot) > 0) {
            actionBar(player, Component.translatable("message.relicforge.secondary_cooldown", genome.name()));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return;
        }
        double cost = Math.max(2, profile.cost() * 0.25);
        if (!core.pool(profile.resource()).trySpend(cost)) {
            tooDear(player, slot, profile.resource(), cost);
            return;
        }
        core.markStateDirty();
        com.jams.relicforge.form.FormService.breakForm(player, slot, true);
        com.jams.relicforge.stealth.Vanish.reveal(player, slot);
        core.setSecondaryCooldown(slot, SECONDARY_COOLDOWN);
        long now = player.level().getGameTime();
        switch (fx.secondary()) {
            case CONVERT -> {
                core.startConversion(genome.seed(), now + EffectProfile.SECONDARY_WINDOW_TICKS);
                Visuals.heal(CastContext.of(player, genome, 1.0), player);
                sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f);
                actionBar(player, Component.translatable("message.relicforge.secondary_convert", genome.name(),
                        EffectProfile.SECONDARY_WINDOW_TICKS / 20).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            case DETONATE -> {
                CastContext ctx = CastContext.of(player, genome, profile, 1.0, false, 0);
                AfflictionService.Detonation d = AfflictionService.detonateAll(ctx, SECONDARY_RADIUS);
                Visuals.ring(ctx, player.position().add(0, 0.2, 0), 3.0);
                sound(player, SoundEvents.EVOKER_CAST_SPELL, 0.6f);
                actionBar(player, Component.translatable("message.relicforge.secondary_detonate", genome.name(), d.stacks(), d.creatures())
                        .withStyle(ChatFormatting.GOLD));
            }
        }
    }

    public static void tick(ServerPlayer player, SpatialCore core) {
        // The Margin's One Well and Falling Well run the pools their own way.
        java.util.Set<ResourceKind> own = com.jams.relicforge.leaf.margin.MarginKeys.pools(player, core);
        for (ResourceKind kind : ResourceKind.values()) {
            if (own.contains(kind)) continue;
            // Stamina doesn't come back while you're flying: True Flight's drain would be smaller than the regen.
            if (kind == ResourceKind.STAMINA && core.flying()) continue;
            core.pool(kind).regen(SpatialCore.regen(player, kind), SpatialCore.max(player, kind));
        }
        // A Hive's Crown that sees you (rf214, the Static): cooldowns run at half speed.
        if (!player.hasEffect(com.jams.relicforge.registry.ModEffects.BLIGHT_STATIC.get()) || (player.tickCount & 1) == 0) core.tickCooldowns();
        tickCharging(player, core);
        tickHolds(player, core);
        Resources.tick(player, core); // rf238: rage, heat, souls, charges

        for (int slot = 0; slot < SpatialCore.SEATS; slot++) {
            boolean active = core.isToggled(slot) || core.channeling() == slot;
            if (!active) continue;
            RelicGenome genome = core.genome(slot);
            CastProfile profile = core.profile(slot);
            if (genome == null || profile == null || !player.isAlive()) {
                core.setToggled(slot, false);
                if (core.channeling() == slot) core.setChanneling(-1);
                continue;
            }
            if (com.jams.relicforge.effect.NullZones.nullified(player)) {
                endSustained(player, core, slot, profile, Component.translatable("message.relicforge.nullified"));
                continue;
            }
            if (com.jams.relicforge.effect.NullZones.silenced(player)) { // rf289
                endSustained(player, core, slot, profile, Component.translatable("message.relicforge.silenced"));
                continue;
            }
            ResourcePool pool = core.pool(profile.resource());
            double drain = profile.costPerSecond() / 20.0;
            // rf122: a metamorph relic's upkeep grows with the shapes out, and Biomass pays it first.
            if (genome.delivery().equals(com.jams.relicforge.core.shape.ShapeRoll.DELIVERY)) drain = com.jams.relicforge.shape.ShapeService.upkeep(player, drain);
            // rf445: a Nullspace field costs less the longer it has held unbroken (its poise).
            if (genome.delivery().equals(com.jams.relicforge.core.rite.NullspaceRite.DELIVERY)) drain = com.jams.relicforge.nullspace.NullspaceService.upkeep(player, genome, drain);
            // The Margin's Reserve Blood: toggles and channels that run on Mana draw on health instead.
            if (drain > 0 && profile.resource() == ResourceKind.MANA && core.marginKeys().contains("reserve_blood")) {
                if (!com.jams.relicforge.leaf.margin.MarginKeys.payInBlood(player, drain)) {
                    endSustained(player, core, slot, profile, Component.translatable("message.relicforge.not_enough_health"));
                    continue;
                }
                drain = 0;
            }
            if (drain > 0 && !pool.trySpend(drain)) {
                endSustained(player, core, slot, profile,
                        Component.translatable("message.relicforge.ran_dry", genome.name(), resourceName(profile.resource())));
                continue;
            }
            core.tickHeld(slot);
            int interval = pulseTicks(profile.mode(), genome.delivery());
            if (player.tickCount % interval == 0) {
                EffectRunner.fire(CastContext.of(player, genome, profile, interval / 20.0, true, interval));
            }
        }

        if (core.consumeContentsDirty()) {
            ModNetwork.sendContents(player, core);
            // Only when the core's contents changed: a socketed relic, and all ten slots full.
            int filled = 0;
            for (int i = 0; i < SpatialCore.SLOTS; i++) if (!core.getSlot(i).isEmpty()) filled++;
            if (filled > 0) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/socket");
            if (filled == SpatialCore.SLOTS) com.jams.relicforge.advancement.CodeAdvancements.award(player, "relics/full_core");
            // A relic whose rite is a cornerstone seated in the core (Rites.cornerstones: the one list).
            for (int i = 0; i < SpatialCore.SEATS; i++) {
                var g = core.genome(i);
                if (g != null && com.jams.relicforge.core.rite.Rites.cornerstone(g.signature().rite().kind())) {
                    com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/root");
                    break;
                }
            }
        }
        // Resources change every tick while regenerating; a few ticks of lag on the bars is fine.
        // Polish package 23: on the beat only when something on the bars changed, plus a slow refresh.
        boolean urgent = core.consumeStateDirty();
        if (urgent || player.tickCount % STATE_SYNC_INTERVAL == 0) {
            int sig = stateSignature(core);
            Integer last = SENT_STATE.get(player);
            if (urgent || last == null || last != sig || player.tickCount % STATE_REFRESH_INTERVAL == 0) {
                SENT_STATE.put(player, sig);
                ModNetwork.sendState(player, core);
            }
        }
    }

    /** Ticks between the pulses of a held cast of {@code mode} (a Sustain rune's array pulses alike, rune.ArrayRuntime). */
    public static int pulseTicks(CastMode mode, String delivery) {
        return mode == CastMode.CHANNEL ? CHANNEL_PULSE : delivery.equals("orbiting_constructs") ? ORBIT_PULSE : TOGGLE_PULSE;
    }

    /** What each player's bars last showed (weak: a respawned or departed player's entry goes with it). */
    private static final java.util.Map<ServerPlayer, Integer> SENT_STATE = new java.util.WeakHashMap<>();

    /** Everything ModNetwork.sendState sends, folded into one number. */
    private static int stateSignature(SpatialCore core) {
        int h = Float.floatToIntBits((float) core.pool(ResourceKind.MANA).current());
        h = 31 * h + Float.floatToIntBits((float) core.pool(ResourceKind.STAMINA).current());
        h = 31 * h + core.selected();
        for (int i = 0; i < SpatialCore.SEATS; i++) h = 31 * h + core.cooldown(i);
        h = 31 * h + Long.hashCode(core.toggledMask());
        h = 31 * h + core.channeling();
        return 31 * h + Long.hashCode(core.mutedMask());
    }

    /** Charging sparks while an overcharge builds; fires on its own if the key is held too long. */
    private static void tickCharging(ServerPlayer player, SpatialCore core) {
        int slot = core.chargingSlot();
        if (slot < 0) return;
        if (!player.isAlive() || core.genome(slot) == null) {
            core.stopCharging();
            com.jams.relicforge.juice.Juice.charge(player, slot, false, 0);
            return;
        }
        long held = player.level().getGameTime() - core.chargeStart();
        if (held > EffectProfile.OVERCHARGE_MAX_TICKS + 20) {
            releaseCharge(player, core, slot);
            return;
        }
        if (held % 3 == 0) {
            CastContext ctx = CastContext.of(player, core.genome(slot), 1.0);
            Vec3 hand = player.getEyePosition().add(0, -0.3, 0).add(player.getLookAngle().scale(0.6));
            Visuals.charge(ctx, hand, (float) Math.min(1.0, held / (double) EffectProfile.OVERCHARGE_MAX_TICKS));
        }
    }

    /** Switches a toggled relic off as if its owner had pressed it again (rf87: a broken form). */
    public static void switchOff(ServerPlayer player, SpatialCore core, int slot) {
        if (core.isToggled(slot)) endSustained(player, core, slot, core.profile(slot), null);
    }

    private static void endSustained(ServerPlayer player, SpatialCore core, int slot, CastProfile profile, Component reason) {
        boolean wasToggle = core.isToggled(slot);
        // A telekinetic grip is thrown the moment the channel ends (rf97c).
        if (core.channeling() == slot) com.jams.relicforge.effect.Telekinesis.release(player);
        // A held martial art: a grab throws what it holds, a whirlwind stops spinning.
        if (core.channeling() == slot && core.genome(slot) != null) com.jams.relicforge.cast.martial.Martial.endChannel(player, core.genome(slot));
        core.setToggled(slot, false);
        if (wasToggle && core.genome(slot) != null) Orbits.end(player, core.genome(slot));
        if (core.genome(slot) != null) Kinesis.end(player, core.genome(slot)); // a hold that ended any other way drops its mass
        if (core.channeling() == slot) core.setChanneling(-1);
        // rf472: a held cast waits longer the longer it was held.
        if (profile != null) core.setCooldown(slot, com.jams.relicforge.core.cast.CooldownRules.afterSustained(profile, core.heldTicks(slot)));
        if (wasToggle) sound(player, SoundEvents.BEACON_DEACTIVATE, 1.4f);
        RelicGenome genome = core.genome(slot);
        if (reason != null) actionBar(player, reason.copy().withStyle(ChatFormatting.RED));
        else if (wasToggle && genome != null) {
            actionBar(player, Component.translatable("message.relicforge.toggled_off", genome.name()).withStyle(ChatFormatting.GRAY));
        }
    }

    private static Component resourceName(ResourceKind kind) {
        return Component.translatable("resource.relicforge." + kind.name().toLowerCase(Locale.ROOT));
    }

    /**
     * "Not enough Mana", or, when the cost is past the whole pool, how far: "Needs 24 Mana, your max is 20", so a relic
     * out of reach reads as a goal (grow the pool) rather than a bug.
     */
    private static void tooDear(ServerPlayer player, int slot, ResourceKind kind, double cost) {
        refuse(player, slot, kind == ResourceKind.MANA ? JuiceRules.Refusal.MANA
                : kind == ResourceKind.STAMINA ? JuiceRules.Refusal.STAMINA : JuiceRules.Refusal.OTHER);
        double max = SpatialCore.max(player, kind);
        actionBar(player, cost > max + 1e-6
                ? Component.translatable("message.relicforge.not_enough.max", (int) Math.ceil(cost), resourceName(kind), (int) Math.floor(max))
                : Component.translatable("message.relicforge.not_enough", resourceName(kind)));
    }

    /**
     * rf289: Silenced (Do Not Disturb) or in a null zone, no relic power goes off: says which, thunks and fizzles, and
     * answers true. Also asked by the presses handled before the cooldown that still make something happen (a Nullspace
     * point, a swarm's shape used, an Exosuit's volley); steering what is already out stays free. Stunned counts too
     * (those presses run before press's own stun check).
     */
    public static boolean stilled(ServerPlayer player, int slot) {
        if (player.hasEffect(com.jams.relicforge.registry.ModEffects.STUNNED.get())) {
            actionBar(player, Component.translatable("message.relicforge.stunned").withStyle(ChatFormatting.GRAY));
            refuse(player, slot, JuiceRules.Refusal.OTHER);
            return true;
        }
        boolean silenced = com.jams.relicforge.effect.NullZones.silenced(player);
        if (!silenced && !com.jams.relicforge.effect.NullZones.nullified(player)) return false;
        actionBar(player, Component.translatable(silenced ? "message.relicforge.silenced" : "message.relicforge.nullified")
                .withStyle(ChatFormatting.DARK_GRAY));
        refuse(player, slot, JuiceRules.Refusal.OTHER);
        com.jams.relicforge.effect.NullZones.fizzle(player.serverLevel(), player.getEyePosition().add(0, -0.3, 0)
                .add(player.getLookAngle().scale(0.6)));
        return true;
    }

    /** rf442: the press did nothing; the HUD points at why (the short bar, the cooling slot) with a thunk. */
    private static void refuse(ServerPlayer player, int slot, JuiceRules.Refusal why) {
        com.jams.relicforge.juice.Juice.refused(player, slot, why);
    }

    private static void actionBar(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        com.jams.relicforge.effect.RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.7f, pitch);
    }
}
