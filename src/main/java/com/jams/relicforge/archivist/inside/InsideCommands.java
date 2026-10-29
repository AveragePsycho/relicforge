package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan.Feature;
import com.jams.relicforge.core.archivist.inside.RingPlan.Kind;
import com.jams.relicforge.core.archivist.inside.RingProgress;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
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

    /** A season turn (season soft wipe, Q7 B): inside the Archivist as new, as "reset". */
    public static void seasonReset(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        s.reset();
        s.publish();
        ServerLevel level = Inside.level(server);
        if (level != null) {
            for (int d = 0; d < RingPlan.DISTRICTS; d++) InsideWork.restampDistrict(level, d);
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) InsideWork.restampDistrictTwo(level, d);
        }
        Inside.syncAll(server, true);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("inside")
                .executes(InsideCommands::describe)
                .then(Commands.literal("go")
                        .executes(c -> go(c, 0, false))
                        .then(Commands.literal("two").executes(c -> {
                            // ring two, the Stacks, in its first district's nave
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            return Inside.send(p, Bands.TWO_OFFSET + 30.5, Bands.TWO_Z + 0.5, -90f) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
                        }))
                        .then(Commands.literal("heart").executes(c -> {
                            // the Heart's chamber (a plain hall until H1-H8 are answered), near its wall
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            return Inside.send(p, Bands.HEART_X + 0.5, Bands.HEART_Z + Bands.HEART_R - 10.5, 180f) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
                        }))
                        .then(Commands.literal("three").executes(c -> {
                            // ring three, the Scriptorium, on its first district's first page
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            return Scriptorium.arrive(p, 0) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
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
                    openSpoke(c.getSource().getServer(), 1);
                    return describe(c);
                }))
                .then(Commands.literal("two")
                        .executes(InsideCommands::describe)
                        .then(Commands.literal("go").then(Commands.argument("district", IntegerArgumentType.integer(1, StacksPlan.DISTRICTS))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    return Stacks.arrive(p, IntegerArgumentType.getInteger(c, "district") - 1) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
                                })))
                        .then(Commands.literal("open").then(Commands.argument("district", IntegerArgumentType.integer(1, StacksPlan.DISTRICTS))
                                .executes(c -> {
                                    winTwo(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, false);
                                    return describe(c);
                                })))
                        .then(Commands.literal("eye").then(Commands.argument("district", IntegerArgumentType.integer(1, StacksPlan.DISTRICTS))
                                .executes(c -> {
                                    winTwo(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, true);
                                    return describe(c);
                                })))
                        .then(Commands.literal("index").then(Commands.argument("district", IntegerArgumentType.integer(1, StacksPlan.DISTRICTS))
                                .executes(c -> {
                                    MinecraftServer server = c.getSource().getServer();
                                    InsideState s = InsideState.of(server);
                                    s.stacks.indexLit[IntegerArgumentType.getInteger(c, "district") - 1] = true;
                                    s.setDirty();
                                    ServerLevel level = Inside.level(server);
                                    if (level != null) Stacks.refresh(level, s);
                                    return describe(c);
                                })))
                        // ring two's ground: the book lift, falling stacks, reshelving, catalogue locks, pulled shelves, reading rooms
                        .then(StacksGround.command())
                        .then(Commands.literal("page").executes(c -> {
                            // the rings' clock on to just before the Page-turn's warning
                            InsideState s = InsideState.of(c.getSource().getServer());
                            long in = InsideRules.pageIn(s.time);
                            if (in > InsideRules.PAGE_WARN + 40) s.time += in - InsideRules.PAGE_WARN - 40;
                            s.setDirty();
                            Inside.syncAll(c.getSource().getServer(), true);
                            return 1;
                        }))
                        .then(Commands.literal("lift").executes(c -> {
                            // ring one's spoke open, and its lift about to rise
                            MinecraftServer server = c.getSource().getServer();
                            InsideState s = InsideState.of(server);
                            openSpoke(server, 1);
                            if (s.spokeAt >= 0) s.spokeAt = s.time - InsideRules.SPOKE_EVERY + 100;
                            s.setDirty();
                            Inside.syncAll(server, true);
                            return 1;
                        }))
                        .then(Commands.literal("spoke").executes(c -> {
                            openSpoke(c.getSource().getServer(), 2);
                            return describe(c);
                        })))
                .then(Commands.literal("heart")
                        .then(Commands.literal("go").executes(c -> Chamber.arrive(c.getSource().getPlayerOrException()) ? 1
                                : fail(c, "The inside of the Archivist isn't loaded")))
                        .then(Commands.literal("lift").executes(c -> {
                            // ring three's lift into the chamber, on trial, about to rise (the piece isn't won)
                            InsideState s = InsideState.of(c.getSource().getServer());
                            Chamber.trial = true;
                            s.threeSpokeAt = s.time - InsideRules.SPOKE_EVERY + 100;
                            s.setDirty();
                            Inside.syncAll(c.getSource().getServer(), true);
                            return 1;
                        }))
                        .then(Commands.literal("begin").executes(c -> {
                            // the Heart's fight begun now, on trial, with whoever is in the chamber
                            MinecraftServer server = c.getSource().getServer();
                            ServerLevel level = Inside.level(server);
                            if (level == null) return fail(c, "The inside of the Archivist isn't loaded");
                            Chamber.trial = true;
                            HeartFight.begin(server, level, InsideState.of(server), HeartFight.players(server));
                            return 1;
                        }))
                        .then(Commands.literal("fill").executes(c -> {
                            // every ledge battery full (in the Root each fires its lance at the cage)
                            InsideState s = InsideState.of(c.getSource().getServer());
                            java.util.Arrays.fill(s.heart.ledge, 1.0);
                            s.setDirty();
                            ServerLevel level = Inside.level(c.getSource().getServer());
                            if (level != null) HeartFight.refresh(level, s);
                            return 1;
                        }))
                        .then(Commands.literal("fall").executes(c -> {
                            // straight to the Fallen
                            MinecraftServer server = c.getSource().getServer();
                            ServerLevel level = Inside.level(server);
                            InsideState s = InsideState.of(server);
                            if (level == null || s.heart.form != com.jams.relicforge.core.archivist.inside.HeartProgress.ROOT) return fail(c, "The Heart isn't caged");
                            var h = HeartFight.heart(level);
                            if (h == null) return fail(c, "The Heart isn't here");
                            HeartFight.fall(server, level, s, h);
                            return 1;
                        }))
                        .then(Commands.literal("recall").executes(c -> {
                            // the Fallen down to a quarter: the Recall goes off
                            MinecraftServer server = c.getSource().getServer();
                            ServerLevel level = Inside.level(server);
                            InsideState s = InsideState.of(server);
                            if (level == null || s.heart.form != com.jams.relicforge.core.archivist.inside.HeartProgress.FALLEN) return fail(c, "The Heart hasn't fallen");
                            var h = HeartFight.heart(level);
                            if (h == null) return fail(c, "The Heart isn't here");
                            h.setHealth(h.getMaxHealth() * com.jams.relicforge.core.archivist.inside.HeartProgress.RECALL_AT * 0.99f);
                            return 1;
                        }))
                        // the room at work (Region 7): the pupil opened, every ram thrust, a few plates up and down, all put back
                        .then(Commands.literal("pupil").executes(c -> {
                            InsideState.of(c.getSource().getServer()).heart.arena.openPupil(com.jams.relicforge.core.archivist.inside.heart.HeartMoves.PUPIL_STAY);
                            return 1;
                        }))
                        .then(Commands.literal("ram").executes(c -> {
                            var a = InsideState.of(c.getSource().getServer()).heart.arena;
                            for (int i = 0; i < com.jams.relicforge.core.archivist.inside.HeartArena.RAMS; i++) a.thrust(i);
                            return 1;
                        }))
                        .then(Commands.literal("plates").executes(c -> {
                            var a = InsideState.of(c.getSource().getServer()).heart.arena;
                            var r = c.getSource().getLevel().random;
                            for (int p = 0; p < com.jams.relicforge.core.archivist.inside.HeartArena.PLATES; p++) {
                                if (r.nextInt(4) != 0) continue;
                                a.move(p, r.nextInt(3) == 0 ? com.jams.relicforge.core.archivist.inside.HeartArena.SINK : com.jams.relicforge.core.archivist.inside.HeartArena.RISE,
                                        com.jams.relicforge.core.archivist.inside.HeartArena.TELL, com.jams.relicforge.core.archivist.inside.HeartArena.GRIND, 400);
                            }
                            return 1;
                        }))
                        .then(Commands.literal("settle").executes(c -> {
                            InsideState.of(c.getSource().getServer()).heart.arena.settle();
                            return 1;
                        })))
                .then(Commands.literal("three")
                        .executes(InsideCommands::describe)
                        .then(Commands.literal("go").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    return Scriptorium.arrive(p, IntegerArgumentType.getInteger(c, "district") - 1) ? 1 : fail(c, "The inside of the Archivist isn't loaded");
                                })))
                        .then(Commands.literal("open").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .executes(c -> {
                                    winThree(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, false);
                                    return describe(c);
                                })))
                        .then(Commands.literal("eye").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .executes(c -> {
                                    winThree(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "district") - 1, true);
                                    return describe(c);
                                })))
                        .then(Commands.literal("seal").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .executes(c -> {
                                    MinecraftServer server = c.getSource().getServer();
                                    InsideState s = InsideState.of(server);
                                    s.three.indexLit[IntegerArgumentType.getInteger(c, "district") - 1] = true;
                                    s.setDirty();
                                    ServerLevel level = Inside.level(server);
                                    if (level != null) Scriptorium.refresh(level, s);
                                    return describe(c);
                                })))
                        // ---- ring three's seeded ground (G3A) ----
                        .then(Commands.literal("page").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1, 8)).executes(c -> {
                                    // onto the n-th page of the district's chain (the landing is 0), at its middle row
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    int d = IntegerArgumentType.getInteger(c, "district") - 1;
                                    int[] at = ScriptoriumGround.pageStand(d, IntegerArgumentType.getInteger(c, "page"));
                                    if (at == null) return fail(c, "No such page");
                                    return Inside.send(p, ScriptoriumPlan.start(d) + at[0] + 0.5, Bands.THREE_Z + at[1] + 0.5, -90f) ? 1
                                            : fail(c, "The inside of the Archivist isn't loaded");
                                }))))
                        .then(Commands.literal("gates").then(Commands.argument("district", IntegerArgumentType.integer(1, ScriptoriumPlan.DISTRICTS))
                                .executes(c -> {
                                    // every seal gate of the district poured open
                                    MinecraftServer server = c.getSource().getServer();
                                    InsideState s = InsideState.of(server);
                                    int d = IntegerArgumentType.getInteger(c, "district") - 1;
                                    for (int i = 0; i < ScriptoriumPlan.GATES; i++) s.three.pourGate(d, i, ScriptoriumPlan.GATE);
                                    s.setDirty();
                                    s.publish();
                                    ServerLevel level = Inside.level(server);
                                    if (level != null) ScriptoriumGround.redrawGates(level, d);
                                    return describe(c);
                                })))
                        .then(Commands.literal("ground").executes(c -> {
                            c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(
                                    ScriptoriumGround.describe(InsideState.of(c.getSource().getServer()))), false);
                            return 1;
                        }))
                        .then(Commands.literal("gaze").executes(c -> {
                            // the rings' clock on to just before the Gaze's warning
                            InsideState s = InsideState.of(c.getSource().getServer());
                            long in = InsideRules.gazeIn(s.time);
                            if (in > InsideRules.GAZE_WARN + 40) s.time += in - InsideRules.GAZE_WARN - 40;
                            s.setDirty();
                            Inside.syncAll(c.getSource().getServer(), true);
                            return 1;
                        }))
                        .then(Commands.literal("lift").executes(c -> {
                            // ring two's spoke open, and its lift about to rise
                            MinecraftServer server = c.getSource().getServer();
                            InsideState s = InsideState.of(server);
                            openSpoke(server, 2);
                            if (s.twoSpokeAt >= 0) s.twoSpokeAt = s.time - InsideRules.SPOKE_EVERY + 100;
                            s.setDirty();
                            Inside.syncAll(server, true);
                            return 1;
                        }))
                        .then(Commands.literal("spoke").executes(c -> {
                            openSpoke(c.getSource().getServer(), 3);
                            return describe(c);
                        })))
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
                            // its battery before the rift lit (after it, where there's none before; its door, where neither)
                            MinecraftServer server = c.getSource().getServer();
                            InsideState s = InsideState.of(server);
                            int d = IntegerArgumentType.getInteger(c, "district") - 1;
                            int[] b = FleshPlan.bridgeBatteries(d);
                            if (FleshPlan.of(d).rift == null) return fail(c, "District " + (d + 1) + " rolled no rift in this world");
                            if (b[0] >= 0) s.progress.battery[d * RingPlan.BATTERY_COUNT + b[0]] = 1;
                            else if (b[1] >= 0) s.progress.battery[d * RingPlan.BATTERY_COUNT + b[1]] = 1;
                            else s.progress.open(d, s.time);
                            s.setDirty();
                            Inside.syncAll(server, true);
                            return describe(c);
                        })))
                // ring one's obstacles (FleshPlan): crust walls burnt through in your district, every cyst grown back
                .then(Commands.literal("crust").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    ServerLevel level = Inside.level(p.server);
                    if (level == null) return fail(c, "The inside of the Archivist isn't loaded");
                    Flesh.burnAll(level, InsideState.of(p.server), RingPlan.district(RingPlan.wrap((int) Math.floor(p.getX()))));
                    return describe(c);
                }))
                .then(Commands.literal("cysts").executes(c -> {
                    MinecraftServer server = c.getSource().getServer();
                    ServerLevel level = Inside.level(server);
                    if (level == null) return fail(c, "The inside of the Archivist isn't loaded");
                    Flesh.regrowAll(level, InsideState.of(server));
                    return describe(c);
                }))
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
                    if (level != null) {
                        for (int d = 0; d < RingPlan.DISTRICTS; d++) InsideWork.restampDistrict(level, d);
                        for (int d = 0; d < StacksPlan.DISTRICTS; d++) InsideWork.restampDistrictTwo(level, d);
                    }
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
        for (int i = 0; i < RingPlan.BATTERY_COUNT; i++) g.battery[d * RingPlan.BATTERY_COUNT + i] = 1;
        for (int i = 0; i < RingPlan.SPAWNER_COUNT; i++) g.spawnerClean[d * RingPlan.SPAWNER_COUNT + i] = true;
        if (eye) g.eyeOpen[d] = true;
        s.setDirty();
        ServerLevel level = Inside.level(server);
        if (level != null) Inside.refresh(level, s);
        Inside.syncAll(server, true);
    }

    /** Test: ring two's district d won, or its great eye opened too. */
    static void winTwo(MinecraftServer server, int d, boolean eye) {
        InsideState s = InsideState.of(server);
        RingProgress g = s.stacks;
        g.open(d, s.time);
        for (int i = 0; i < g.BATTERIES; i++) g.battery[d * g.BATTERIES + i] = 1;
        for (int i = 0; i < g.SPAWNERS; i++) g.spawnerClean[d * g.SPAWNERS + i] = true;
        g.indexLit[d] = true;
        if (eye) g.eyeOpen[d] = true;
        s.setDirty();
        ServerLevel level = Inside.level(server);
        if (level != null) Stacks.refresh(level, s);
        Inside.syncAll(server, true);
    }

    /** Test: ring three's district d won (its seal poured too), or its great eye opened too. */
    static void winThree(MinecraftServer server, int d, boolean eye) {
        InsideState s = InsideState.of(server);
        RingProgress g = s.three;
        g.open(d, s.time);
        for (int i = 0; i < g.BATTERIES; i++) g.battery[d * g.BATTERIES + i] = 1;
        for (int i = 0; i < g.SPAWNERS; i++) g.spawnerClean[d * g.SPAWNERS + i] = true;
        g.indexLit[d] = true;
        if (eye) g.eyeOpen[d] = true;
        s.setDirty();
        ServerLevel level = Inside.level(server);
        if (level != null) Scriptorium.refresh(level, s);
        Inside.syncAll(server, true);
    }

    /** Every battery on ring {@code ring} lit at once (and on ring three every great eye open): its spoke opens on the rings' next tick. */
    public static void openSpoke(MinecraftServer server, int ring) {
        InsideState s = InsideState.of(server);
        RingProgress g = s.ring(ring);
        java.util.Arrays.fill(g.battery, 1);
        if (g.eyesToo) java.util.Arrays.fill(g.eyeOpen, true);
        s.setDirty();
        if (Inside.insideCount(server) == 0 && !g.spokeOpen) {
            // nobody inside to run its clock: open it now
            g.spokeOpen = true;
            if (ring == 3) Inside.ringThreeWon(server);
            else if (ring == 2) Inside.ringTwoSpoke(server);
            else Inside.spokeOpened(server);
        }
        Inside.syncAll(server, true);
    }

    /** The Return's test win: every ring's spoke open (ring three's wins the piece). */
    public static void winPiece(MinecraftServer server) {
        openSpoke(server, 1);
        openSpoke(server, 2);
        openSpoke(server, 3);
    }

    /** How far ring one has come, 0..1: its batteries lit against what the spoke needs, and its great eyes. */
    public static float progress(MinecraftServer server) {
        InsideState s = InsideState.of(server);
        if (s.three.spokeOpen) return 1;
        // a third a ring
        return Math.min(0.99f, (ring(server, s.progress, 1) + ring(server, s.stacks, 2) + ring(server, s.three, 3)) / 3f);
    }

    private static float ring(MinecraftServer server, RingProgress g, int ring) {
        if (g.spokeOpen) return 1;
        int need = InsideRules.spokeNeeds(Inside.onRing(server, ring).size(), g.battery.length);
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
            for (int i = 0; i < RingPlan.BATTERY_COUNT; i++) b.append(' ').append(Math.round(g.battery(d, i) * 100)).append('%');
            b.append(", spawners");
            for (int i = 0; i < RingPlan.SPAWNER_COUNT; i++) b.append(g.spawnerClean(d, i) ? " gold" : " blighted");
            b.append(", eye ").append(g.eyeOpen[d] ? "open" : g.eyeReady(d) ? "ready" : "sealed");
            b.append(", wells");
            for (int i = 0; i < RingPlan.WELL_COUNT; i++) b.append(' ').append(Math.round(g.well(d, i) * 100)).append('%');
            b.append(s.padLit(d) ? ", pad lit" : "");
            FleshPlan.District m = FleshPlan.of(d);
            if (!m.walls.isEmpty()) {
                b.append(", crust");
                for (int w = 0; w < m.walls.size(); w++) b.append(' ').append(Math.round(s.flesh.burning(d, w) * 100)).append('%');
            }
            if (m.rift != null) b.append(", bridge ").append(g.bridge(d) ? "up" : "down");
        }
        b.append("\n  lit ").append(g.lit()).append('/').append(InsideRules.spokeNeeds(Inside.insideCount(server), g.battery.length))
                .append(" for the spoke").append(g.spokeOpen ? " (open)" : "");
        RingProgress t = s.stacks;
        b.append("\nRing two, the Stacks (").append(Inside.onRing(server, 2).size()).append(" on it)");
        if (s.spokeAt >= 0) b.append(", ring one's lift rises in ").append(Stacks.liftIn(s) / 20).append(" s");
        for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
            b.append("\n  district ").append(d + 1).append(": door ").append(t.doorOpen[d] ? "open" : Math.round(t.doorPoured[d] / InsideRules.DOOR * 100) + "%");
            b.append(", lamps");
            for (int i = 0; i < t.BATTERIES; i++) b.append(' ').append(Math.round(t.battery(d, i) * 100)).append('%');
            b.append(", desks");
            for (int i = 0; i < t.SPAWNERS; i++) b.append(t.spawnerClean(d, i) ? " gold" : " blighted");
            b.append(", index ").append(t.indexLit[d] ? "lit" : "dark");
            b.append(", eye ").append(t.eyeOpen[d] ? "open" : t.eyeReady(d) ? "ready" : "sealed");
        }
        b.append("\n  lit ").append(t.lit()).append('/').append(InsideRules.spokeNeeds(Inside.onRing(server, 2).size(), t.battery.length))
                .append(" for its spoke").append(t.spokeOpen ? " (open)" : "").append(", the Page turns in ").append(InsideRules.pageIn(s.time) / 20).append(" s");
        RingProgress w = s.three;
        b.append("\nRing three, the Scriptorium (").append(Inside.onRing(server, 3).size()).append(" on it)");
        if (s.twoSpokeAt >= 0) b.append(", ring two's lift rises in ").append(Scriptorium.liftIn(s) / 20).append(" s");
        for (int d = 0; d < ScriptoriumPlan.DISTRICTS; d++) {
            b.append("\n  district ").append(d + 1).append(": folio ").append(w.doorOpen[d] ? "open" : Math.round(w.doorPoured[d] / InsideRules.DOOR * 100) + "%");
            b.append(", inkwells");
            for (int i = 0; i < w.BATTERIES; i++) b.append(' ').append(Math.round(w.battery(d, i) * 100)).append('%');
            b.append(", racks");
            for (int i = 0; i < w.SPAWNERS; i++) b.append(w.spawnerClean(d, i) ? " gold" : " blighted");
            b.append(", seal ").append(w.indexLit[d] ? "poured" : "dry");
            b.append(", eye ").append(w.eyeOpen[d] ? "open" : w.eyeReady(d) ? "ready" : "sealed");
        }
        b.append("\n  ").append(Scriptorium.line(s, Inside.onRing(server, 3).size())).append(" for its spoke").append(w.spokeOpen ? " (open)" : "")
                .append(", the Gaze opens in ").append(InsideRules.gazeIn(s.time) / 20).append(" s");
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
                if (Bands.ring(p.getZ()) == 1) b.append("\n  here: ").append(Flesh.describe(p));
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
