package com.jams.relicforge.core.secret;

import java.util.ArrayList;
import java.util.List;

/**
 * The Sampler's example puzzles (puzzle audit rf675, Jams 2026-11-01): one station per way a Fact is answered, each a
 * fixed Fact the same checks read ({@link ActRules}, {@link SealRules}), so a tester can see every input work without
 * touching the world's own secret. Sample Facts have negative ids and no seal ({@code seal} -1), so nothing real is
 * ever answered by one. "Here" is the Lobby word: in the Sampler the checks read the room as the Lobby. Pure.
 */
public final class Samples {
    private Samples() {}

    /** How a station is used. */
    public enum Use {
        /** A lift whose panel shows every act station's lamp, and no keys. */
        BOARD,
        /** A lift whose panel takes a keyed answer. */
        PANEL,
        /** A lift knocked in groups. */
        KNOCK,
        /** A Forge Anvil struck in a rhythm. */
        ANVIL,
        /** Something done out in the room. */
        ACT
    }

    /** One station: what it tests, how it's used, its example Fact (null for the board), and what to do in English. */
    public record Station(String name, Use use, SecretWeb.Fact fact, String how) {}

    static int w(Word word) {
        return word.ordinal();
    }

    static int raw(int glyph) {
        return FactKind.RAW + glyph;
    }

    /** The stations, west to east. */
    public static final List<Station> ALL = build();

    private static List<Station> build() {
        List<Station> out = new ArrayList<>();
        out.add(new Station("Board", Use.BOARD, null, "Press the lift: a lamps-only panel, one lamp per act station, lit as they're solved."));
        add(out, "Code", Use.PANEL, FactKind.REGION_CODE, new int[] {w(Word.LOBBY), raw(5), raw(17), raw(30)},
                "Press the lift and key just the code (the 3 glyphs after the level word on the sign), then pull the lever.");
        add(out, "Room", Use.PANEL, FactKind.ROOM_NUMBER, new int[] {w(Word.LOBBY), w(Word.DOOR), w(Word.FOUR), w(Word.ONE), w(Word.SEVEN)},
                "Press the lift and key just the room number 4 1 7. The whole line on the sign works too.");
        add(out, "Name", Use.PANEL, FactKind.NAME, new int[] {raw(3), raw(11), raw(22), raw(36)},
                "Press the lift and key all 4 glyphs of the name.");
        add(out, "Knock", Use.KNOCK, FactKind.KNOCK_PATTERN, new int[] {w(Word.KNOCK), w(Word.TWO), w(Word.THREE), w(Word.ONE), w(Word.FOUR), w(Word.TWO)},
                "Hit the lift doors 2, 3, 1, 4, 2 with a pause between groups (0.7 s or more; 2.5 s quiet ends it).");
        add(out, "Anvil", Use.ANVIL, FactKind.FORGE_SEQUENCE, new int[] {w(Word.ONE), w(Word.THREE), w(Word.TWO), w(Word.ONE), w(Word.TWO), w(Word.THREE), w(Word.ONE)},
                "Hit the anvil in groups 1, 3, 2, 1, 2, 3, 1 (1 light, 2 medium, 3 heavy).");
        add(out, "Bell", Use.ACT, FactKind.BELL_SEQUENCE, new int[] {w(Word.LOBBY), w(Word.BELL), w(Word.RING), w(Word.THREE), w(Word.ONE), w(Word.TWO)},
                "Ring the bell 3, pause, 1, pause, 2.");
        add(out, "Thin wall", Use.ACT, FactKind.THIN_WALL, new int[] {w(Word.LOBBY), w(Word.NORTH), w(Word.WALL), w(Word.DUSK), w(Word.KNOCK)},
                "At dusk, face north and hit the back wall at least twice.");
        add(out, "Hour", Use.ACT, FactKind.HOUR, new int[] {w(Word.LOBBY), w(Word.NOON), w(Word.WAIT), w(Word.DOOR)},
                "At noon, crouch still 3 s beside the door.");
        add(out, "Bed", Use.ACT, FactKind.SLEEP_SPOT, new int[] {w(Word.SLEEP), w(Word.LOBBY), w(Word.EAST), w(Word.MIDNIGHT)},
                "At midnight, lie down in the bed (its head points east).");
        add(out, "Wait", Use.ACT, FactKind.WAIT_TIME, new int[] {w(Word.WAIT), w(Word.ONE), w(Word.TWO), w(Word.LOBBY)},
                "Crouch still 12 s (up to 15), then stand.");
        add(out, "Rite", Use.ACT, FactKind.RITE, new int[] {w(Word.OPEN), w(Word.ZERO), w(Word.LOBBY), w(Word.THREE)},
                "Open the barrels (or any door) 3 times within a minute.");
        add(out, "Place", Use.ACT, FactKind.PLACE, new int[] {w(Word.EAST), w(Word.ZERO), w(Word.FOUR), w(Word.ZERO)},
                "Crouch still 3 s on the gold block, 64 blocks east of where you arrived (within 12 counts).");
        add(out, "Lift call", Use.ACT, FactKind.LIFT_CALL, new int[] {w(Word.LOBBY), w(Word.UP), w(Word.THREE), w(Word.ZERO), w(Word.SEVEN)},
                "Press the call plate and key UP 3 0 7, then pull the lever.");
        return List.copyOf(out);
    }

    private static void add(List<Station> out, String name, Use use, FactKind kind, int[] line, String how) {
        int id = -1 - out.size();
        out.add(new Station(name, use, new SecretWeb.Fact(id, kind, -1, line, new int[0]), how));
    }

    /** The station with sample Fact {@code id}, or null. */
    public static Station byFact(int id) {
        for (Station s : ALL) if (s.fact() != null && s.fact().id() == id) return s;
        return null;
    }

    /** The sample Facts of {@code kind} not yet in {@code solved}. */
    public static List<SecretWeb.Fact> waiting(FactKind kind, java.util.Set<Integer> solved) {
        List<SecretWeb.Fact> out = new ArrayList<>();
        for (Station s : ALL) if (s.fact() != null && s.fact().kind() == kind && !solved.contains(s.fact().id())) out.add(s.fact());
        return out;
    }

    /** Whether {@code entered} answers a panel or knock station (the same rule a real site uses). */
    public static boolean answers(Script script, Station s, int[] entered, boolean knocked) {
        if (s.fact() == null) return false;
        SecretWeb.Fact f = s.fact();
        if (knocked) return SealRules.knocked(f.kind()) && java.util.Arrays.equals(SealRules.knocks(f), entered);
        if (!SealRules.typed(f.kind())) return false;
        int[] all = new int[f.line().length];
        for (int i = 0; i < all.length; i++) all[i] = FactKind.glyph(script, f.line()[i]);
        int[] span = SealRules.answerSpan(f.kind(), all.length);
        return java.util.Arrays.equals(all, entered) || java.util.Arrays.equals(java.util.Arrays.copyOfRange(all, span[0], span[1]), entered);
    }

    /** How many act stations there are (the board's lamps). */
    public static int acts() {
        int n = 0;
        for (Station s : ALL) if (s.use() == Use.ACT) n++;
        return n;
    }
}
