package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.withheld.stacks.Stacks;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;

/**
 * {@code /relicforge stacks ...} (Vault dungeons step 4), for testing a wing: {@code grow <suite>} grows it afresh (its
 * suite's rooms, stand-ins for the rest), {@code enter <suite>} takes you to its entry (growing it first if it isn't
 * yet), {@code show <suite>} says what stands.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class StacksCommand {
    private StacksCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("stacks")
                        .then(Commands.literal("grow").then(suite().executes(StacksCommand::grow)))
                        .then(Commands.literal("enter").then(suite().executes(StacksCommand::enter)))
                        .then(Commands.literal("show").then(suite().executes(StacksCommand::show)))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> suite() {
        return Commands.argument("suite", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Suite.values()).map(s -> s.id), b));
    }

    private static Suite suite(CommandContext<CommandSourceStack> c) {
        Suite s = Suite.byId(StringArgumentType.getString(c, "suite"));
        if (s == null) c.getSource().sendFailure(Component.literal("No suite " + StringArgumentType.getString(c, "suite")));
        return s;
    }

    private static int grow(CommandContext<CommandSourceStack> c) {
        Suite s = suite(c);
        if (s == null) return 0;
        if (!Stacks.grow(c.getSource().getServer(), s)) {
            c.getSource().sendFailure(Component.literal("The " + s.id + " wing can't grow now (building already, or no plan)"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Growing the " + s.id + " wing at " + Stacks.origin(s).toShortString()), true);
        return 1;
    }

    private static int enter(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Suite s = suite(c);
        if (s == null) return 0;
        ServerPlayer p = c.getSource().getPlayerOrException();
        boolean built = Stacks.built(p.server, s);
        Stacks.enter(p, s, p.blockPosition());
        if (!built) c.getSource().sendSuccess(() -> Component.literal("The " + s.id + " wing is growing; try again in a moment"), false);
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> c) {
        Suite s = suite(c);
        if (s == null) return 0;
        c.getSource().sendSuccess(() -> Component.literal(Stacks.describe(c.getSource().getServer(), s)), false);
        return 1;
    }
}
