package com.jams.relicforge.rune;

/**
 * A block entity that draws Mana off a Conduit network it touches, as a spender (rune.WorksRuntime's Mana sharing): any
 * one standing against a block with a Conduit carved on it. The Mana Brazier (Create integration) is one.
 */
public interface ManaSink {
    double manaCharge();

    double manaCap();

    void manaCharge(double charge);
}
