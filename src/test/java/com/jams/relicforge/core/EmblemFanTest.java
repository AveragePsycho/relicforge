package com.jams.relicforge.core;

import com.jams.relicforge.core.ui.EmblemFan;
import com.jams.relicforge.core.ui.RadialArt;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Emblems step 4: where an emblem's fan opens in the radial menu, and what the pointer lands on. */
class EmblemFanTest {
    @Test
    void theFanOpensWithItsLastUsedMemberUnderThePointer() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}}) {
            RadialArt.Layout l = RadialArt.layout(screen[0], screen[1]);
            for (int slot = 0; slot < 10; slot++) {
                for (int members = 2; members <= 6; members++) {
                    for (int last = 0; last < members; last++) {
                        EmblemFan.Geometry f = EmblemFan.of(l, slot, 10, members, last, screen[0], screen[1]);
                        // The last-used member faces the way the pointer came in.
                        double a = RadialArt.angle(slot, 10);
                        int px = f.fan().cx() + (int) Math.round(Math.sin(a) * f.fan().iconRadius());
                        int py = f.fan().cy() - (int) Math.round(Math.cos(a) * f.fan().iconRadius());
                        assertEquals(last, f.memberAt(px, py), "slot " + slot + ", " + members + " members, last " + last);
                        for (int m = 0; m < members; m++) {
                            int[] q = RadialArt.at(f.fan(), m, members, f.fan().iconRadius(), f.turn());
                            assertEquals(m, f.memberAt(q[0], q[1]), "member " + m + " finds itself");
                        }
                        assertEquals(-1, f.memberAt(f.fan().cx(), f.fan().cy()), "the hub picks the last used");
                    }
                }
            }
        }
    }

    @Test
    void theWheelMovesAwayFromTheFanAndBothStayOnScreen() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}}) {
            int w = screen[0], h = screen[1];
            RadialArt.Layout l = RadialArt.layout(w, h);
            for (int slot = 0; slot < 10; slot++) {
                EmblemFan.Geometry f = EmblemFan.of(l, slot, 10, 4, 0, w, h);
                double a = RadialArt.angle(slot, 10);
                double along = (f.wheelX() - l.cx()) * Math.sin(a) - (f.wheelY() - l.cy()) * Math.cos(a);
                assertTrue(along < 0, "slot " + slot + ": the wheel slides away from the emblem's side");
                double apart = Math.hypot(f.wheelX() - f.fan().cx(), f.wheelY() - f.fan().cy());
                double need = f.fan().rOut() + RadialArt.PUSH + RadialArt.NUMBERS + (l.rOut() + RadialArt.PUSH + RadialArt.NUMBERS) * f.wheelScale();
                assertTrue(apart >= need, "slot " + slot + ": fan and wheel apart (" + apart + " of " + need + ")");
                assertFalse(f.onWheel(l, f.fan().cx(), f.fan().cy()));
                int r = f.fan().rOut() + RadialArt.PUSH + RadialArt.NUMBERS;
                assertTrue(f.fan().cx() - r >= 0 && f.fan().cx() + r <= w && f.fan().cy() - r >= 0, "slot " + slot + ": fan on screen");
            }
        }
    }

    @Test
    void theReadoutFindsRoomClearOfBothRings() {
        for (int[] screen : new int[][] {{427, 240}, {640, 360}, {960, 540}}) {
            int w = screen[0], h = screen[1];
            RadialArt.Layout l = RadialArt.layout(w, h);
            for (int slot = 0; slot < 10; slot++) {
                EmblemFan.Geometry f = EmblemFan.of(l, slot, 10, 6, 0, w, h);
                // A wide plaque round the fan, or failing that one wrapped narrow beside it, or narrow without hints.
                int narrow = Math.max(120, EmblemFan.sideRoom(f, w));
                int[] at = EmblemFan.spot(f, l, Math.min(w - 8, 280), 62, w, h);
                if (at == null) at = EmblemFan.spot(f, l, narrow, 112, w, h);
                if (at == null) at = EmblemFan.spot(f, l, narrow, 52, w, h);
                assertNotNull(at, w + "x" + h + " slot " + slot + ": the readout has somewhere to go");
            }
        }
    }
}
