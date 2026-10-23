package com.jams.relicforge.core.research;

import java.util.Locale;

/** Research (rf398): what a deed was. Each has its own write-up ("research.relicforge.verb.slay": "Slew %s"). */
public enum Verb {
    /** Killed something. */
    SLAY,
    /** Took a hit that should have ended it, and lived. */
    SURVIVE,
    /** Fell a long way and lived. */
    FALL,
    /** Reached a Backrooms level, an Underbelly floor, a depth. */
    DESCEND,
    /** Walked out of the Backrooms. */
    ESCAPE,
    /** Finished a Ledger contract. */
    CONTRACT,
    /** Unmade a Hegemon. */
    UNMAKE,
    /** Let a Department Head go. */
    DEPOSE,
    /** Cleared a Breach of the Annex. */
    BREACH,
    /** Forged a relic of high rank. */
    FORGE,
    /** Took a dose of high toxicity and lived. */
    BREW,
    /** A run of kills without taking a hit. */
    STREAK,
    /** Went very far from home. */
    WANDER,
    /** rf402: tamed a kind of creature for the first time. */
    TAME,
    /** rf402: a Totem of Undying spent: death cheated. */
    CHEAT_DEATH,
    /** rf402: an advancement the Ledger takes note of ({@link DeedRule}); its subject is a lang key for the deed. */
    ACHIEVE,
    /** Backrooms PvP: killed another player in the Backrooms; its subject is "player:" and their UUID. */
    SLAY_PLAYER,
    /** Mid-game spine (F4): saw a newer Crew-mate through a step of the mid-game they had already taken. */
    MENTOR;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String langKey() {
        return "research.relicforge.verb." + id();
    }

    public static Verb byId(String id) {
        for (Verb v : values()) if (v.id().equals(id)) return v;
        return null;
    }
}
