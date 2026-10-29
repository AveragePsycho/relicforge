package com.jams.relicforge.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.BeyondPlan;
import com.jams.relicforge.dimension.DimensionTravel;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * /relicforge archivist beyond (Act 2), for trying the dark between out:
 * <pre>
 *   beyond                    whether the cracks lead out, every anchor's knots, your share of the Font
 *   beyond go                 out onto the gallery, at your place round the wall (whatever the stage)
 *   beyond go anchor &lt;0-8&gt;    out onto anchor n's mooring thread, near the anchor
 *   beyond go font            out to the Font's rim
 *   beyond back               back inside the wall, as a fall would put you
 *   beyond cut &lt;0-8&gt;|all      cut an anchor (or every one) as if its knots were broken
 *   beyond mend &lt;0-8&gt;|all     tie an anchor (or every one) back whole
 *   beyond share &lt;0-100&gt;      set your share of the Font, in percent
 *   beyond reset              every anchor whole, every online player's share gone
 *   beyond spikes             a volley of the Archivist's spikes comes down at you now
 *   beyond eye                an eye of the Witness drifts out to find you
 * </pre>
 */
public final class BeyondCommands {
    private BeyondCommands() {}

    /** A season turn (season soft wipe, Q7 B): the dark beyond the wall as new, as "reset". */
    public static void seasonReset(MinecraftServer server) {
        for (int i = 0; i < BeyondMap.ANCHORS; i++) Beyond.setCut(server, i, false);
        BeyondState.of(server).reset();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Beyond.setShare(p, 0);
        Beyond.syncAll(server);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("beyond")
                .executes(BeyondCommands::describe)
                .then(Commands.literal("go")
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            Vec3 from = DimensionTravel.ours(p.level().dimension())
                                    ? DimensionTravel.returnPoint(p).map(DimensionTravel.Point::pos).orElse(p.position()) : p.position();
                            if (Beyond.inside(p.level())) from = p.position();
                            if (from.x == 0 && from.z == 0) from = new Vec3(1, 0, 0);
                            return Beyond.send(p, from.x, from.z) ? 1 : fail(c, "The dark between isn't loaded");
                        })
                        .then(Commands.literal("anchor").then(Commands.argument("n", IntegerArgumentType.integer(0, BeyondMap.ANCHORS - 1))
                                .executes(c -> goAnchor(c, IntegerArgumentType.getInteger(c, "n")))))
                        .then(Commands.literal("font").executes(BeyondCommands::goFont)))
                .then(Commands.literal("back").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!Beyond.inside(p.level())) return fail(c, "You aren't out in the dark between");
                    Beyond.backToWall(p);
                    return 1;
                }))
                .then(Commands.literal("cut")
                        .then(Commands.argument("n", IntegerArgumentType.integer(0, BeyondMap.ANCHORS - 1))
                                .executes(c -> cut(c, IntegerArgumentType.getInteger(c, "n"), true)))
                        .then(Commands.literal("all").executes(c -> cut(c, -1, true))))
                .then(Commands.literal("mend")
                        .then(Commands.argument("n", IntegerArgumentType.integer(0, BeyondMap.ANCHORS - 1))
                                .executes(c -> cut(c, IntegerArgumentType.getInteger(c, "n"), false)))
                        .then(Commands.literal("all").executes(c -> cut(c, -1, false))))
                .then(Commands.literal("share").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100))
                        .executes(c -> {
                            Beyond.setShare(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "percent") / 100.0);
                            return describe(c);
                        })))
                .then(Commands.literal("spikes").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!Beyond.inside(p.level())) return fail(c, "You aren't out in the dark between");
                    return Beyond.volley(p) ? 1 : fail(c, "No spikes came");
                }))
                .then(Commands.literal("eye").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!Beyond.inside(p.level())) return fail(c, "You aren't out in the dark between");
                    return Beyond.eye(p) ? 1 : fail(c, "No eye came");
                }))
                .then(Commands.literal("reset").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    for (int i = 0; i < BeyondMap.ANCHORS; i++) Beyond.setCut(server, i, false);
                    BeyondState.of(server).reset();
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) Beyond.setShare(p, 0);
                    Beyond.syncAll(server);
                    return describe(c);
                }));
    }

    private static int goAnchor(CommandContext<CommandSourceStack> c, int anchor) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        // onto the mooring thread, a little short of the anchor
        BeyondMap.Thread moor = BeyondMap.threads().stream().filter(t -> t.kind() == BeyondMap.Kind.MOOR && t.anchor() == anchor).findFirst().orElseThrow();
        double[] at = moor.at(0.85);
        return goTo(c, p, at[0] + 0.5, Math.floor(at[1]) + 1, at[2] + 0.5);
    }

    private static int goFont(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int[] f = BeyondMap.font();
        return goTo(c, p, f[0] - BeyondMap.FONT_WELL - 3 + 0.5, f[1] + 1, f[2] + 0.5);
    }

    private static int goTo(CommandContext<CommandSourceStack> c, ServerPlayer p, double x, double y, double z) {
        if (!DimensionTravel.send(p, Beyond.LEVEL, new Vec3(x, y, z), p.getYRot())) return fail(c, "The dark between isn't loaded");
        Beyond.sync(p);
        return 1;
    }

    private static int cut(CommandContext<CommandSourceStack> c, int anchor, boolean cut) {
        MinecraftServer server = c.getSource().getServer();
        for (int i = 0; i < BeyondMap.ANCHORS; i++) if (anchor < 0 || anchor == i) Beyond.setCut(server, i, cut);
        return describe(c);
    }

    private static int fail(CommandContext<CommandSourceStack> c, String why) {
        c.getSource().sendFailure(Component.literal(why));
        return 0;
    }

    private static int describe(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        BeyondState s = BeyondState.of(server);
        StringBuilder b = new StringBuilder("The dark between: cracks ").append(Beyond.open(server) ? "lead out" : "closed (the fight isn't on)");
        b.append("\n  anchors cut: ").append(s.cutCount()).append('/').append(BeyondMap.ANCHORS);
        for (int i = 0; i < BeyondMap.ANCHORS; i++) {
            int[] a = BeyondMap.anchor(i);
            int arm = BeyondMap.arm(i);
            b.append("\n  ").append(i).append(arm < 0 ? " (Heart)" : " (arm " + arm + ")").append(" at ")
                    .append(a[0]).append(' ').append(a[1]).append(' ').append(a[2]).append(": ")
                    .append(s.cut(i) ? "cut" : s.knotsLeft(i) + "/" + BeyondMap.KNOTS + " knots");
        }
        int[] f = BeyondMap.font();
        b.append("\n  the Font at ").append(f[0]).append(' ').append(f[1]).append(' ').append(f[2]);
        if (c.getSource().getEntity() instanceof ServerPlayer p) {
            b.append("\n  your share: ").append(Math.round(Beyond.share(server, p.getUUID()) * 100)).append("% of ")
                    .append(Math.round(Beyond.shareCap(server) * 100)).append("% you can hold");
        }
        b.append("\n  islands: ").append(BeyondMap.islands().size()).append(", thread blocks: ")
                .append(BeyondMap.threads().stream().mapToInt(t -> BeyondPlan.voxels(t).size()).sum());
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
