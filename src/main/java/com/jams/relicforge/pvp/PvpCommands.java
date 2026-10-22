package com.jams.relicforge.pvp;

import com.jams.relicforge.core.pvp.PvpRules;
import com.jams.relicforge.core.pvp.Standing;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * /relicforge pvp (Backrooms PvP), for ops tuning it.
 * <pre>
 *   pvp standing [player]     a Standing, part by part, and whether they're Noticed or graced
 *   pvp test &lt;victim&gt;         what killing them would be worth to you now (gap, factor, the score before qualifiers)
 * </pre>
 */
public final class PvpCommands {
    private PvpCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("pvp")
                .then(Commands.literal("standing")
                        .executes(c -> standing(c, c.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> standing(c, EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("test")
                        .then(Commands.argument("victim", EntityArgument.player())
                                .executes(c -> test(c, EntityArgument.getPlayer(c, "victim")))));
    }

    private static int standing(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        Standing s = PvpKills.standing(p);
        long now = p.server.overworld().getGameTime();
        PvpData data = PvpData.of(p.server);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "%s stands %.1f: level %d + gear %.1f (relics %.1f, artifacts %.1f, titles %.1f; capped at %.0f). Notice %.2f%s%s. Here PvP is %s.",
                p.getGameProfile().getName(), s.total(), s.level(), s.gear(), s.relics(), s.artifacts(), s.titles(), Standing.GEAR_CAP,
                data.notice(p.getUUID(), now), data.noticed(p.getUUID(), now) ? " (Noticed)" : "", PvpZones.graced(p) ? ", in arrival grace" : "",
                PvpZones.pvpIn(p.level()) ? "on" : "off")), false);
        return 1;
    }

    private static int test(CommandContext<CommandSourceStack> c, ServerPlayer victim) throws CommandSyntaxException {
        ServerPlayer killer = c.getSource().getPlayerOrException();
        long now = killer.server.overworld().getGameTime();
        double v = PvpKills.worth(victim, PvpKills.standing(victim).total(), now), k = PvpKills.standing(killer).total();
        double gap = v - k, f = PvpRules.disparity(gap);
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "Killing %s: their worth %.1f against your %.1f, gap %.1f, x%.2f, %.0f before qualifiers and novelty%s. Allowed here: %s.",
                victim.getGameProfile().getName(), v, k, gap, f, PvpRules.BASE * f, PvpRules.punchingDown(gap) ? " (punching down: Notice)" : "",
                PvpZones.allowed(killer, victim) ? "yes" : "no")), false);
        return 1;
    }
}
