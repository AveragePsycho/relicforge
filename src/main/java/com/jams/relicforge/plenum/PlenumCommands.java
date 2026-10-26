package com.jams.relicforge.plenum;

import com.jams.relicforge.core.plenum.ValveHalls;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.List;

/** {@code /relicforge plenum ...}: test commands for the plant (Nether expansion step 2). Admins only, like the rest. */
public final class PlenumCommands {
    private PlenumCommands() {}

    private static ServerLevel nether(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        if (p.level().dimension() != Level.NETHER) {
            c.getSource().sendFailure(Component.literal("Only in the Nether"));
            return null;
        }
        return p.serverLevel();
    }

    /** Takes you to the nearest Valve Hall's top room (within 2000 blocks). */
    public static int hall(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = nether(c, p);
        if (level == null) return 0;
        List<ValveHalls.Hall> halls = ValveHalls.near(level.getSeed(), p.getBlockX(), p.getBlockZ(), 2000);
        ValveHalls.Hall best = null;
        double bd = Double.MAX_VALUE;
        for (ValveHalls.Hall h : halls) {
            double d = Math.pow(h.x() - p.getX(), 2) + Math.pow(h.z() - p.getZ(), 2);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        if (best == null) {
            c.getSource().sendFailure(Component.literal("No Valve Hall within 2000 blocks"));
            return 0;
        }
        BlockPos at = new BlockPos(best.bx(2, 0), best.floor(0) + 1, best.bz(2, 0));
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), p.getXRot());
        ValveHalls.Hall h = best;
        c.getSource().sendSuccess(() -> Component.literal("Valve Hall at " + h.x() + " " + h.top() + " " + h.z() + ": " + h.rooms()
                + " rooms, " + h.valves() + " wheels, solved in " + h.puzzle(level.getSeed()).turnsToSolve() + " turns"), false);
        return 1;
    }

    /** Blows the Main nearest you now. */
    public static int blowdown(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = nether(c, p);
        if (level == null) return 0;
        if (!Blowdowns.force(level, p)) {
            c.getSource().sendFailure(Component.literal("No built Junction near enough (within 96 blocks, loaded)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("A Main blew"), false);
        return 1;
    }

    /** A Stoker in front of you. */
    public static int stoker(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        BlockPos at = BlockPos.containing(p.position().add(p.getLookAngle().multiply(3, 0, 3)));
        if (Stokers.stoker(p.serverLevel(), at, p.getRandom().nextLong()) == null) {
            c.getSource().sendFailure(Component.literal("No room for one there"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("A Stoker at " + at.toShortString()), false);
        return 1;
    }

    /**
     * In the overworld: sends the nearest Hive's root down now (founded once the Nether ground under it loads). In the
     * Nether: says which overworld Hives the nearest Hive is the root of.
     */
    public static int root(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        var h = com.jams.relicforge.blight.Hives.of(level).nearest(p.blockPosition());
        if (h == null) {
            c.getSource().sendFailure(Component.literal("No Hive here"));
            return 0;
        }
        if (level.dimension() == Level.OVERWORLD) {
            var root = com.jams.relicforge.blight.Roots.rootOf(level.getServer(), h);
            if (root != null) {
                c.getSource().sendSuccess(() -> Component.literal("Its root stands at " + root.heart.toShortString() + " in the Nether"), false);
                return 1;
            }
            com.jams.relicforge.blight.Roots.sendDown(level, h);
            c.getSource().sendSuccess(() -> Component.literal("Its root goes down under " + (h.heart.getX() >> 3) + " " + (h.heart.getZ() >> 3)
                    + " in the Nether (it roots once that ground loads)"), false);
            return 1;
        }
        var above = com.jams.relicforge.blight.Roots.above(level.getServer(), h);
        c.getSource().sendSuccess(() -> Component.literal("Hive at " + h.heart.toShortString() + " is the root of " + above.size() + " overworld Hive(s)"), false);
        return 1;
    }

    /** A pipework mimic hidden near you (it needs plant walls to hide against). */
    public static int mimic(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (Stokers.mimic(p.serverLevel(), p.blockPosition()) == null) {
            c.getSource().sendFailure(Component.literal("Nothing of the plant to hide against here"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Something in the pipework isn't a valve"), false);
        return 1;
    }
}
