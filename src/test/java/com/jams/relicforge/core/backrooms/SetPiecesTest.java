package com.jams.relicforge.core.backrooms;

import static org.junit.jupiter.api.Assertions.*;

import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** G8: every floor's set piece comes only with a shuffle, stays inside its region and draws the same way every time. */
class SetPiecesTest {
    interface Pick { GridLevel.Span at(int rx, int rz, int epoch, int floor); }

    private static void check(String name, GridLevel level, Pick pick) {
        int seen = 0;
        for (int rx = -6; rx <= 6; rx++) for (int rz = -6; rz <= 6; rz++) {
            for (int f = 0; f < level.floors(); f++) {
                assertNull(pick.at(rx, rz, 0, f), name + ": set piece on an old-generation epoch at " + rx + "," + rz);
                assertNull(pick.at(rx, rz, 3, f), name + ": set piece on an old-generation epoch at " + rx + "," + rz);
                for (int ep : new int[] {Epochs.MODERN, Epochs.MODERN | 1, Epochs.MODERN | 2}) {
                    GridLevel.Span s = pick.at(rx, rz, ep, f);
                    GridLevel.Span again = pick.at(rx, rz, ep, f);
                    assertEquals(s, again, name + ": set piece not a pure function of the epoch");
                    if (s == null || !s.covers(f)) continue; // a storey may carry the region's span for a floor it is not on
                    seen++;
                    assertTrue(s.cx0() >= 1 && s.cz0() >= 1 && s.cx1() <= level.cells - 1 && s.cz1() <= level.cells - 1,
                            name + ": set piece touches the region border " + s);
                    assertTrue(s.cx1() > s.cx0() && s.cz1() > s.cz0(), name + ": empty set piece " + s);
                }
            }
        }
        assertTrue(seen > 0, name + ": no set piece in 169 shuffled regions");
    }

    @Test void school() { SchoolLevel l = new SchoolLevel(23); check("school", l, (x, z, e, f) -> l.storey(x, z, e, f).assembly()); }
    @Test void hotel() { HotelLevel l = new HotelLevel(23); check("hotel", l, (x, z, e, f) -> l.storey(x, z, e, f).banquet()); }
    @Test void library() { LibraryLevel l = new LibraryLevel(23); check("library", l, (x, z, e, f) -> l.storey(x, z, e, f).close()); }
    @Test void mall() { MallLevel l = new MallLevel(23); check("mall", l, (x, z, e, f) -> l.storey(x, z, e, f).store()); }
    @Test void pool() { PoolLevel l = new PoolLevel(23); check("pool", l, (x, z, e, f) -> l.storey(x, z, e, f).lanes()); }
    @Test void boiler() { BoilerLevel l = new BoilerLevel(23); check("boiler", l, (x, z, e, f) -> l.storey(x, z, e, f).manifold()); }
    @Test void parkade() { ParkadeLevel l = new ParkadeLevel(23); check("parkade", l, (x, z, e, f) -> l.deck(x, z, e, f).full()); }

    @Test void lairsKeepTheirLayout() {
        PoolLevel pool = new PoolLevel(23);
        ParkadeLevel parkade = new ParkadeLevel(23);
        for (int rx = -6; rx <= 6; rx++) for (int rz = -6; rz <= 6; rz++) {
            int ep = Epochs.MODERN | 1;
            if (pool.lair(rx, rz, ep)) for (int f = 0; f < pool.floors(); f++) assertNull(pool.storey(rx, rz, ep, f).lanes());
            if (parkade.lair(rx, rz, ep)) assertNull(parkade.deck(rx, rz, ep, parkade.floors() - 1).full());
        }
    }
}
