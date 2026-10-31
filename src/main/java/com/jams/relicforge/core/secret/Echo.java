package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.List;

/**
 * An Echo (secrets design, "Joining late", S10 A): where a seal was opened, the act leaves a residue, and at the same
 * hour pale figures with the openers' heads replay it, so a newcomer who stands there learns what was done without a
 * line of text. Last season's are kept fainter until the same kind of seal is opened again (S26 A). Pure: what was done
 * ({@link Act}) and how it plays out, beat by beat ({@link #beats}).
 */
public final class Echo {
    private Echo() {}

    /** What one act at a site was: a line keyed on its panel, a pattern knocked, the valve wheel turned. */
    public enum Kind { PANEL, KNOCK, VALVE }

    /** One act, by the {@code actor}-th figure: the glyphs keyed, or the knock groups. */
    public record Act(Kind kind, int actor, int[] values) {}

    /** What a figure does at a moment of the replay. */
    public enum Move {
        /** Steps up (the figure fades in). */
        ARRIVE,
        /** Presses a glyph key; {@code value} is the glyph. */
        KEY,
        /** Pulls the panel's lever: a lamp lights. */
        LEVER,
        /** Knocks once. */
        KNOCK,
        /** Hauls the valve wheel round a turn. */
        TURN,
        /** The seal gives. */
        OPEN,
        /** Fades out. */
        LEAVE
    }

    public record Beat(int tick, int actor, Move move, int value) {}

    /** Ticks between keys, knocks inside a group, knock groups, acts; turns of the wheel. */
    public static final int KEY = 10, KNOCK = 6, GROUP = 18, BETWEEN = 30, TURN = 16, VALVE_TURNS = 12;
    /** The hour it plays in (game day ticks after the hour it was done), and how close a player must be. */
    public static final int WINDOW = 1000, NEAR = 32;
    /** Most figures drawn; how faint this season's and last season's figures are. */
    public static final int MOST_ACTORS = 4;
    public static final float ALPHA = 0.4f, LAST_SEASON_ALPHA = 0.15f;

    /** The replay of {@code acts}, beat by beat, from tick 0 (arrival) to the last (everyone gone). */
    public static List<Beat> beats(List<Act> acts, int actors) {
        List<Beat> out = new ArrayList<>();
        for (int a = 0; a < Math.max(1, actors); a++) out.add(new Beat(0, a, Move.ARRIVE, 0));
        int t = 20;
        for (Act act : acts) {
            int who = Math.max(0, Math.min(Math.max(1, actors) - 1, act.actor()));
            switch (act.kind()) {
                case PANEL -> {
                    for (int g : act.values()) {
                        out.add(new Beat(t, who, Move.KEY, g));
                        t += KEY;
                    }
                    out.add(new Beat(t, who, Move.LEVER, 0));
                    t += KEY;
                }
                case KNOCK -> {
                    for (int n : act.values()) {
                        for (int k = 0; k < n; k++) {
                            out.add(new Beat(t, who, Move.KNOCK, 0));
                            t += KNOCK;
                        }
                        t += GROUP;
                    }
                }
                case VALVE -> {
                    for (int k = 0; k < VALVE_TURNS; k++) {
                        // everyone there hauls together
                        for (int a = 0; a < Math.max(1, actors); a++) out.add(new Beat(t, a, Move.TURN, k));
                        t += TURN;
                    }
                }
            }
            t += BETWEEN;
        }
        out.add(new Beat(t, 0, Move.OPEN, 0));
        t += 40;
        for (int a = 0; a < Math.max(1, actors); a++) out.add(new Beat(t, a, Move.LEAVE, 0));
        return out;
    }

    /** How long the replay lasts. */
    public static int length(List<Act> acts, int actors) {
        List<Beat> b = beats(acts, actors);
        return b.get(b.size() - 1).tick() + 20;
    }

    /** Whether game day time {@code dayTime} is in the hour an Echo done at {@code hour} plays. */
    public static boolean inHour(long dayTime, int hour) {
        return Math.floorMod(dayTime - hour, 24000L) < WINDOW;
    }
}
