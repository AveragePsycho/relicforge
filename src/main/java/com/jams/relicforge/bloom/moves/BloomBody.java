package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.core.bloom.BloomMoves;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.infected.BloomKind;

import javax.annotation.Nullable;

/** A body the Bloom's moves run on (bloom.moves.BloomMoveSet): a Bloomed, or a player's risen copy (E8). */
public interface BloomBody {
    BloomKind kind();

    /** What is left of its body, as its moves need it. */
    BloomMoves.Body moveBody();

    /** Its grown arms still working. */
    int grownArms();

    /** How much further its moves reach than an ordinary body's. */
    double rangeScale();

    /** Shows one of its moves on the body, or none (a body with no such poses shows nothing). */
    void showMove(@Nullable FacsimileKit.Move pose, FacsimileKit.Phase phase);
}
