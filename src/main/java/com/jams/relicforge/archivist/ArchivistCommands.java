package com.jams.relicforge.archivist;

import com.jams.relicforge.core.archivist.Gate;
import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.Stage;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.Arrays;

/**
 * /relicforge archivist (rf418), for trying the finale out. Each part of the finale adds its own subcommands here.
 * <pre>
 *   archivist                     the stage, the gate's facts, the journal and the arms
 *   archivist stage &lt;stage&gt;       jump to a stage (dormant, gated, prelude, opening, return, aftermath, cured)
 *   archivist gate                count the gate as met (it moves to gated within a few seconds)
 *   archivist journal &lt;n&gt;         in the prelude, wind the clock so n entries have surfaced
 *   archivist reset [all]         back to dormant, the journal forgotten (and the gate's facts with all)
 *   archivist beyond ...          the dark between (Act 2): see archivist.beyond.BeyondCommands
 *   archivist inside ...          inside the Archivist (the Return): see archivist.inside.InsideCommands
 *   archivist return ...          the set pieces and Ascension (Act 3): see archivist.setpieces.SetPieceCommands
 * </pre>
 */
public final class ArchivistCommands {
    private ArchivistCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("archivist")
                .executes(ArchivistCommands::describe)
                .then(Commands.literal("stage")
                        .then(Commands.argument("stage", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Stage.values()).map(Stage::id), b))
                                .executes(c -> {
                                    Stage s = Stage.byId(StringArgumentType.getString(c, "stage"));
                                    if (s == null) {
                                        c.getSource().sendFailure(Component.literal("No such stage"));
                                        return 0;
                                    }
                                    ArchivistState.stage(c.getSource().getServer(), s);
                                    return describe(c);
                                })))
                .then(Commands.literal("gate").executes(c -> {
                    ArchivistState.meetGate(c.getSource().getServer());
                    return describe(c);
                }))
                .then(Commands.literal("journal")
                        .then(Commands.argument("n", IntegerArgumentType.integer(1, Journal.ENTRIES))
                                .executes(c -> {
                                    ArchivistState.surfaceTo(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "n"));
                                    return describe(c);
                                })))
                .then(com.jams.relicforge.archivist.beyond.BeyondCommands.node())
                .then(com.jams.relicforge.archivist.inside.InsideCommands.node())
                .then(com.jams.relicforge.archivist.setpieces.SetPieceCommands.node())
                .then(Commands.literal("reset")
                        .executes(c -> {
                            ArchivistState.reset(c.getSource().getServer(), false);
                            return describe(c);
                        })
                        .then(Commands.literal("all").executes(c -> {
                            ArchivistState.reset(c.getSource().getServer(), true);
                            return describe(c);
                        })));
    }

    private static int describe(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        ArchivistState s = ArchivistState.of(server);
        Gate g = s.gate();
        StringBuilder b = new StringBuilder("Archivist: ").append(s.stage().id());
        b.append("\n  heads: ").append(g.heads().size()).append('/').append(Gate.HEADS.size());
        if (!g.headsDone()) b.append(" (left: ").append(String.join(", ", g.headsLeft())).append(')');
        b.append("\n  dragon: ").append(g.dragon() ? "killed" : "no").append(", Annex Hegemon: ").append(g.annexHegemon() ? "unmade" : "no");
        if (!s.kernelBy().isEmpty()) b.append("\n  Kernel sent by ").append(s.kernelBy());
        b.append("\n  journal: ").append(s.surfaced(server)).append('/').append(Journal.ENTRIES).append(" surfaced");
        b.append("\n  arms: ").append(s.armsBlighted()).append(" blighted, ").append(s.armsFreed()).append(" freed");
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
