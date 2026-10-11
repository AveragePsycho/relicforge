package com.jams.relicforge.core.cast;

import com.jams.relicforge.core.compose.EffectSpec;

import java.util.List;
import java.util.Set;

/**
 * More inputs for one relic (rf236; runtime in cast.Presses and cast.CastingService), written on a payload's effects
 * as data, beside the cast and sneak-cast bindings ({@link CastBindings}):
 * <ul>
 *   <li>{@code "input"}: "tap", "hold" or "sneak". The effect fires only on that kind of press. A relic with a
 *   hold effect waits on each press: let go within {@link #HOLD_TICKS} and it's a tap, keep holding and it's a
 *   hold (it fires on letting go, or by itself at {@link #HOLD_MAX_TICKS}). A sneak effect fires on a sneak-cast
 *   that nothing else (a rite's action, the secondary) has taken. Untagged effects fire on every press.</li>
 *   <li>{@code "step"}: 1 to {@link #MAX_STEPS}. The relic becomes a kit of moves cast in turn: each press within
 *   {@link #COMBO_WINDOW_TICKS} of the last is the next step, and the effect fires only on its own step. The first
 *   step pays the relic's cost, the rest are free and come {@link #COMBO_GAP_TICKS} apart; the full cooldown starts
 *   after the last step, or when the window lapses.</li>
 *   <li>The {@code aim} effect [range, window] does nothing itself: it makes the relic aim then confirm. The first
 *   press marks the spot looked at within range, telegraphed to all; a second press within window seconds brings
 *   the power down there (on what stands within its radius); sneak-cast lets the mark go.</li>
 * </ul>
 * Gates are for a payload's own effects: the hit's damage belongs to every press, so it can't be gated.
 */
public final class PressRules {
    private PressRules() {}

    public static final String TAP = "tap", HOLD = "hold", SNEAK = "sneak";
    public static final Set<String> INPUTS = Set.of(TAP, HOLD, SNEAK);
    /** How long a press must be held to count as a hold (0.4 s), and when a hold goes off by itself (2 s). */
    public static final int HOLD_TICKS = 8, HOLD_MAX_TICKS = 40;
    public static final int MAX_STEPS = 3;
    /** How long after one step the next may come (2.5 s), and the least time between steps. */
    public static final int COMBO_WINDOW_TICKS = 50, COMBO_GAP_TICKS = 8;
    public static final double MAX_AIM_RANGE = 64, MAX_AIM_WINDOW = 10;

    /** What a press was: its input and which step of the relic's kit (1 when it has none). */
    public record Press(String input, int step) {
        /** A press with nothing more to it: a tap, the first step (a mob's cast, an echo, a pulse). */
        public static final Press PLAIN = new Press(TAP, 1);
    }

    /** Whether {@code e} goes off on {@code press}. */
    public static boolean fires(EffectSpec e, Press press) {
        Object input = e.params().get("input");
        if (input != null && !String.valueOf(input).equals(press.input())) return false;
        return !e.params().containsKey("step") || e.integer("step", 1) == press.step();
    }

    /**
     * Whether a spend that goes off on {@code press} is paid on it: a kit's later steps are free, so after the first
     * step only the spends written for that step are taken (rf251).
     */
    public static boolean paysOn(EffectSpec spend, Press press) {
        return press.step() <= 1 || spend.params().containsKey("step");
    }

    public static boolean gated(EffectSpec e) {
        return e.params().containsKey("input") || e.params().containsKey("step");
    }

    /** How many steps a relic's kit has (1: it isn't one). */
    public static int steps(List<EffectSpec> effects) {
        int most = 1;
        for (EffectSpec e : effects) if (e.params().containsKey("step")) most = Math.max(most, e.integer("step", 1));
        return Math.min(MAX_STEPS, most);
    }

    /** Whether any of a relic's effects waits on a hold, so its presses must be timed. */
    public static boolean holds(List<EffectSpec> effects) {
        for (EffectSpec e : effects) if (HOLD.equals(e.params().get("input"))) return true;
        return false;
    }

    /** Whether any of a relic's effects is a sneak move. */
    public static boolean sneaks(List<EffectSpec> effects) {
        for (EffectSpec e : effects) if (SNEAK.equals(e.params().get("input"))) return true;
        return false;
    }

    /**
     * rf251: tags that keep a payload's moves from rolling where they could never be pressed. A payload with a sneak
     * move (or an aim, which sneak-cast lets go) provides {@link #SNEAK_MOVE_TAG}, which the sneak-cast secondary
     * excludes; it won't join a delivery that always takes sneak-cast itself ({@link #SNEAK_BOUND_TAG}); and any
     * gated or aimed payload stays off toggles and channels, whose pulses are plain taps, and (rf259) off reactive
     * relics, which fire by themselves as a plain tap on the first step.
     */
    public static final String SNEAK_MOVE_TAG = "sneak_move", SNEAK_BOUND_TAG = "sneak_bound";

    public static Set<String> provides(List<EffectSpec> effects, Set<String> provides) {
        boolean sneak = sneaks(effects) || aim(effects) != null, finisher = finishes(effects);
        if (!sneak && !finisher) return provides;
        Set<String> out = new java.util.LinkedHashSet<>(provides);
        if (sneak) out.add(SNEAK_MOVE_TAG);
        if (finisher) out.add(FINISHER_TAG); // rf260: the finisher motifs roll only where there is one
        return out;
    }

    /**
     * rf260: a finisher is the last step of a kit, or a hold let go. Motif rules on {@code "finisher"} go off then (a
     * cast's own moment, not a reaction, so they belong on active relics); a payload with a kit or a hold provides
     * {@link #FINISHER_TAG}, which the finisher motifs require.
     */
    public static final String FINISHER = "finisher", FINISHER_TAG = "finisher";

    /** Whether a relic with these payload effects has a finisher: a kit of two or more steps, or a hold. */
    public static boolean finishes(List<EffectSpec> effects) {
        return steps(effects) > 1 || holds(effects);
    }

    /**
     * Whether {@code press} of a relic with these payload effects is its finisher: the last step of a kit, or (on a relic
     * that isn't a kit) a hold of one with hold moves. An overcharged or charged release reads as a hold too, but a relic
     * without hold moves has no finisher there.
     */
    public static boolean finisher(Press press, List<EffectSpec> effects) {
        int steps = steps(effects);
        if (steps > 1) return press.step() >= steps;
        return holds(effects) && HOLD.equals(press.input());
    }

    /** Whether a payload's effects need more than a plain tap to all go off: an aim, a kit step, or a hold or sneak move. */
    public static boolean pressed(List<EffectSpec> effects) {
        boolean pressed = aim(effects) != null;
        for (EffectSpec e : effects) pressed |= gated(e) && !TAP.equals(e.params().get("input")) || e.params().containsKey("step");
        return pressed;
    }

    public static Set<String> excludes(List<EffectSpec> effects, Set<String> excludes) {
        if (!pressed(effects)) return excludes;
        Set<String> out = new java.util.LinkedHashSet<>(excludes);
        out.add("toggle");
        out.add("channel");
        out.add(com.jams.relicforge.core.role.Roles.tag(com.jams.relicforge.core.role.Roles.REACTIVE));
        if (sneaks(effects) || aim(effects) != null) out.add(SNEAK_BOUND_TAG);
        return out;
    }

    /** How often something above a relic's sneak move takes sneak-cast from it (rf251). */
    public enum SneakClash { NONE, SOMETIMES, ALWAYS }

    /**
     * Whether a relic's sneak move (and an aim's let-go) can be pressed, by what else on it wants sneak-cast first
     * (cast.PressBindings): a converting secondary or a waymark always does; a detonation (with something marked) or
     * World Shaper (looking at its model) only at times.
     */
    public static SneakClash sneakClash(String delivery, @javax.annotation.Nullable com.jams.relicforge.core.effect.SecondaryKind secondary) {
        if (secondary == com.jams.relicforge.core.effect.SecondaryKind.CONVERT || "waymark".equals(delivery)) return SneakClash.ALWAYS;
        if (secondary != null || "world_shaper".equals(delivery)) return SneakClash.SOMETIMES;
        return SneakClash.NONE;
    }

    /** The binding a payload's sneak move takes ({@link CastBindings}): below a rite's actions and the secondary. */
    public static final String SNEAK_ACTION = "sneak_move";
    public static final int SNEAK_PRIORITY = 0;

    /** The relic's aim effect, if it aims then confirms, or null. */
    public static EffectSpec aim(List<EffectSpec> effects) {
        for (EffectSpec e : effects) if (e.type().equals("aim")) return e;
        return null;
    }

    /**
     * The step a press is, after step {@code last} came {@code since} ticks ago: the next one inside the window
     * (back to the first after the last), else the first.
     */
    public static int nextStep(int last, int steps, long since) {
        if (steps <= 1 || last <= 0 || since < 0 || since > COMBO_WINDOW_TICKS) return 1;
        return last >= steps ? 1 : last + 1;
    }

    /** A timed press's input: held long enough it's a hold, else a tap. */
    public static String timed(long held) {
        return held >= HOLD_TICKS ? HOLD : TAP;
    }

    /** Why an effect's gates (or an aim effect) can't be used, or null. {@code top} is whether it's a payload's own effect. */
    public static String problem(EffectSpec e, boolean top) {
        if (gated(e)) {
            if (!top) return "\"input\" and \"step\" only work on a payload's own effects";
            if (e.type().equals("damage") && e.target().equals("target")) return "the hit's damage lands on every press: gate a burst or an effect instead";
            Object input = e.params().get("input");
            if (input != null && !INPUTS.contains(String.valueOf(input))) return "\"input\" is tap, hold or sneak";
            if (e.params().containsKey("step")) {
                int s = e.integer("step", 1);
                if (s < 1 || s > MAX_STEPS) return "\"step\" is 1 to " + MAX_STEPS;
            }
        }
        if (e.type().equals("aim")) {
            if (!top) return "aim works on a payload's own effects";
            double r = e.num("range", 32);
            if (r < 4 || r > MAX_AIM_RANGE) return "aim reaches 4 to " + (int) MAX_AIM_RANGE + " blocks";
            double w = e.num("window", 5);
            if (w <= 0 || w > MAX_AIM_WINDOW) return "aim waits 1 to " + (int) MAX_AIM_WINDOW + " seconds for the second press";
        }
        return null;
    }
}
