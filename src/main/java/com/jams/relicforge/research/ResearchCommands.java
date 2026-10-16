package com.jams.relicforge.research;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.research.Deed;
import com.jams.relicforge.core.research.Dossier;
import com.jams.relicforge.core.research.Fund;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.core.research.Qualifier;
import com.jams.relicforge.core.research.Title;
import com.jams.relicforge.core.research.TitleRoller;
import com.jams.relicforge.core.research.TitleTheme;
import com.jams.relicforge.core.research.Verb;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * /relicforge research (rf398), for trying research out. These don't start the cheat grace, and a test deed counts in
 * creative too.
 * <pre>
 *   research                       the dossier: fund, owed, lines of inquiry, titles
 *   research deed [grade]          a deed of about that grade, with your real circumstances as its qualifiers
 *   research fund fill|empty       the fund full, or spent
 *   research title &lt;theme&gt; [rank]   a title of that theme (rank: uncommon..mythic)
 *   research reset                 a fresh dossier
 * </pre>
 */
public final class ResearchCommands {
    private ResearchCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("research")
                .executes(ResearchCommands::describe)
                .then(Commands.literal("deed")
                        .executes(c -> deed(c, Grade.FINDING))
                        .then(Commands.argument("grade", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Grade.values()).map(Grade::id), b))
                                .executes(c -> {
                                    Grade g = Grade.byId(StringArgumentType.getString(c, "grade"));
                                    if (g == null) {
                                        c.getSource().sendFailure(Component.literal("No such grade"));
                                        return 0;
                                    }
                                    return deed(c, g);
                                })))
                .then(Commands.literal("fund")
                        .then(Commands.literal("fill").executes(c -> fund(c, true)))
                        .then(Commands.literal("empty").executes(c -> fund(c, false))))
                .then(Commands.literal("title")
                        .then(Commands.argument("theme", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RelicContent.titles().keySet(), b))
                                .executes(c -> title(c, Rarity.UNCOMMON))
                                .then(Commands.argument("rank", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(new String[]{"uncommon", "rare", "fabled", "mythic"}, b))
                                        .executes(c -> {
                                            try {
                                                return title(c, Rarity.valueOf(StringArgumentType.getString(c, "rank").toUpperCase(Locale.ROOT)));
                                            } catch (IllegalArgumentException e) {
                                                c.getSource().sendFailure(Component.literal("No such rank"));
                                                return 0;
                                            }
                                        }))))
                .then(Commands.literal("reset").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    ResearchData data = ResearchData.of(p.server);
                    data.reset(p.getUUID());
                    data.dossier(p.getUUID()).start(Research.seed(p), Research.level(p), p.server.overworld().getGameTime());
                    data.setDirty();
                    Research.titlesChanged(p);
                    c.getSource().sendSuccess(() -> Component.literal("Research dossier reset"), false);
                    return 1;
                }));
    }

    private static int describe(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Dossier dz = ResearchData.of(p.server).dossier(p.getUUID());
        dz.refill(p.server.overworld().getGameTime(), Research.level(p));
        StringBuilder s = new StringBuilder();
        s.append(String.format(Locale.ROOT, "Research: level %d, fund %.0f / %.0f, owed %.0f%n", Research.level(p), dz.fund,
                Fund.capacity(Research.level(p)), dz.owed));
        s.append("Inquiries: ").append(String.join(", ", dz.inquiries)).append('\n');
        s.append("Findings: ").append(dz.findings.size()).append(", titles: ").append(dz.titles.size())
                .append(", slots: ").append(Dossier.slots(Research.renownRank(p))).append('\n');
        for (Title t : dz.titles)
            s.append(dz.worn.contains(t.key()) ? " * " : "   ").append(t.name()).append(" (").append(t.theme()).append(", ")
                    .append(t.rank().name().toLowerCase(Locale.ROOT)).append(t.first() ? ", first" : "").append(")\n");
        if (!Research.counts(p)) s.append("Deeds don't count right now (creative, or a cheat command in the last minute)");
        String out = s.toString().trim();
        c.getSource().sendSuccess(() -> Component.literal(out), false);
        return 1;
    }

    /** A deed scored about {@code g}: its base is the grade's threshold, before the qualifiers you bring. */
    private static int deed(CommandContext<CommandSourceStack> c, Grade g) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Set<Qualifier> qs = new LinkedHashSet<>();
        Set<String> tags = new HashSet<>();
        ResearchEvents.snapshot(p, qs, tags, true);
        int lvl = Research.level(p);
        long n = p.server.overworld().getGameTime();
        Deed d = new Deed(Verb.SLAY, "test:" + n, "a test subject", g.at, lvl, lvl, qs, tags, 1, 1);
        Dossier.Outcome o = Research.observe(p, d, true);
        if (o == null || o.score() == null) {
            c.getSource().sendFailure(Component.literal("Not recorded"));
            return 0;
        }
        String line = String.format(Locale.ROOT, "Scored %.0f (%s), qualifiers %s, bag %s, owed %.0f", o.score().total(),
                o.grade() == null ? "nothing" : o.grade().id(), qs, o.bag() == null ? "none" : o.bag().id(), o.owed());
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int fund(CommandContext<CommandSourceStack> c, boolean fill) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.dossier(p.getUUID());
        dz.refill(p.server.overworld().getGameTime(), Research.level(p));
        dz.fund = fill ? Fund.capacity(Research.level(p)) : 0;
        data.setDirty();
        c.getSource().sendSuccess(() -> Component.literal(fill ? "Research fund filled" : "Research fund emptied"), false);
        return 1;
    }

    private static int title(CommandContext<CommandSourceStack> c, Rarity rank) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(c, "theme");
        TitleTheme theme = RelicContent.titles().get(id);
        if (theme == null) {
            c.getSource().sendFailure(Component.literal("No such title theme: " + id));
            return 0;
        }
        ResearchData data = ResearchData.of(p.server);
        Dossier dz = data.dossier(p.getUUID());
        long day = Research.day(p.server), now = p.server.overworld().getGameTime();
        Grade g = rank == Rarity.MYTHIC ? Grade.LEGEND : rank == Rarity.FABLED ? Grade.BREAKTHROUGH : rank == Rarity.RARE ? Grade.DISCOVERY : Grade.FINDING;
        int lvl = Research.level(p);
        Deed d = new Deed(Verb.SLAY, "test:" + now, "a test subject", g.at, lvl, lvl, Set.of(), Set.of(), 1, 1);
        Title t = TitleRoller.roll(Map.of(id, theme), d, g, Research.seed(p) ^ now, Set.of(), false, Writeups.of(com.jams.relicforge.core.research.Writeup.of(d)).getString(), day);
        if (t == null) {
            c.getSource().sendFailure(Component.literal("That theme rolled no title"));
            return 0;
        }
        Title given = t.withRank(rank);
        dz.titles.add(given);
        // Worn at once, and the slot left free to change again (a test shouldn't wait a day).
        int slot = firstFree(dz, Research.renownRank(p));
        if (slot < dz.swappedAt.size()) dz.swappedAt.set(slot, Long.MIN_VALUE);
        if (dz.wear(slot, given.key(), Research.renownRank(p), now)) dz.swappedAt.set(slot, Long.MIN_VALUE);
        data.setDirty();
        Research.titlesChanged(p);
        c.getSource().sendSuccess(() -> Component.literal("Gave the title " + given.name()), false);
        return 1;
    }

    private static int firstFree(Dossier dz, int renownRank) {
        int slots = Dossier.slots(renownRank);
        for (int i = 0; i < slots; i++) if (i >= dz.worn.size() || dz.worn.get(i).isEmpty()) return i;
        return 0;
    }
}
