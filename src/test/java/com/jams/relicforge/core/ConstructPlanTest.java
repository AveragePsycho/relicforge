package com.jams.relicforge.core;

import com.jams.relicforge.core.blight.annex.ConstructPlan;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Part 5, step 4c: Constructs, small bodies of the Hegemon grammar with a few of its moves. */
class ConstructPlanTest {
    @Test
    void smallOneCoredBodiesWithTwoToFourMoves() {
        Set<Locomotion> classes = EnumSet.noneOf(Locomotion.class);
        Set<Move> moves = EnumSet.noneOf(Move.class);
        for (long seed = 0; seed < 80; seed++) {
            for (int strain : new int[]{125, 200, 350, 600}) {
                ConstructPlan.Plan p = ConstructPlan.of(seed, strain);
                assertEquals(1, p.genome().cores(), "one core");
                assertNotEquals(Locomotion.ANCHOR, p.genome().locomotion(), "a Construct hunts: never rooted");
                double[] b = HegemonGen.bounds(p.genome());
                double across = Math.max(b[3] - b[0], b[5] - b[2]), tall = b[4];
                assertTrue(Math.max(across, tall) >= ConstructPlan.MIN_SPAN - 0.5 && Math.max(across, tall) <= ConstructPlan.MAX_SPAN + 1,
                        "3 to 8 blocks: " + across + " by " + tall);
                assertTrue(b[1] >= -0.5, "stands on the floor, not under it: " + b[1]);
                int n = p.moves().size();
                assertTrue(n >= 2 && n <= 4, "2 to 4 moves: " + p.moves());
                Set<Move> own = new HashSet<>();
                for (var o : p.moves()) {
                    assertTrue(own.add(o.move()), "none twice");
                    assertFalse(o.parts().isEmpty());
                    for (int i : o.parts()) assertEquals(o.move().kind, p.genome().parts().get(i).kind(), "a move comes from its parts");
                }
                classes.add(p.genome().locomotion());
                moves.addAll(own);
            }
        }
        assertEquals(EnumSet.complementOf(EnumSet.of(Locomotion.ANCHOR)), classes, "every class but the Anchor turns up");
        assertTrue(moves.size() >= 6, "most moves turn up: " + moves);
    }

    @Test
    void theSameSeedGrowsTheSameConstructAndStrainMakesItBigger() {
        ConstructPlan.Plan a = ConstructPlan.of(42, 200);
        ConstructPlan.clear();
        ConstructPlan.Plan b = ConstructPlan.of(42, 200);
        assertNotSame(a, b, "grown again, not kept");
        assertEquals(a.genome().parts(), b.genome().parts());
        assertEquals(a.moves().stream().map(o -> o.move()).toList(), b.moves().stream().map(o -> o.move()).toList());
        assertTrue(ConstructPlan.span(125) < ConstructPlan.span(250) && ConstructPlan.span(250) < ConstructPlan.span(400));
        assertEquals(ConstructPlan.MIN_SPAN, ConstructPlan.span(100));
        assertEquals(ConstructPlan.MAX_SPAN, ConstructPlan.span(10_000));
        assertTrue(ConstructPlan.health(125) < ConstructPlan.health(350));
    }
}
