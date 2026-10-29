package com.jams.relicforge.archivist.fight;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.godbox.GodboxState;
import com.jams.relicforge.archivist.godbox.Rewinding;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.fight.CoreShape;
import com.jams.relicforge.core.archivist.fight.Pace;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Test commands for Act 1 and the Godbox, under {@code /relicforge archivist} (the prelude's part of the finale owns
 * the rest of that node; Brigadier joins the two):
 * <pre>
 *   archivist opening              Act 1 as it stands: the clock, blows, ground taken, cracks, bleeds, stations, journal
 *   archivist opening strike       the next blow on the dome, now
 *   archivist opening take [r]     an arm takes ground right here (radius r), now
 *   archivist opening putback      one of its own arms sets a taken core down near you
 *   archivist opening station      a field station is dropped near you
 *   archivist opening crack        the next crack in the wall opens
 *   archivist opening debris       a shard of the dome falls on you
 *   archivist opening clock <n>    winds the fight's clock on n ticks
 *   archivist opening forget       forgets Act 1's records (the journal and the damage stay)
 *   archivist godbox               a Godbox in your hands
 *   archivist godbox open          plays the journal back now, as if the Godbox were opened
 *   archivist godbox reset         forgets that the world's Godbox was given and used
 * </pre>
 * The act's commands work while the finale is at {@code opening} ({@code /relicforge archivist stage opening}).
 */
public final class FightCommands {
    private FightCommands() {}

    /** A season turn (season soft wipe, Q7 B): the opening's records and the Godbox forgotten, as "forget" and "godbox reset". */
    public static void seasonReset(net.minecraft.server.MinecraftServer server) {
        FightData.of(server).reset();
        Arms.clear();
        Takings.clear();
        Bleeds.clear();
        Rewinding.reset(server);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("archivist")
                .then(Commands.literal("opening").executes(FightCommands::describe)
                        .then(Commands.literal("strike").executes(c -> act(c, (level, d, p) -> {
                            ArchivistFight.strike(level, d);
                            return "Blow " + d.strikes + ", the tear at " + Pace.tear(d.strikes);
                        })))
                        .then(Commands.literal("take").executes(c -> take(c, 20))
                                .then(Commands.argument("r", IntegerArgumentType.integer(CoreShape.MIN_RADIUS, CoreShape.MAX_RADIUS))
                                        .executes(c -> take(c, IntegerArgumentType.getInteger(c, "r")))))
                        .then(Commands.literal("putback").executes(c -> act(c, (level, d, p) -> {
                            int before = d.putBacks;
                            Takings.putBack(level, d, p);
                            return "An arm comes down gently" + (d.putBacks == before ? " (if any core is left to set down)" : "");
                        })))
                        .then(Commands.literal("station").executes(c -> act(c, (level, d, p) ->
                                FieldStations.begin(level, d, p) ? "A station is coming down" : "Nowhere near you would take one"))
                        )
                        .then(Commands.literal("crack").executes(c -> act(c, (level, d, p) -> {
                            WallCracks.begin(level, d);
                            FightData.Crack k = d.cracks.get(d.cracks.size() - 1);
                            return "Crack " + k.id + " at " + WallCracks.foot(level, k.angle).toShortString();
                        })))
                        .then(Commands.literal("debris").executes(c -> act(c, (level, d, p) -> {
                            Debris.drop(level, p.getX() + 6, p.getZ() + 6, level.getRandom());
                            return "Look up";
                        })))
                        .then(Commands.literal("clock").then(Commands.argument("n", IntegerArgumentType.integer(1))
                                .executes(c -> act(c, (level, d, p) -> {
                                    d.clock += IntegerArgumentType.getInteger(c, "n");
                                    d.setDirty();
                                    return "Clock at " + d.clock;
                                }))))
                        .then(Commands.literal("forget").executes(c -> {
                            FightData.of(c.getSource().getServer()).reset();
                            Arms.clear();
                            Takings.clear();
                            Bleeds.clear();
                            return describe(c);
                        })))
                .then(Commands.literal("godbox").executes(c -> {
                            Rewinding.give(c.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("open").executes(c -> {
                            Rewinding.start(c.getSource().getServer(), c.getSource().getTextName());
                            c.getSource().sendSuccess(() -> Component.literal("Playing back " + DamageJournal.of(c.getSource().getServer().overworld()).describe()), false);
                            return 1;
                        }))
                        .then(Commands.literal("reset").executes(c -> {
                            Rewinding.reset(c.getSource().getServer());
                            c.getSource().sendSuccess(() -> Component.literal("The world's Godbox is forgotten"), false);
                            return 1;
                        })));
    }

    interface Act {
        String run(ServerLevel level, FightData d, ServerPlayer p);
    }

    private static int act(CommandContext<CommandSourceStack> c, Act act) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        MinecraftServer server = c.getSource().getServer();
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (ArchivistState.of(server).stage() != Stage.OPENING) {
            c.getSource().sendFailure(Component.literal("Act 1 runs at the opening stage: /relicforge archivist stage opening"));
            return 0;
        }
        ServerLevel level = server.overworld();
        if (p.level() != level) {
            c.getSource().sendFailure(Component.literal("In the overworld"));
            return 0;
        }
        FightData d = FightData.of(server);
        if (!d.begun) ArchivistFight.begin(level, d);
        String said = act.run(level, d, p);
        c.getSource().sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    private static int take(CommandContext<CommandSourceStack> c, int radius) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return act(c, (level, d, p) -> {
            CoreShape s = new CoreShape(p.getBlockX(), p.getBlockZ(), radius, CoreShape.MIN_DEPTH + radius / 2, level.getRandom().nextInt());
            Takings.begin(level, d, s, true);
            return "An arm is coming down on you (core " + radius + " across " + s.depth() + " deep)";
        });
    }

    private static int describe(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        FightData d = FightData.of(server);
        GodboxState gs = GodboxState.of(server);
        StringBuilder b = new StringBuilder("Act 1: ").append(d.begun ? "begun" : "not begun")
                .append(", clock ").append(d.clock)
                .append(", blows ").append(d.strikes).append(" (tear ").append(Pace.tear(d.strikes)).append(")")
                .append(", ground taken ").append(d.taken).append(" (set back ").append(d.putBacks).append(")")
                .append(", cracks ").append(d.cracks.size())
                .append(", bleeds ").append(d.runs.size())
                .append(", stations ").append(d.standing()).append(" standing of ").append(d.dropped)
                .append(", Hives rooted ").append(d.hives.size())
                .append(", arms reaching ").append(Arms.active().size())
                .append("\nJournal: ").append(DamageJournal.of(server.overworld()).describe())
                .append("\nGodbox: ").append(gs.given ? "given" : "not given").append(gs.used ? ", used by " + gs.usedBy : "")
                .append(gs.rewinding ? ", putting the world back" : "");
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
