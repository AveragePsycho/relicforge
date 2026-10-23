package com.jams.relicforge.core.blight;

import java.util.ArrayList;
import java.util.List;

/**
 * Sovereign Regalia (mid-game D1, Jams G11 A): a falling Sovereign's crown breaks, and each player who struck it takes
 * one piece, named for its Hold's Aspect. A tier 5 forging material under the Kernel (never above Rare, so it is no sure
 * Fabled route), one per striker per Sovereign, and a Sovereign only falls once per Hold, so it can't be farmed.
 * Project files midgame/midgame-gap-brainstorm.md.
 */
public final class Regalia {
    private Regalia() {}

    /** The source the Regalia materials come from: nothing rolls it, so they're only ever forged. */
    public static final String SOURCE = "sovereign";

    /** Pieces each striker takes. */
    public static final int PER_STRIKER = 1;

    /** The item (and artifact material) id of {@code aspect}'s Regalia, without the namespace. */
    public static String id(Aspect aspect) {
        return "regalia_" + aspect.id();
    }

    /** Every Regalia id, in the Aspects' order. */
    public static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Aspect a : Aspect.values()) out.add(id(a));
        return out;
    }
}
