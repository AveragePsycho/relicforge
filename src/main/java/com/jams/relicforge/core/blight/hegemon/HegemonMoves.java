package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A Hegemon's moves come from its parts (part 3, section 4): what it can do is what still stands. More of a part
 * makes its move stronger, never more of them at once (six lances fire as one fan); cut the part and the move is
 * gone. The brain starts a move on the beat (every {@link #BEAT} ticks), within its attention budget
 * ({@link Hegemon#threats}), from the moves that are ready and can reach someone.
 */
public final class HegemonMoves {
    private HegemonMoves() {}

    /** Moves start on these counts (half the plates' 40-tick step), so its attacks have a tempo you can learn. */
    public static final int BEAT = 20;

    public enum Move {
        /** A core locks a sight line on you and fires along it. Blocks stop it. */
        BEAM(Kind.CORE, 160, 6),
        /** A core's ring blast out across the floor under it: jump it. */
        PULSE(Kind.CORE, 300, 3),
        /** A spar's lance: it shoots out along a line from its end to where you stood. */
        LANCE(Kind.SPAR, 110, 5),
        /** A plate drops flat where you stand (the ground is marked first); a Drifter dips after it. */
        SLAM(Kind.PLATE, 170, 5),
        /** A filament whips at you from its tip. */
        LASH(Kind.FILAMENT, 80, 4),
        /** Filaments hook you and reel you in toward its body. */
        TETHER(Kind.FILAMENT, 320, 2),
        /** A crown fires its spines along its spokes: the ground between them is safe. */
        VOLLEY(Kind.CROWN, 240, 3),
        /** A bud flies at you and back. */
        DIVE(Kind.BUD, 200, 3);

        public final Kind kind;
        /** Ticks before it can be used again. */
        public final int cooldown;
        /** How likely it is picked against the others ready. */
        public final int weight;

        Move(Kind kind, int cooldown, int weight) {
            this.kind = kind;
            this.cooldown = cooldown;
            this.weight = weight;
        }
    }

    /** A move it has: the parts it can come from (any one of them, the nearest to its target). */
    public record Option(Move move, List<Integer> parts) {
        public int copies() {
            return parts.size();
        }
    }

    /** Whether part {@code p} gives move {@code m}. */
    static boolean gives(Move m, HegemonPart p) {
        if (p.kind() != m.kind || p.has(HegemonPart.BUDDED)) return false;
        boolean leg = p.has(HegemonPart.LEG) || p.has(HegemonPart.FOOT);
        return switch (m) {
            case LASH, TETHER -> !leg;
            case LANCE -> !p.has(HegemonPart.CHAIN) || p.size() >= 4;
            default -> true;
        };
    }

    /** The moves it has with the parts standing ({@code alive}). */
    public static List<Option> options(HegemonGenome g, boolean[] alive) {
        Map<Move, List<Integer>> by = new EnumMap<>(Move.class);
        for (int i = 0; i < g.parts().size(); i++) {
            if (alive != null && !alive[i]) continue;
            HegemonPart p = g.parts().get(i);
            for (Move m : Move.values()) if (gives(m, p)) by.computeIfAbsent(m, k -> new ArrayList<>()).add(i);
        }
        List<Option> out = new ArrayList<>();
        for (var e : by.entrySet()) {
            if (e.getKey() == Move.TETHER && e.getValue().size() < 2) continue; // it takes two to hold you
            out.add(new Option(e.getKey(), List.copyOf(e.getValue())));
        }
        return out;
    }

    /** How far a move reaches from the part it comes from (blocks), at {@code span}. */
    public static double reach(Move m, HegemonPart p, double span) {
        return switch (m) {
            case BEAM -> 48;
            case PULSE -> 8 + span * 0.25;
            case LANCE -> p.size() * 1.6 + 6;
            case SLAM -> span * 0.9;
            case LASH -> p.size() + 5;
            case TETHER -> p.size() * 2 + 8;
            case VOLLEY -> 20 + span * 0.3;
            case DIVE -> span * 0.8 + 6;
        };
    }

    /**
     * A move's damage at {@code strain} with {@code copies} parts behind it: the Sovereign's blows x1.5, a tenth more
     * for each copy past the first (up to five more).
     */
    public static double damage(Move m, int strain, int copies) {
        double base = switch (m) {
            case BEAM, LANCE, DIVE -> Sovereign.strikeDamage(strain);
            case PULSE -> Sovereign.quakeDamage(strain);
            case SLAM -> Sovereign.stompDamage(strain);
            case LASH, TETHER -> Sovereign.sweepDamage(strain);
            case VOLLEY -> Sovereign.strikeDamage(strain) * 0.6;
        };
        return base * 1.5 * (1 + 0.1 * Math.min(5, Math.max(0, copies - 1)));
    }

    /**
     * Picks a move from {@code options} that is ready ({@code readyAt[move] <= now}) and in reach of its target
     * ({@code distance}: blocks from the move's nearest part), weighted; null if none is.
     */
    public static Option pick(List<Option> options, long[] readyAt, long now, java.util.function.ToDoubleFunction<Option> distance,
                              java.util.function.ToDoubleFunction<Option> reach, SeededRandom rng) {
        List<Option> ready = new ArrayList<>();
        for (Option o : options) {
            if (readyAt[o.move().ordinal()] > now) continue;
            if (distance.applyAsDouble(o) > reach.applyAsDouble(o)) continue;
            ready.add(o);
        }
        if (ready.isEmpty()) return null;
        return rng.pickWeighted(ready, o -> o.move().weight);
    }

    /** Whether a tick is on its beat. */
    public static boolean onBeat(long time) {
        return time % BEAT == 0;
    }
}
