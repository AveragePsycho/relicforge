package com.jams.relicforge.blight.spine;

import com.jams.relicforge.core.blight.spine.SpineRules;
import com.jams.relicforge.core.blight.spine.Step;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

/**
 * /relicforge spine (the mid-game spine), for ops testing it.
 * <pre>
 *   spine                    your steps, Reprisal and thread
 *   spine step &lt;step&gt;        take a step (with your Crew near), as if it happened
 *   spine reset              forget your steps and Reprisal (your thread goes out)
 *   spine thread             raise your Crew's thread from where you stand
 *   spine reprisal &lt;n&gt;       set your Reprisal (9 or more: the Hive Mind answers on its next look)
 * </pre>
 */
public final class SpineCommands {
    private SpineCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("spine")
                .executes(SpineCommands::show)
                .then(Commands.literal("step")
                        .then(Commands.argument("step", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (Step s : Step.values()) b.suggest(s.id());
                                    return b.buildFuture();
                                })
                                .executes(c -> step(c, StringArgumentType.getString(c, "step")))))
                .then(Commands.literal("reset").executes(SpineCommands::reset))
                .then(Commands.literal("thread").executes(SpineCommands::thread))
                .then(Commands.literal("reprisal")
                        .then(Commands.argument("n", IntegerArgumentType.integer(0, 999))
                                .executes(c -> reprisal(c, IntegerArgumentType.getInteger(c, "n")))));
    }

    private static int show(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SpineThreads.Thread t = SpineThreads.following(p);
        String thread = t == null ? "none" : String.format(Locale.ROOT, "to %.0f %.0f %.0f (%s)", t.tx, t.ty, t.tz, t.pending() ? "waiting to root" : "Hive " + t.hive);
        int strain = SpineRules.crewStrain(new int[]{Spine.level(p)});
        c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Steps %s; Reprisal %d/%d; meets strain %d (band %d); thread %s.",
                Spine.steps(p), Spine.reprisal(p.server, p.getUUID()), SpineRules.REPRISAL_FULL, strain, SpineRules.band(strain), thread)), false);
        return 1;
    }

    private static int step(CommandContext<CommandSourceStack> c, String id) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Step s = Step.byId(id);
        if (s == null) {
            c.getSource().sendFailure(Component.literal("No step " + id));
            return 0;
        }
        List<ServerPlayer> fresh = Spine.reach(Spine.present(p, p.position()), s);
        c.getSource().sendSuccess(() -> Component.literal(s.id() + ": new for " + fresh.size()), false);
        SpineSync.dirty();
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Spine s = Spine.of(p.server);
        Spine.Book b = s.book(p.getUUID());
        b.steps.clear();
        b.reprisal = 0;
        s.threads.removeIf(t -> t.members.contains(p.getUUID()));
        s.setDirty();
        SpineSync.dirty();
        c.getSource().sendSuccess(() -> Component.literal("Spine reset."), false);
        return 1;
    }

    private static int thread(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SpineThreads.Thread old = SpineThreads.following(p);
        if (old != null) Spine.of(p.server).threads.remove(old);
        SpineThreads.raise(p.serverLevel(), Spine.present(p, p.position()), p.position().add(0, 1, 0));
        return 1;
    }

    private static int reprisal(CommandContext<CommandSourceStack> c, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Spine.setReprisal(p.server, p.getUUID(), n);
        c.getSource().sendSuccess(() -> Component.literal("Reprisal " + n), false);
        return 1;
    }
}
