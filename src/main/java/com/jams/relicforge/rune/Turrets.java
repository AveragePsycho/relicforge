package com.jams.relicforge.rune;

import com.jams.relicforge.core.rune.Program;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Turrets (rf94, Runic Awling step 5): an array that shoots (a bolt rune) carved on top of a pillar two or
 * more blocks tall, with room above. Its head rises out of the top block, built of that block, turns after
 * whatever it watches and recoils as it fires the focus's own projectile from its barrel.
 */
public final class Turrets {
    private Turrets() {}

    /** Where the head turns, above the top block's centre (client/rune/ClientTurrets draws it about here). */
    public static final double PIVOT = 0.5 + 0.12 + 0.22;
    /** From the pivot to the barrel's mouth. */
    public static final double BARREL = 0.62;

    public static boolean is(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        if (face != Direction.UP || !ins.live()) return false;
        Program p = ins.compiled().program();
        if (p.actions().stream().noneMatch(a -> a.type().equals("bolt"))) return false;
        BlockPos below = pos.below(), above = pos.above();
        return level.getBlockState(pos).isCollisionShapeFullBlock(level, pos)
                && level.getBlockState(below).isCollisionShapeFullBlock(level, below)
                && level.getBlockState(above).getCollisionShape(level, above).isEmpty();
    }

    /** The barrel's mouth when aimed along {@code aim}. */
    public static Vec3 muzzle(BlockPos pos, Vec3 aim) {
        return Vec3.atCenterOf(pos).add(0, PIVOT, 0).add(aim.scale(BARREL));
    }
}
