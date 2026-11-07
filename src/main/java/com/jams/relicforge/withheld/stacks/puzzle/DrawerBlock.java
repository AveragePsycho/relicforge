package com.jams.relicforge.withheld.stacks.puzzle;

import com.jams.relicforge.withheld.rigging.loft.DeckBlock;

/** A drawer in a wall (V8's wing, the Drawers): pulled by its handle it slides out a few blocks, a step to stand on. */
public class DrawerBlock extends DeckBlock {
    /** How far it slides. */
    static final int OUT = 3;

    public DrawerBlock(Properties p) {
        super(p);
    }

    @Override
    public int most() {
        return OUT;
    }
}
