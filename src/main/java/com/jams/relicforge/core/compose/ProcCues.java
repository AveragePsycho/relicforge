package com.jams.relicforge.core.compose;

import java.util.List;

/**
 * Themed cues a piece of data can ask for by name (rf254), so a modifier's proc, a boon's pulse or a trigger going
 * off looks and sounds like itself rather than like every other rule. Two places take one:
 * <ul>
 *   <li>any effect, as {@code "cue": "frost"}: when the effect is applied it plays where it landed (on the creature
 *   it reached, else where it was aimed, else on the caster);</li>
 *   <li>a trigger's settings (core.role.TriggerSpec), as {@code "cue": "tide"}: layered over the reactive flash.</li>
 * </ul>
 * Each cue is drawn in its own colours and shape with its own sound pair (client.vfx.ProcFx); an unknown word is a
 * load error, so a pack is told rather than left wondering why nothing showed.
 */
public final class ProcCues {
    private ProcCues() {}

    /** Every cue, in the order the network sends them (append only: the index travels). */
    public static final List<String> CUES = List.of(
            "frost", "blood", "soul", "howl", "rattle", "chain", "holy", "shadow", "gold", "ember",
            "thorn", "bloom", "ward", "hymn", "hex", "spark", "surge", "tide", "inferno", "dawn",
            "watch", "execute", "duel", "vanish", "last_breath", "reap", "crater", "night", "giant", "stride");

    public static boolean known(String cue) {
        return CUES.contains(cue);
    }

    /** The index a cue travels as, or -1 for none or an unknown one. */
    public static int index(String cue) {
        return cue == null ? -1 : CUES.indexOf(cue);
    }

    public static String of(int index) {
        return index >= 0 && index < CUES.size() ? CUES.get(index) : "";
    }

    /** Why an effect's "cue" can't be used, or null (none is fine). */
    public static String problem(EffectSpec e) {
        Object v = e.params().get("cue");
        if (v == null) return null;
        if (!(v instanceof String s) || !known(s)) return "unknown \"cue\" " + v + " (one of " + CUES + ")";
        return null;
    }

    /**
     * A trigger's cue rides in the TRIGGER boon cue's number beside the happening's index: {@code event + SPREAD * (cue + 1)},
     * so a relic with none still sends what it always did.
     */
    public static final int SPREAD = 16;

    public static float pack(int eventIndex, int cueIndex) {
        return eventIndex + (cueIndex < 0 ? 0 : SPREAD * (cueIndex + 1));
    }

    public static int event(float packed) {
        return Math.floorMod(Math.round(packed), SPREAD);
    }

    /** The cue packed beside the happening, or -1. */
    public static int cue(float packed) {
        return Math.round(packed) / SPREAD - 1;
    }
}
