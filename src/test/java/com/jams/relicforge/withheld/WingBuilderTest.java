package com.jams.relicforge.withheld;

import com.jams.relicforge.core.withheld.dungeon.DungeonKit;
import com.jams.relicforge.core.withheld.dungeon.DungeonPlan;
import com.jams.relicforge.core.withheld.dungeon.Facing;
import com.jams.relicforge.withheld.stacks.WingBuilderChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Vault dungeons step 4: a room's structure file lands where the planner put it, turned its way; openings are their size. */
class WingBuilderTest {
    @Test
    void templatesLandWhereThePlanSaysEvenTurned() {
        DungeonKit.Room room = new DungeonKit.Room("t", DungeonKit.Kind.PUZZLE, 7, 5, 11, List.of(), false);
        int[][] cells = {{0, 0, 0}, {6, 1, 0}, {0, 2, 10}, {6, 4, 10}, {3, 0, 5}, {2, 3, 9}};
        for (int rot = 0; rot < 4; rot++) {
            DungeonPlan.Placed p = new DungeonPlan.Placed(0, room, rot, 40, 8, -16);
            int[] off = DungeonPlan.turned(0, 0, room.sx(), room.sz(), rot);
            BlockPos at = new BlockPos(p.x() + off[0], p.y(), p.z() + off[1]);
            for (int[] c : cells) {
                BlockPos mc = at.offset(StructureTemplate.transform(new BlockPos(c[0], c[1], c[2]), Mirror.NONE,
                        WingBuilderChecks.rotation(rot), BlockPos.ZERO));
                int[] ours = p.at(c[0], c[1], c[2]);
                assertEquals(new BlockPos(ours[0], ours[1], ours[2]), mc, "rot " + rot + " cell " + c[0] + "," + c[1] + "," + c[2]);
            }
        }
    }

    @Test
    void openingsAreTheirSize() {
        BlockPos c = new BlockPos(10, 5, 10);
        List<BlockPos> ns = WingBuilderChecks.opening(c, Facing.NORTH, 3, 4);
        assertEquals(12, ns.size());
        for (BlockPos p : ns) assertEquals(10, p.getZ());
        List<BlockPos> ew = WingBuilderChecks.opening(c, Facing.EAST, 5, 2);
        assertEquals(10, ew.size());
        for (BlockPos p : ew) assertEquals(10, p.getX());
        assertEquals(9, WingBuilderChecks.opening(c, Facing.UP, 3, 3).size());
        assertEquals(2, WingBuilderChecks.number("key_2"));
    }
}
