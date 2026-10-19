package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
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
 * /relicforge archivist inside, for trying ring one out:
 * <pre>
 *   inside                       where ring one stands: doors, batteries, spawners, eyes, wells, the spoke, what it learned
 *   inside go [district 1-6]     into ring one, at a district's door (whatever the stage)
 *   inside go eye &lt;1-6&gt;          into ring one, at a district's great eye
 *   inside out                   home, as a put-back pad would set you down
 *   inside board                 an arm comes down right under you now (the Return fought inside)
 *   inside share &lt;0-100&gt;        your share of the Font, in percent
 *   inside open &lt;1-6&gt;            a district won: door open, batteries lit, spawners cleansed (not its eye)
 *   inside eye &lt;1-6&gt;             a district's great eye opened
 *   inside spoke                 every battery lit: the spoke opens and the Return moves on
 *   inside mark                  a Marker tags you
 *   inside reset                 ring one as it was before anyone went in
 * </pre>
 */
public final class InsideCommands {
    private InsideCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("inside")
                .executes(InsideCommands::describe)
                .then(Commands.literal("go")
                        .executes(c -> go(c, 0, false))
                        .then(Commands.literal("two").executes(c -> {
                            // ring two (its layout still to come): the sky from there
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            return Inside.send(p, Bands.TWO_OFFSET + 30.5, Bands.TWO_Z + 0.5, -90f) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
                        }))
                        .then(Commands.argument("district", IntegerArgumentType.integer(1, RingPlan.DISTRICTS))
                                .executes(c -> go(c, IntegerArgumentType.getInteger(c, "district") - 1, false)))
                        .then(Commands.literal("eye").then(Commands.argument("district", IntegerArgumentType.integer(1, RingPlan.DISTRICTS))
                                .executes(c -> go(c, IntegerArgumentType.getInteger(c, "district") - 1, true)))))
                .then(Commands.literal("out").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!Inside.in(p.level())) return fail(c, "You aren't inside the Archivist");
                    Inside.putBack(p);
                    return 1;
                }))
                .then(Commands.literal("board").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    return Boarding.boardNow(p) ? 1
                            : fail(c, "Only in the overworld while the Return is fought inside (/relicforge archivist return piece inside), on ground that can be taken");
                }))
                .then(Commands.literal("share").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100))
                        .executes(c -> {
                            Beyond.setShare(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "percent") / 100.0);
                            return describe(c);
                        })))
                .then(Commands.literal("open").then(Commands.argument("district", IntegerArgumentType.integer(1, RingPlan.DISTRICTS))
                        .executes(c -> {
                            win(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, false);
                            return describe(c);
                        })))
                .then(Commands.literal("eye").then(Commands.argument("district", IntegerArgumentType.integer(1, RingPlan.DISTRICTS))
                        .executes(c -> {
                            win(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, true);
                            return describe(c);
                        })))
                .then(Commands.literal("spoke").executes(c -> {
                    openSpoke(c.getSource().getServer());
                    return describe(c);
                }))
                .then(Commands.literal("fever").executes(c -> {
                    // the ring's clock on to just before the fever rises in your district
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    InsideState s = InsideState.of(p.server);
                    int d = RingPlan.district(RingPlan.wrap((int) Math.floor(p.getX())));
                    long t = s.time;
                    while (InsideRules.fever(t, d, false) != InsideRules.Fever.RISING) t++;
                    s.time = Math.max(s.time, t - 40);
                    s.setDirty();
                    return 1;
                }))
                .then(Commands.literal("bridge").then(Commands.argument("district", IntegerArgumentType.integer(1, RingPlan.DISTRICTS))
                        .executes(c -> {
                            // its battery before the rift lit
                            MinecraftServer server = c.getSource().getServer();
                            InsideState s = InsideState.of(server);
                            s.progress.battery[(IntegerArgumentType.getInteger(c, "district") - 1) * RingPlan.BATTERIES.length] = 1;
                            s.setDirty();
                            Inside.syncAll(server, true);
                            return describe(c);
                        })))
                .then(Commands.literal("mark").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Inside.mark(p, InsideRules.MARK);
                    return 1;
                }))
                .then(Commands.literal("reset").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    InsideState s = InsideState.of(server);
                    s.reset();
                    s.publish();
                    ServerLevel level = Inside.level(server);
                    if (level != null) for (int d = 0; d < RingPlan.DISTRICTS; d++) InsideWork.restampDistrict(level, d);
                    Inside.syncAll(server, true);
                    return describe(c);
                }));
    }

    static int go(CommandContext<CommandSourceStack> c, int d, boolean eye) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int r = eye ? RingPlan.wrap(RingPlan.heart(d) - RingPlan.SOCKET_R - 4) : RingPlan.wrap(RingPlan.start(d) + 12);
        // face along the ring, into the district
        return Inside.send(p, r + 0.5, 0.5, -90f) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
    }

    /** Test: district d won (its door open, batteries lit, spawners cleansed), or its great eye opened too. */
    static void win(MinecraftServer server, int d, boolean eye) {
        InsideState s = InsideState.of(server);
        RingProgress g = s.progress;
        g.open(d, s.time);
        for (int i = 0; i < RingPlan.BATTERIES.length; i++) g.battery[d * RingPlan.BATTERIES.length + i] = 1;
        for (int i = 0; i < RingPlan.SPAWNERS.length; i++) g.spawnerClean[d * RingPlan.SPAWNERS.length + i] = true;
        if (eye) g.eyeOpen[d] = true;
        s.setDirty();
        ServerLevel level = Inside.level(server);
        if (level != null) Inside.refresh(level, s);
        Inside.syncAll(server, true);
    }

    /** Every battery lit at once: the spoke opens on the ring's next tick (the Return's test command uses this too). */
    public static void openSpoke(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        java.util.Arrays.fill(s.progress.battery, 1);
        s.setDirty();
        if (Inside.insideCount(server) == 0) {
            // nobody inside to run its clock: open it now
            if (!s.progress.spokeOpen) {
                s.progress.spokeOpen = true;
                Inside.spokeOpened(server);
            }
        }
        Inside.syncAll(server, true);
    }

    /** How far ring one has come, 0..1: its batteries lit against what the spoke needs, and its great eyes. */
    public static float progress(MinecraftServer server) {
        RingProgress g = InsideState.of(server).progress;
        if (g.spokeOpen) return 1;
        int need = InsideRules.spokeNeeds(Inside.insideCount(server), g.battery.length);
        float lit = Math.min(1, g.lit() / (float) need), eyes = g.eyesOpen() / (float) RingPlan.DISTRICTS;
        return Math.min(0.99f, 0.7f * lit + 0.3f * eyes);
    }

    static int describe(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        InsideState s = InsideState.of(server);
        RingProgress g = s.progress;
        StringBuilder b = new StringBuilder("Ring one (clock ").append(s.time).append(", ").append(Inside.insideCount(server)).append(" inside)");
        for (int d = 0; d < RingPlan.DISTRICTS; d++) {
            b.append("\n  district ").append(d + 1).append(": door ").append(g.doorOpen[d] ? "open" : Math.round(g.doorPoured[d] / InsideRules.DOOR * 100) + "%");
            b.append(", batteries");
            for (int i = 0; i < RingPlan.BATTERIES.length; i++) b.append(' ').append(Math.round(g.battery(d, i) * 100)).append('%');
            b.append(", spawners");
            for (int i = 0; i < RingPlan.SPAWNERS.length; i++) b.append(g.spawnerClean(d, i) ? " gold" : " blighted");
            b.append(", eye ").append(g.eyeOpen[d] ? "open" : g.eyeReady(d) ? "ready" : "sealed");
            b.append(", wells");
            for (int i = 0; i < RingPlan.WELLS.length; i++) b.append(' ').append(Math.round(g.well(d, i) * 100)).append('%');
            b.append(s.padLit(d) ? ", pad lit" : "");
        }
        b.append("\n  lit ").append(g.lit()).append('/').append(InsideRules.spokeNeeds(Inside.insideCount(server), g.battery.length))
                .append(" for the spoke").append(g.spokeOpen ? " (open)" : "");
        String fav = g.favourite();
        if (fav != null) b.append("\n  its cells have learned ").append(fav).append(" (").append(Math.round(g.resist(fav) * 100)).append("% off)");
        b.append("\n  grafted ground: ").append(s.grafts.size()).append('/').append(RingPlan.graftSlots().size()).append(" slots");
        if (c.getSource().getEntity() instanceof ServerPlayer p) {
            b.append("\n  your share ").append(Math.round(Beyond.share(server, p.getUUID()) * 100)).append('%');
            if (Inside.in(p.level())) {
                int r = RingPlan.wrap((int) Math.floor(p.getX()));
                Feature f = RingPlan.at(r + 0.5, p.getZ(), 6);
                b.append(", district ").append(RingPlan.district(r) + 1).append(", ").append(RingPlan.local(r)).append(" in");
                if (f != null) b.append(", near ").append(f.kind().name().toLowerCase(java.util.Locale.ROOT)).append(' ').append(f.index() + 1);
            }
        }
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }

    static int fail(CommandContext<CommandSourceStack> c, String why) {
        c.getSource().sendFailure(Component.literal(why));
        return 0;
    }

    static Kind kind(String s) {
        return Kind.valueOf(s.toUpperCase(java.util.Locale.ROOT));
    }
}
