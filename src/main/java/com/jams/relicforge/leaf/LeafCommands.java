package com.jams.relicforge.leaf;

import com.jams.relicforge.core.leaf.Echo;
import com.jams.relicforge.core.leaf.LeafBook;
import com.jams.relicforge.core.leaf.Leaves;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
import com.jams.relicforge.stats.StatService;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.Locale;

/**
 * /relicforge leaf (New Leaf), for trying pages out without a board:
 * <pre>
 *   leaf                       your pages: count, Path, Echoes, the XP penalty, what the next page offers
 *   leaf ready [paragon]       XP to level 60 (and that many Paragon levels past it)
 *   leaf turn &lt;path&gt; [echo]    turn a page here (level 60 still needed; the echo from the offer, or the first offered)
 *   leaf lean &lt;family&gt; &lt;n&gt;     lean this run toward an Echo family
 *   leaf reset                 a blank book (XP and points untouched)
 *   leaf margin ...            the Margin ({@link com.jams.relicforge.leaf.margin.MarginCommands})
 * </pre>
 */
public final class LeafCommands {
    private LeafCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("leaf")
                .executes(LeafCommands::describe)
                .then(Commands.literal("ready")
                        .executes(c -> ready(c, 0))
                        .then(Commands.argument("paragon", IntegerArgumentType.integer(0, 100))
                                .executes(c -> ready(c, IntegerArgumentType.getInteger(c, "paragon")))))
                .then(Commands.literal("turn")
                        .then(Commands.argument("path", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Path.values()).map(Path::id), b))
                                .executes(c -> turn(c, null))
                                .then(Commands.argument("echo", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Echo.values()).map(Echo::id), b))
                                        .executes(c -> turn(c, StringArgumentType.getString(c, "echo"))))))
                .then(Commands.literal("lean")
                        .then(Commands.argument("family", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Echo.Family.values()).map(f -> f.name().toLowerCase(Locale.ROOT)), b))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, 100000))
                                        .executes(LeafCommands::lean))))
                .then(Commands.literal("reset").executes(LeafCommands::reset))
                .then(com.jams.relicforge.leaf.margin.MarginCommands.node());
    }

    private static PlayerStats stats(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        return SpatialCore.get(p).map(SpatialCore::stats).orElse(null);
    }

    private static int describe(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PlayerStats st = stats(c);
        if (st == null) return 0;
        LeafBook b = st.leaf();
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "New Leaf: %d/%d pages, XP +%d%%, level %d (peak %d), Paragon %d%n", b.leaves(), Leaves.MAX,
                Leaves.penaltyPercent(b.leaves()), st.level(), st.peak(), Leaves.paragon(st.xp())));
        s.append("Path: ").append(b.path() == null ? "-" : b.path().id()).append('\n');
        s.append("Echoes: ").append(b.echoes().isEmpty() ? "-" : String.join(", ", b.echoes().stream().map(Echo::id).toList())).append('\n');
        s.append("Leaning: ").append(Arrays.toString(b.tally())).append('\n');
        s.append("Next page offers: ").append(String.join(", ", NewLeaf.offers(p, st).stream().map(Echo::id).toList()));
        c.getSource().sendSuccess(() -> Component.literal(s.toString()), false);
        return 1;
    }

    private static int ready(CommandContext<CommandSourceStack> c, int paragon) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PlayerStats st = stats(c);
        if (st == null) return 0;
        long want = Assimilation.totalFor(Assimilation.MAX_LEVEL) + 40_000L * paragon;
        if (want > st.xp()) st.addXp(want - st.xp());
        SpatialCore.get(p).ifPresent(core -> StatService.sync(p, core));
        c.getSource().sendSuccess(() -> Component.literal("XP " + st.xp() + " (level " + st.level() + ", Paragon " + Leaves.paragon(st.xp()) + ")"), false);
        return 1;
    }

    private static int turn(CommandContext<CommandSourceStack> c, String echoId) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PlayerStats st = stats(c);
        Path path = Path.byId(StringArgumentType.getString(c, "path"));
        if (st == null || path == null) {
            c.getSource().sendFailure(Component.literal("No such Path"));
            return 0;
        }
        var offered = NewLeaf.offers(p, st);
        Echo echo = echoId == null ? (offered.isEmpty() ? null : offered.get(0)) : Echo.byId(echoId);
        if (!NewLeaf.turn(p, path, echo)) {
            c.getSource().sendFailure(Component.literal("Can't turn a page: level " + st.level() + ", " + st.leaf().leaves()
                    + " turned; offered " + offered.stream().map(Echo::id).toList()));
            return 0;
        }
        return 1;
    }

    private static int lean(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        PlayerStats st = stats(c);
        String f = StringArgumentType.getString(c, "family").toUpperCase(Locale.ROOT);
        Echo.Family family = Arrays.stream(Echo.Family.values()).filter(x -> x.name().equals(f)).findFirst().orElse(null);
        if (st == null || family == null) return 0;
        st.leaf().lean(family, IntegerArgumentType.getInteger(c, "n"));
        return describe(c);
    }

    private static int reset(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PlayerStats st = stats(c);
        if (st == null) return 0;
        st.leaf().clear();
        st.markDirty();
        SpatialCore.get(p).ifPresent(core -> StatService.sync(p, core));
        c.getSource().sendSuccess(() -> Component.literal("Blank book"), false);
        return 1;
    }
}
