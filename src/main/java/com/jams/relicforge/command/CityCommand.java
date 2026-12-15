package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.city.CityOutbreak;
import com.jams.relicforge.city.CitySites;
import com.jams.relicforge.city.CitySpawns;
import com.jams.relicforge.core.city.CitySite;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge city ...} (zombie outbreak brief C), for admins and testing:
 * <pre>
 *   city                         the outbreak flag, whether this world has cities, and the site where you stand
 *   city outbreak on|off|auto    force the season flag (auto: active when the season began with city biomes)
 *   city quiet true|false        as if the pinnacle fight were won (the Research Floor's cells free again)
 *   city site                    read the chunk you stand in again, then say its site
 * </pre>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class CityCommand {
    private CityCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("city").executes(CityCommand::status)
                        .then(Commands.literal("outbreak")
                                .then(Commands.literal("on").executes(c -> mode(c, CityOutbreak.Mode.ON)))
                                .then(Commands.literal("off").executes(c -> mode(c, CityOutbreak.Mode.OFF)))
                                .then(Commands.literal("auto").executes(c -> mode(c, CityOutbreak.Mode.AUTO))))
                        .then(Commands.literal("quiet").then(Commands.argument("quiet", BoolArgumentType.bool()).executes(CityCommand::quiet)))
                        .then(Commands.literal("site").executes(CityCommand::site))));
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        CityOutbreak d = CityOutbreak.of(server);
        String line = "The Bloom " + (CityOutbreak.active(server) ? "ACTIVE" : CityOutbreak.present(server) ? "quieted" : "absent") + " (mode " + d.mode().id
                + (d.armed() ? ", season began with cities" : ", season began without cities") + (d.quieted() ? ", quieted" : "") + "); city biomes " + (CityBiomes.exist(server) ? "present" : "none")
                + "; Research Floor " + (CityOutbreak.holdsFloor(server) ? "held shut" : "free");
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        ServerLevel level = c.getSource().getLevel();
        BlockPos pos = BlockPos.containing(c.getSource().getPosition());
        String here = "Here: " + (CitySpawns.inCity(level, pos) ? "city" : "not city") + ", site " + CitySites.at(level, pos).id
                + (CitySites.read(level, new ChunkPos(pos)) ? "" : " (chunk not read yet)");
        c.getSource().sendSuccess(() -> Component.literal(here), false);
        return 1;
    }

    private static int mode(CommandContext<CommandSourceStack> c, CityOutbreak.Mode mode) {
        MinecraftServer server = c.getSource().getServer();
        CityOutbreak.setMode(server, mode);
        boolean on = CityOutbreak.active(server);
        c.getSource().sendSuccess(() -> Component.literal("The Bloom mode " + mode.id + ": now " + (on ? "active" : "off")), true);
        return 1;
    }

    private static int quiet(CommandContext<CommandSourceStack> c) {
        boolean q = BoolArgumentType.getBool(c, "quiet");
        CityOutbreak.quiet(c.getSource().getServer(), q);
        c.getSource().sendSuccess(() -> Component.literal(q ? "The cities are quiet for this season" : "The Bloom is awake again"), true);
        return 1;
    }

    private static int site(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos pos = BlockPos.containing(c.getSource().getPosition());
        int[] marks = CitySites.read(level, level.getChunkAt(pos));
        CitySite s = CitySites.at(level, pos);
        c.getSource().sendSuccess(() -> Component.literal("Read " + marks.length + " city containers in this chunk; site here: " + s.id), false);
        return 1;
    }
}
