package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.core.archivist.inside.StacksPlan;
import net.minecraft.server.level.ServerLevel;

/** Ring two's reshelving as the Curator (archivist.inside.guardian.Curator) drives it mid-fight (G6A). */
public final class CuratorStacks {
    private CuratorStacks() {}

    /** The reshelving section of the district round world x {@code x} slides to its next arrangement; false if it has none. */
    public static boolean reshelve(ServerLevel level, double x) {
        int d = StacksPlan.district(StacksPlan.wrap((int) Math.floor(x)));
        if (StacksPlan.parts(d).reW <= 0) return false;
        InsideState s = InsideState.of(level.getServer());
        StacksGround.reshelveNow(level, s, d);
        s.setDirty();
        return true;
    }
}
