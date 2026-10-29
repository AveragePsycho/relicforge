package com.jams.relicforge.leaf.margin;

import com.jams.relicforge.core.leaf.margin.MarginBook;
import com.jams.relicforge.core.leaf.margin.MarginNode;
import com.jams.relicforge.core.leaf.margin.MarginWeb;
import com.jams.relicforge.core.leaf.margin.Margins;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.PlayerStats;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /relicforge leaf margin (the Margin), for trying it without a board:
 * <pre>
 *   leaf margin                     Ink, inked/written, Incipits, Rubrics and Seals, what it gives
 *   leaf margin open &lt;sector|gutter&gt; open an Incipit
 *   leaf margin write &lt;key&gt;         write a place ("g.iron_palm", "r.one_well", "s.might.spine.2")
 *   leaf margin erase &lt;key&gt;         erase it (free here)
 *   leaf margin hand &lt;key&gt; &lt;0-2&gt;    choose at a Hand
 *   leaf margin toward &lt;key&gt;        write the shortest road to a place
 *   leaf margin clear               a blank Margin
 * </pre>
 */
public final class MarginCommands {
    private MarginCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("margin")
                .executes(MarginCommands::describe)
                .then(Commands.literal("open").then(Commands.argument("sector", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("might", "finesse", "vitality", "intellect", "spirit", "resolve", "gutter"), b))
                        .executes(MarginCommands::open)))
                .then(Commands.literal("write").then(key().executes(c -> write(c, StringArgumentType.getString(c, "key")))))
                .then(Commands.literal("erase").then(key().executes(MarginCommands::erase)))
                .then(Commands.literal("hand").then(key().then(Commands.argument("choice", IntegerArgumentType.integer(0, 2))
                        .executes(MarginCommands::hand))))
                .then(Commands.literal("toward").then(key().executes(MarginCommands::toward)))
                .then(Commands.literal("clear").executes(MarginCommands::clear));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> key() {
        return Commands.argument("key", StringArgumentType.string())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(MarginWeb.standard().nodes().stream()
                        .filter(n -> n.kind() != MarginNode.Kind.STROKE && n.kind() != MarginNode.Kind.INCIPIT).map(n -> "\"" + n.key() + "\""), b));
    }

    private static PlayerStats stats(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        return SpatialCore.get(p).map(SpatialCore::stats).orElse(null);
    }

    private static int describe(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        PlayerStats st = stats(c);
        if (st == null) return 0;
        MarginBook b = MarginService.book(st);
        int pages = MarginService.pages(st);
        MarginWeb web = MarginService.web();
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "Margin: %d pages, Ink %d, written %d, inked %d (level %d)%n", pages, Margins.ink(pages),
                b.plan().size(), Margins.inked(b, st.level(), pages), st.level()));
        List<String> inc = new ArrayList<>();
        for (int i : b.incipits()) inc.add(i == Margins.GUTTER ? "gutter" : com.jams.relicforge.core.leaf.margin.MarginContent.SECTORS[i]);
        s.append("Incipits: ").append(inc).append(" (rim ").append(Margins.rimIncipits(pages)).append(Margins.gutterOpens(pages) ? " + gutter" : "").append(")\n");
        s.append("Rubrics and Seals: ").append(Margins.keystonesWritten(web, b)).append('/').append(Margins.keystones(pages))
                .append(' ').append(Margins.keystonesLit(web, MarginService.lit(st))).append('\n');
        List<String> named = new ArrayList<>();
        for (String k : b.plan()) if (!k.startsWith("s.")) named.add(k + (k.startsWith("h.") ? "=" + b.hand(k) : ""));
        s.append("Written: ").append(named).append('\n');
        Map<String, Double> steady = MarginService.steady(st);
        s.append("Gives: ");
        steady.forEach((k, v) -> s.append(k).append(' ').append(String.format(Locale.ROOT, "%+.3f", v)).append("  "));
        c.getSource().sendSuccess(() -> Component.literal(s.toString()), false);
        return 1;
    }

    private static int open(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "sector");
        int s = name.equals("gutter") ? Margins.GUTTER : List.of(com.jams.relicforge.core.leaf.margin.MarginContent.SECTORS).indexOf(name);
        return report(c, MarginService.open(p, s));
    }

    private static int write(CommandContext<CommandSourceStack> c, String key) throws CommandSyntaxException {
        return report(c, MarginService.write(c.getSource().getPlayerOrException(), key));
    }

    private static int erase(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return report(c, MarginService.erase(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "key"), true, true));
    }

    private static int hand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return report(c, MarginService.choose(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "key"),
                IntegerArgumentType.getInteger(c, "choice")));
    }

    private static int toward(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PlayerStats st = stats(c);
        if (st == null) return 0;
        List<String> road = Margins.road(MarginService.web(), MarginService.book(st), StringArgumentType.getString(c, "key"));
        if (road == null) return report(c, Margins.Result.NOT_JOINED);
        for (String k : road) {
            Margins.Result r = MarginService.write(p, k);
            if (r != Margins.Result.OK) return report(c, r);
        }
        return describe(c);
    }

    private static int clear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        PlayerStats st = stats(c);
        if (st == null) return 0;
        MarginService.book(st).clear();
        st.markDirty();
        return describe(c);
    }

    private static int report(CommandContext<CommandSourceStack> c, Margins.Result r) throws CommandSyntaxException {
        if (r != Margins.Result.OK) {
            c.getSource().sendFailure(Component.literal("Margin: " + r.name().toLowerCase(Locale.ROOT)));
            return 0;
        }
        return describe(c);
    }
}
