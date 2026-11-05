package com.jams.relicforge.core.secret;

import static com.jams.relicforge.core.secret.FactKind.*;

/**
 * What the seals lock (secrets design, "What the seals lock", round 2): each opens when someone does the right thing in
 * the right place, checked against the Facts it needs. {@link #main} seals are the main path and only use layers 1-2;
 * layer 3 is for those who want to go all the way down. Anyone may open any seal, alone or not (audit 2026-11-04 Q2 A:
 * the shared-hours breadth rule and the quorum guard only the Containment valve). Pure.
 */
public enum SealKind {
    /** The first big seal: inward, to the Research Floor where the Blight is one contained specimen. */
    RESEARCH_DOOR(1, true, 1, 3, 4, REGION_CODE, BELL_SEQUENCE, KNOCK_PATTERN, LIFT_CALL, MISSING_FLOOR, ROOM_NUMBER),
    /** A Backrooms region whose code opens the way down to the Off-Plan floors. */
    OFF_PLAN_DOOR(2, false, 1, 2, 3, REGION_CODE, MISSING_FLOOR, LIFT_CALL, WAIT_TIME, COUNT),
    /** A quiet floor behind a door with no handle; a vendor who takes House Script words. */
    STAFF_LOUNGE(1, false, 1, 2, 3, ROOM_NUMBER, KNOCK_PATTERN, WAIT_TIME, HOUR, THIN_WALL),
    /** A hatch in the world wall onto the gantry above the dome. */
    SKY_HATCH(2, false, 1, 2, 3, STAR_LINE, PLACE, HOUR, SHADOW),
    /** The Annex Breach Gate also wants the world's word cut into its frame. */
    BREACH_WORD(2, true, 1, 2, 3, WRIT_WORD, NAME, PLACE),
    /** Cutting the Archivist's name before Act 1 changes the finale. */
    ARCHIVIST_NAME(2, true, 1, 2, 3, NAME, WRIT_WORD, SHADOW, SLEEP_SPOT),
    /** One Department Head's weakness, learnt from its own level. A world may roll two. */
    HEAD_WEAKNESS(1, false, 2, 2, 2, HEAD_TELL, BELL_SEQUENCE, HOUR, COUNT),
    /** A thin wall that opens onto somewhere the plan doesn't show. */
    THIN_PLACE(1, false, 1, 2, 3, THIN_WALL, HOUR, SLEEP_SPOT, KNOCK_PATTERN),
    /** A forging sequence that rolls a power from the book reliably. */
    CANON_RECIPE(3, false, 1, 2, 3, FORGE_SEQUENCE, RITE),
    /** Writ modules the Smith's Guide doesn't list. */
    UNWRITTEN_GLYPHS(3, false, 1, 2, 3, WRIT_WORD, STAR_LINE, NAME),
    /** An alloy the guide never lists. */
    NAMED_ALLOY(2, false, 1, 2, 2, ALLOY_WORD, RITE),
    /** A brew the guide never lists. */
    HIDDEN_BREW(2, false, 1, 2, 2, BREW_ORDER, RITE),
    /** Who wrote the Torn Pages: the true ending. */
    THE_AUTHOR(3, false, 1, 3, 4, NAME, PLACE, SLEEP_SPOT, SHADOW, WRIT_WORD),
    /**
     * Secrets step 7: the Hive culture's cell on the Research Floor (the Blight seal). Answered at its release valve; the
     * wheel only turns once it's open. Never in the pool ({@code most} 0): {@link SecretWeb} adds it after the roll, so
     * the other seals keep their numbers in live worlds.
     */
    HIVE_CELL(1, true, 0, 2, 3, HOUR, COUNT, WAIT_TIME, ROOM_NUMBER, BELL_SEQUENCE),
    /*
     * The Withheld Index's Vaults (core.withheld.Suite, Jams 2026-11-05). Never in the pool ({@code most} 0): each built
     * one joins after the cells (SecretWeb#withVaults). Its first Fact is always its lead, the one that says where the
     * Vault is (a way line, or for the Renovation a thin wall's level and side); the rest come from the list after it.
     */
    /** V1: the Dome Footing in the overworld. */
    VAULT_DOME(2, false, 0, 2, 3, WAY, SHADOW, KNOCK_PATTERN),
    /** V2: the Renovation in one Backrooms level, found by its thin wall. */
    VAULT_RENOVATION(2, false, 0, 2, 3, THIN_WALL, ROOM_NUMBER, KNOCK_PATTERN),
    /** V3: the Blind Main in the Plenum. */
    VAULT_BLIND_MAIN(2, false, 0, 2, 3, WAY, KNOCK_PATTERN, COUNT),
    /** V4: the Unwoven Knot in the Interstice. */
    VAULT_KNOT(2, false, 0, 2, 3, WAY, STAR_LINE, NAME),
    /** V5: the Bathysphere under the Abyss floor. */
    VAULT_BATHYSPHERE(2, false, 0, 2, 3, WAY, COUNT, KNOCK_PATTERN),
    /** V6: the Decommissioned Line in the Annex. */
    VAULT_LINE(3, false, 0, 2, 3, WAY, WRIT_WORD, NAME),
    /** V7: Cell Zero on the Research Floor. */
    VAULT_CELL_ZERO(3, false, 0, 2, 3, WAY, ROOM_NUMBER, NAME),
    /** V8: the Unfiled Drawer on the Off-Plan floors. */
    VAULT_DRAWER(3, false, 0, 2, 3, MISSING_FLOOR, COUNT, NAME);

    public final int layer;
    public final boolean main;
    /** How many of it one world may roll. */
    public final int most;
    /** How many Facts it needs. */
    public final int minFacts, maxFacts;
    /** The templates its Facts come from (repeats allowed, with different values). */
    public final FactKind[] facts;

    SealKind(int layer, boolean main, int most, int minFacts, int maxFacts, FactKind... facts) {
        this.layer = layer;
        this.main = main;
        this.most = most;
        this.minFacts = minFacts;
        this.maxFacts = maxFacts;
        this.facts = facts;
    }
}
