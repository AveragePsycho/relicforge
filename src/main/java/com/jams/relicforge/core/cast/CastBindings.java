package com.jams.relicforge.core.cast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One relic, several things a press of the cast key could mean (rf72): a rite with more than one
 * action (a fold relic can fold a new space, step in, step out, fold one back) and a relic's own
 * sneak-cast secondary. Rather than each piece of code checking sneak on its own and quietly
 * shadowing another, everything a press could do right now is listed as an {@link Action}, and
 * {@link #assign} hands out the inputs once, highest priority first, each action taking the first of
 * its wanted inputs still free. Casting then does whatever the input it got is bound to.
 *
 * <p>So two actions can never fight over one input; one that finds all its inputs taken is
 * {@link Bindings#unbound() unbound} for that moment (and tests can assert that nothing that matters
 * ever is).
 */
public final class CastBindings {
    private CastBindings() {}

    public enum Input {
        CAST, SNEAK_CAST
    }

    /**
     * Something a press could do right now.
     *
     * @param id       what it is (a rite action, or {@link #SECONDARY})
     * @param priority higher picks its input first
     * @param wants    the inputs it can live with, best first
     */
    public record Action(String id, int priority, List<Input> wants) {
        public Action {
            wants = List.copyOf(wants);
        }

        public static Action of(String id, int priority, Input... wants) {
            return new Action(id, priority, List.of(wants));
        }
    }

    /** The relic's sneak-cast secondary activation (core.effect.SecondaryKind). */
    public static final String SECONDARY = "secondary";

    public record Bindings(Map<Input, Action> bound, List<Action> unbound) {
        /** The action bound to {@code input}'s id, or null. */
        public String idFor(Input input) {
            Action a = bound.get(input);
            return a == null ? null : a.id();
        }

        public boolean reachable(String id) {
            return bound.values().stream().anyMatch(a -> a.id().equals(id));
        }
    }

    public static Bindings assign(List<Action> available) {
        List<Action> order = new ArrayList<>(available);
        // Stable: equal priorities keep the order they were listed in.
        order.sort(Comparator.comparingInt(Action::priority).reversed());
        Map<Input, Action> bound = new EnumMap<>(Input.class);
        List<Action> unbound = new ArrayList<>();
        for (Action a : order) {
            Input got = null;
            for (Input want : a.wants()) {
                if (!bound.containsKey(want)) {
                    got = want;
                    break;
                }
            }
            if (got == null) unbound.add(a);
            else bound.put(got, a);
        }
        return new Bindings(Collections.unmodifiableMap(bound), List.copyOf(unbound));
    }
}
