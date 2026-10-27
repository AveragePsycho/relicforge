package com.jams.relicforge.interstice;

import com.jams.relicforge.core.interstice.Room;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** {@code /relicforge interstice ...}: test commands for the Interstice's life (Nether/End expansion step 5). Admins only. */
public final class IntersticeCommands {
    private IntersticeCommands() {}

    /** A Splicer (or one of the Strands' mimics) on the nearest Strand. */
    public static int spawn(CommandContext<CommandSourceStack> c, boolean mimic) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!Splicers.summon(p, mimic)) {
            c.getSource().sendFailure(Component.literal("Needs a Strand 16-40 blocks along from you in the End, open over it"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(mimic ? "A mimic on a Strand" : "A Splicer on a Strand"), false);
        return 1;
    }

    /** Lost between rooms, as an accident would send you. */
    public static int lost(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!Lost.lose(p)) {
            c.getSource().sendFailure(Component.literal("No Strand to land on (is interstice.strands on?)"));
            return 0;
        }
        return 1;
    }

    /** A burst of traffic: a pulse along a Strand of every room, one in four dark. */
    public static int pulse(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (p.level().dimension() != Level.END) {
            c.getSource().sendFailure(Component.literal("Only in the End"));
            return 0;
        }
        for (Room r : Room.values()) Traffic.pulse(p.serverLevel(), r, p.getRandom().nextInt(4) == 0, p.getRandom().nextLong());
        c.getSource().sendSuccess(() -> Component.literal("A pulse on every room's Strand in sight"), false);
        return 1;
    }

    /** Sets the plating front (Strands out from the Annex's road), or says where it is and what it's chasing. */
    public static int plating(CommandContext<CommandSourceStack> c, Double to) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        IntersticeData d = IntersticeData.of(p.server);
        if (to != null) {
            d.front(to, p.server.getLevel(Level.END) != null ? p.server.getLevel(Level.END).getGameTime() : 0);
            if (p.level().dimension() == Level.END) for (ServerPlayer q : p.serverLevel().players()) IntersticePacket.sendTo(q);
        }
        int strain = BlightRoad.worldStrain(p.server);
        c.getSource().sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT,
                "Plating front %.2f Strands out (chasing %.2f at strain %d); %d segments built", d.front(),
                com.jams.relicforge.core.interstice.Plating.target(strain), strain, d.built().size())), false);
        return 1;
    }
}
