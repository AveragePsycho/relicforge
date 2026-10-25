package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.rune.WorksAdmin;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Admin tools for Runeworks and everything else that keeps chunks loaded (audit 2026-10-25, P3, Runeworks finding 6),
 * kept apart from RelicCommand:
 * <pre>
 *   /relicforge works list [player]     works keystones by owner (with a player: each one, its kind, place and status)
 *   /relicforge works anchors           every Anchor, open gate or tear and Warband hold keeping chunks loaded, by owner,
 *                                       with chunks used against the budget and when the owner was last online
 *   /relicforge works sleep player      none of that player's works run and their chunk holds let go, until
 *   /relicforge works wake player       wakes them
 * </pre>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksCommand {
    private WorksCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("works")
                        .then(Commands.literal("list")
                                .executes(c -> say(c, WorksAdmin.list(c.getSource().getServer(), null)))
                                .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                        .executes(c -> say(c, WorksAdmin.list(c.getSource().getServer(), one(c))))))
                        .then(Commands.literal("anchors").executes(c -> say(c, WorksAdmin.anchors(c.getSource().getServer()))))
                        .then(Commands.literal("sleep").then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .executes(c -> say(c, WorksAdmin.sleep(c.getSource().getServer(), one(c), true)))))
                        .then(Commands.literal("wake").then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .executes(c -> say(c, WorksAdmin.sleep(c.getSource().getServer(), one(c), false)))))));
    }

    private static UUID one(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Collection<GameProfile> profiles = GameProfileArgument.getGameProfiles(c, "player");
        return profiles.iterator().next().getId();
    }

    private static int say(CommandContext<CommandSourceStack> c, List<String> lines) {
        for (String line : lines) c.getSource().sendSuccess(() -> Component.literal(line), false);
        return lines.size();
    }
}
