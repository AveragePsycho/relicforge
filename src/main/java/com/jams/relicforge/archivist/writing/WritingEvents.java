package com.jams.relicforge.archivist.writing;

import com.jams.relicforge.RelicForge;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;

/**
 * The rewards' test commands, and their place in the creative Relics tab (operators only, with the test relics: they are
 * a finale's prize, not a builder's block).
 * <ul>
 *   <li>{@code /relicforge archivist rewards [players]}: what the finale gives each player who took part (3 Ink, 2 Vellum,
 *       a Shard of the Sun, a Sealed Eye).</li>
 *   <li>{@code /relicforge archivist ink|vellum [count]}: just the writing materials, to try the screen.</li>
 * </ul>
 * Registered as its own branch of {@code /relicforge archivist}; Brigadier merges it into ArchivistCommands.node().
 */
public final class WritingEvents {
    private WritingEvents() {}

    @Mod.EventBusSubscriber(modid = RelicForge.MODID)
    public static final class Game {
        private Game() {}

        @SubscribeEvent
        public static void commands(RegisterCommandsEvent event) {
            event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                    .then(Commands.literal("archivist")
                            .then(Commands.literal("rewards").requires(s -> s.hasPermission(2))
                                    .executes(c -> rewards(c.getSource(), java.util.List.of(c.getSource().getPlayerOrException())))
                                    .then(Commands.argument("players", EntityArgument.players())
                                            .executes(c -> rewards(c.getSource(), EntityArgument.getPlayers(c, "players")))))
                            .then(Commands.literal("ink").requires(s -> s.hasPermission(2))
                                    .executes(c -> give(c.getSource(), new ItemStack(WritingRegistry.ORIGINAL_INK.get(), 1)))
                                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                            .executes(c -> give(c.getSource(), new ItemStack(WritingRegistry.ORIGINAL_INK.get(),
                                                    IntegerArgumentType.getInteger(c, "count"))))))
                            .then(Commands.literal("vellum").requires(s -> s.hasPermission(2))
                                    .executes(c -> give(c.getSource(), new ItemStack(WritingRegistry.VELLUM.get(), 1)))
                                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                            .executes(c -> give(c.getSource(), new ItemStack(WritingRegistry.VELLUM.get(),
                                                    IntegerArgumentType.getInteger(c, "count"))))))));
        }

        private static int rewards(CommandSourceStack source, Collection<ServerPlayer> players) {
            for (ServerPlayer p : players) {
                WritingService.reward(p);
                source.sendSuccess(() -> Component.translatable("message.relicforge.writing.given", p.getDisplayName(),
                        WritingService.INK_PER_PLAYER, WritingService.VELLUM_PER_PLAYER), true);
            }
            return players.size();
        }

        private static int give(CommandSourceStack source, ItemStack stack) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
            int count = stack.getCount();
            WritingService.give(source.getPlayerOrException(), stack);
            return count;
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Tabs {
        private Tabs() {}

        @SubscribeEvent
        public static void build(BuildCreativeModeTabContentsEvent event) {
            if (event.getTabKey() != com.jams.relicforge.registry.ModCreativeTabs.RELICS.getKey() || !event.hasPermissions()) return;
            event.accept(WritingRegistry.ORIGINAL_INK.get());
            event.accept(WritingRegistry.VELLUM.get());
            event.accept(WritingRegistry.SUN_SHARD_ITEM.get());
            event.accept(WritingRegistry.SEALED_EYE_ITEM.get());
        }
    }
}
