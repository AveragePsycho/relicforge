package com.jams.relicforge.archivist.setpieces;

import com.jams.relicforge.archivist.ArchivistState;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.Stage;
import com.jams.relicforge.core.archivist.setpieces.ReturnRules;
import com.jams.relicforge.core.archivist.setpieces.SetPiece;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;

/**
 * /relicforge archivist return (Act 3), for trying the set pieces out. Best in survival: the parts only take damage
 * the way players deal it.
 * <pre>
 *   return                  where the Return stands: the set piece, its progress, the arms, who took part, the Recall
 *   return start            straight to the Return (the finale's stage set to return)
 *   return piece &lt;piece&gt;    jump to a set piece (reach, rim, falling_sky, wheels, heart)
 *   return win              win the set piece on now (the Reach frees the arm on; the Falling Sky strikes every limb)
 *   return ascend           a full share of the Font, and Ascend
 *   return cut              cut every anchor beyond the wall (the arms can be freed)
 *   return recall           what the Recall would be worth now
 * </pre>
 */
public final class SetPieceCommands {
    private SetPieceCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("return")
                .executes(SetPieceCommands::describe)
                .then(Commands.literal("start").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    if (ArchivistState.of(server).stage().ordinal() < Stage.OPENING.ordinal()) ArchivistState.stage(server, Stage.OPENING);
                    ArchivistState.stage(server, Stage.RETURN);
                    return describe(c);
                }))
                .then(Commands.literal("piece")
                        .then(Commands.argument("piece", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(SetPiece.values()).map(SetPiece::id), b))
                                .executes(c -> {
                                    SetPiece p = SetPiece.byId(StringArgumentType.getString(c, "piece"));
                                    if (p == null) {
                                        c.getSource().sendFailure(Component.literal("No such set piece"));
                                        return 0;
                                    }
                                    jump(c.getSource().getServer(), p);
                                    return describe(c);
                                })))
                .then(Commands.literal("win").executes(c -> {
                    win(c.getSource().getServer());
                    return describe(c);
                }))
                .then(Commands.literal("ascend").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Beyond.setShare(p, 1.0);
                    if (!Ascension.ascended(p)) Ascension.toggle(p);
                    return 1;
                }))
                .then(Commands.literal("cut").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    for (int i = 0; i < ArchivistState.ANCHORS; i++) Beyond.setCut(server, i, true);
                    return describe(c);
                }))
                .then(Commands.literal("recall").executes(c -> {
                    long f = Heart.findings(c.getSource().getServer().overworld());
                    c.getSource().sendSuccess(() -> Component.literal("Findings on this server: " + f + ", the Recall's strength: "
                            + ReturnRules.recallStrength(f) + "/10 (leaves " + Math.round(ReturnRules.afterRecall(ReturnRules.recallStrength(f)) * 100)
                            + "% of the Heart)"), false);
                    return 1;
                }));
    }

    static void jump(MinecraftServer server, SetPiece piece) {
        if (ArchivistState.of(server).stage() != Stage.RETURN) {
            if (ArchivistState.of(server).stage().ordinal() < Stage.OPENING.ordinal()) ArchivistState.stage(server, Stage.OPENING);
            ArchivistState.stage(server, Stage.RETURN);
        }
        ServerLevel level = server.overworld();
        ReturnData d = ReturnData.of(server);
        if (!d.begun) SetPieces.begin(level, d);
        Reach.unbuild(level, d);
        SetPieces.clear(level, -1);
        d.arm = -1;
        // the arms freed in the pieces before it count as freed
        int want = piece.ordinal() > SetPiece.FALLING_SKY.ordinal() ? 0b1111 : piece.ordinal() > SetPiece.REACH.ordinal() ? 0b11 : 0;
        for (int a = 0; a < 4; a++) {
            if ((want & (1 << a)) != 0 && !d.freed(a)) {
                d.freedMask |= 1 << a;
                ArchivistState.freeArm(server);
            }
        }
        if (piece == SetPiece.HEART && d.ringY == 0) d.ringY = Wheels.baseY(level);
        d.setDirty();
        SetPieces.start(level, d, piece);
    }

    static void win(MinecraftServer server) {
        if (ArchivistState.of(server).stage() != Stage.RETURN) return;
        ServerLevel level = server.overworld();
        ReturnData d = ReturnData.of(server);
        ArchivistState s = ArchivistState.of(server);
        switch (d.piece) {
            case REACH -> Reach.winArm(level, d);
            case RIM -> d.meter = 1;
            case FALLING_SKY -> FallingSky.strikeAll(level, d);
            case WHEELS -> Wheels.openRing(level, d);
            case HEART -> {
                ArchivistPart h = SetPieces.part(level, ArchivistPart.HEART, 0);
                if (h != null) h.hurt(level.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
                else SetPieces.won(level, d, s.tearX(), s.tearZ());
            }
        }
        d.setDirty();
    }

    private static int describe(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        ArchivistState s = ArchivistState.of(server);
        ReturnData d = ReturnData.of(server);
        StringBuilder b = new StringBuilder("The Return: ");
        if (s.stage() != Stage.RETURN) b.append("not on (stage ").append(s.stage().id()).append(')');
        else b.append(d.piece.id()).append(", ").append(Math.round(SetPieces.progress(server.overworld(), d) * 100)).append('%');
        b.append("\n  arms: ").append(s.armsBlighted()).append(" blighted, ").append(s.armsFreed()).append(" freed; Act 3 freed mask ")
                .append(Integer.toBinaryString(d.freedMask));
        b.append("\n  anchors cut: ").append(s.anchorsCutCount()).append('/').append(ArchivistState.ANCHORS);
        for (int a = 0; a < 4; a++) b.append(a == 0 ? "\n  arm loose (threads cut): " : ", ").append(Beyond.armLoose(server, a) ? "yes" : "no");
        if (d.piece == SetPiece.REACH && d.arm >= 0) b.append("\n  arm ").append(d.arm).append(" at ").append(d.wristX).append(' ').append(d.wristZ)
                .append(", seams broken ").append(Integer.bitCount(d.seamsBroken & 7)).append(d.pinned ? " (pinned, waiting on its anchors)" : "");
        if (d.piece == SetPiece.RIM) b.append("\n  holds at ").append(d.pillarX[0]).append(' ').append(d.pillarZ[0]).append(" and ")
                .append(d.pillarX[1]).append(' ').append(d.pillarZ[1]);
        if (d.recalled) b.append("\n  the Recall went off at strength ").append(d.recallStrength);
        b.append("\n  took part: ").append(d.took.size());
        c.getSource().sendSuccess(() -> Component.literal(b.toString()), false);
        return 1;
    }
}
