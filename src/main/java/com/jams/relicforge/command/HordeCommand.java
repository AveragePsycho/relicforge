package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.horde.HordeService;
import com.jams.relicforge.horde.HordeYard;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge testbench horde [count]} lays the horde test yard (horde.HordeYard) round you and starts a crowd
 * of {@code count} (default 400) at its far end. {@code horde stats} reads out what it costs (tick time, split, agents,
 * entities, traffic per player); {@code horde noise} makes a loud noise where you stand; {@code horde stop} ends it.
 * Op only; the yard is a measuring rig, not content.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HordeCommand {
    private HordeCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("testbench").then(Commands.literal("horde")
                        .executes(c -> yard(c, 400, 0))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 20000))
                                .executes(c -> yard(c, IntegerArgumentType.getInteger(c, "count"), 0))
                                .then(Commands.argument("cap", IntegerArgumentType.integer(1, 5000))
                                        .executes(c -> yard(c, IntegerArgumentType.getInteger(c, "count"),
                                                IntegerArgumentType.getInteger(c, "cap")))))
                        .then(Commands.literal("stats").executes(HordeCommand::stats))
                        .then(Commands.literal("noise").executes(HordeCommand::noise))
                        .then(Commands.literal("tint").executes(HordeCommand::tint))
                        .then(Commands.literal("stop").executes(HordeCommand::stop)))));
    }

    /** cap 0 keeps the tuning's walking-crowd cap (300 round one player); a stress test raises it. */
    private static int yard(CommandContext<CommandSourceStack> c, int count, int cap) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        if (p.blockPosition().getY() + HordeYard.HIGH >= level.getMaxBuildHeight() || p.blockPosition().getY() - 4 < level.getMinBuildHeight()) {
            c.getSource().sendFailure(Component.literal("No room for the horde yard at this height."));
            return 0;
        }
        HordeService.Instance in = HordeYard.build(level, p.blockPosition(), count);
        if (cap > 0) {
            in.director.tune.localCap = cap;
            in.director.tune.globalCap = Math.max(in.director.tune.globalCap, cap);
        }
        int walking = in.director.tune.localCap;
        p.teleportTo(level, p.getBlockX() + 0.5, p.getBlockY() + 1, p.getBlockZ() + 0.5, 90, 10); // face west
        c.getSource().sendSuccess(() -> Component.literal("Horde yard built with " + count
                + " Bloomed at its west end, at most " + walking + " walking at once. Read the cost with /relicforge testbench horde stats."), true);
        return 1;
    }

    private static int stats(CommandContext<CommandSourceStack> c) {
        HordeService.Instance in = HordeService.get(c.getSource().getLevel());
        if (in == null) {
            c.getSource().sendFailure(Component.literal("No horde running in this dimension."));
            return 0;
        }
        for (String line : in.stats()) c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    /** Swap view: crowd figures blue, Bloomed glowing (toggles). */
    private static int tint(CommandContext<CommandSourceStack> c) {
        HordeService.Instance in = HordeService.get(c.getSource().getLevel());
        if (in == null) {
            c.getSource().sendFailure(Component.literal("No horde running in this dimension."));
            return 0;
        }
        boolean on = in.toggleTint();
        c.getSource().sendSuccess(() -> Component.literal(on ? "Swap view on: crowd figures blue, Bloomed glowing."
                : "Swap view off."), false);
        return 1;
    }

    private static int noise(CommandContext<CommandSourceStack> c) {
        var pos = c.getSource().getPosition();
        HordeService.noise(c.getSource().getLevel(), pos.x, pos.y, pos.z, 96, 1f);
        c.getSource().sendSuccess(() -> Component.literal("Noise made."), false);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> c) {
        HordeService.stop(c.getSource().getLevel());
        c.getSource().sendSuccess(() -> Component.literal("Horde stopped."), true);
        return 1;
    }
}
