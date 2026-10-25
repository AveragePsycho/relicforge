package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.warband.WarbandService;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge warband release <player>} (audit 2026-10-25 P2): an admin sends home every soldier of a commander,
 * online or not, so villagers and golems a departed player recruited go back to their lives. Its own class, off the
 * {@link RelicCommand} merge hotspot; Brigadier joins it under the same {@code relicforge} root.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WarbandCommand {
    private WarbandCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("warband").then(Commands.literal("release")
                        .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(c -> {
                            int total = 0;
                            for (GameProfile g : GameProfileArgument.getGameProfiles(c, "player")) {
                                int n = WarbandService.releaseAll(c.getSource().getServer(), g.getId());
                                total += n;
                                c.getSource().sendSuccess(() -> Component.literal("Sent home " + n + " loaded soldiers of " + g.getName()
                                        + "; the rest go home as they load."), true);
                            }
                            return total;
                        })))));
    }
}
