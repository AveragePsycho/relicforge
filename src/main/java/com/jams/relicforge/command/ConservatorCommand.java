package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.ConservatorRules;
import com.jams.relicforge.rune.Conservators;
import com.jams.relicforge.rune.conserve.HouseConservatorBlockEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge conservator ...} (Vault dungeons step 2), for whoever builds dungeon rooms: set a House
 * Conservator's box ({@code size <x> <y> <z>}, how far it reaches each way) and its orders ({@code orders hold,bar,...},
 * "all" or "none"), ask what one keeps ({@code show}), or list every order up in this level ({@code list}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ConservatorCommand {
    private ConservatorCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("conservator")
                        .then(Commands.literal("list").executes(ConservatorCommand::list))
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.literal("show").executes(ConservatorCommand::show))
                                .then(Commands.literal("size")
                                        .then(Commands.argument("x", IntegerArgumentType.integer(1, ConservatorRules.HOUSE_MOST))
                                                .then(Commands.argument("y", IntegerArgumentType.integer(1, ConservatorRules.HOUSE_MOST))
                                                        .then(Commands.argument("z", IntegerArgumentType.integer(1, ConservatorRules.HOUSE_MOST))
                                                                .executes(ConservatorCommand::size)))))
                                .then(Commands.literal("orders")
                                        .then(Commands.argument("orders", StringArgumentType.greedyString()).executes(ConservatorCommand::orders))))));
    }

    private static HouseConservatorBlockEntity at(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(c, "pos");
        if (c.getSource().getLevel().getBlockEntity(pos) instanceof HouseConservatorBlockEntity h) return h;
        c.getSource().sendFailure(Component.literal("No House Conservator at " + pos.toShortString()));
        return null;
    }

    private static int show(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HouseConservatorBlockEntity h = at(c);
        if (h == null) return 0;
        int[] r = h.half();
        c.getSource().sendSuccess(() -> Component.literal("Reaches " + r[0] + "/" + r[1] + "/" + r[2] + " each way ("
                + (2 * r[0] + 1) + "x" + (2 * r[1] + 1) + "x" + (2 * r[2] + 1) + "); orders " + ConservatorRules.ids(h.orders())
                + "; " + (h.fed() ? "fed by a House Font" : "no House Font reaches it")), false);
        return 1;
    }

    private static int size(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HouseConservatorBlockEntity h = at(c);
        if (h == null) return 0;
        h.set(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
        return show(c);
    }

    private static int orders(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        HouseConservatorBlockEntity h = at(c);
        if (h == null) return 0;
        int bits = ConservatorRules.parse(StringArgumentType.getString(c, "orders"));
        if (bits < 0) {
            c.getSource().sendFailure(Component.literal("Orders are: all, none, or any of hold, bar, dam, fix, bolt, plumb, unsnared"));
            return 0;
        }
        h.orders(bits);
        return show(c);
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        long now = level.getGameTime();
        int n = 0;
        for (Conservators.Kept k : Conservators.kept(level)) {
            if (k.until() < now) continue;
            n++;
            var b = k.box();
            String whose = k.owner() == null ? "the House" : k.owner().toString();
            c.getSource().sendSuccess(() -> Component.literal(k.key() + ": " + b.minX() + "," + b.minY() + "," + b.minZ() + " to "
                    + b.maxX() + "," + b.maxY() + "," + b.maxZ() + ", " + ConservatorRules.ids(k.orders()) + ", " + whose), false);
        }
        int total = n;
        c.getSource().sendSuccess(() -> Component.literal(total + " orders up here"), false);
        return n;
    }
}
