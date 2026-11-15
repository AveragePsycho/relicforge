package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneVerb;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@code /relicforge scene <verb> <look> [strength]} plays one world effect (plan 04) a few blocks in front of you;
 * {@code /relicforge scene gallery <look>} plays every verb in that look in a row across your view, one each 30 ticks,
 * each with its name in the action bar while it plays. For reviewing looks side by side; op only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SceneCommand {
    private SceneCommand() {}

    private static final int GALLERY_GAP = 30;

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("scene")
                        .then(Commands.literal("gallery").then(look().executes(SceneCommand::gallery)))
                        .then(Commands.argument("verb", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(SceneVerb.values()).map(SceneVerb::id), b))
                                .then(look().executes(c -> one(c, 0))
                                        .then(Commands.argument("strength", IntegerArgumentType.integer(0, 15))
                                                .executes(c -> one(c, IntegerArgumentType.getInteger(c, "strength"))))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> look() {
        return Commands.argument("look", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(SceneLook.values()).map(SceneLook::id), b));
    }

    private static SceneLook look(CommandContext<CommandSourceStack> c) {
        SceneLook l = SceneLook.byId(StringArgumentType.getString(c, "look"));
        if (l == null) c.getSource().sendFailure(Component.literal("No look " + StringArgumentType.getString(c, "look")));
        return l;
    }

    private static int one(CommandContext<CommandSourceStack> c, int strength) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SceneVerb v = SceneVerb.byId(StringArgumentType.getString(c, "verb"));
        SceneLook l = look(c);
        if (v == null) c.getSource().sendFailure(Component.literal("No verb " + StringArgumentType.getString(c, "verb")));
        if (v == null || l == null) return 0;
        Vec3 fwd = flat(p);
        play(p.serverLevel(), v, l, p.position().add(fwd.scale(4)).add(0, 1, 0), fwd, strength);
        return 1;
    }

    private static int gallery(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SceneLook l = look(c);
        if (l == null) return 0;
        Vec3 fwd = flat(p), right = new Vec3(-fwd.z, 0, fwd.x);
        SceneVerb[] all = SceneVerb.values();
        Vec3 mid = p.position().add(fwd.scale(7)).add(0, 1, 0);
        for (int i = 0; i < all.length; i++) {
            Vec3 at = mid.add(right.scale((i - (all.length - 1) / 2.0) * 2.5));
            PENDING.add(new Shot(p, all[i], l, at, fwd, 10 + i * GALLERY_GAP));
        }
        c.getSource().sendSuccess(() -> Component.literal("Gallery: " + all.length + " verbs in " + l.id() + ", left to right"), false);
        return 1;
    }

    private static Vec3 flat(ServerPlayer p) {
        Vec3 f = p.getLookAngle().multiply(1, 0, 1);
        return f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
    }

    /** One verb at a, sized for a look at it: jets and trails run 3 blocks off to the side, rings and swirls 2 wide. */
    private static void play(ServerLevel level, SceneVerb v, SceneLook l, Vec3 a, Vec3 fwd, int strength) {
        Vec3 b = switch (v) {
            case JET -> a.add(0, 2.5, 0).add(fwd.scale(-1));
            case TRAIL -> a.add(new Vec3(-fwd.z, 0, fwd.x).scale(2)).add(0, 1, 0);
            default -> a;
        };
        Vec3 from = v == SceneVerb.DRIP ? a.add(0, 2, 0) : v == SceneVerb.RING || v == SceneVerb.SEEP ? a.add(0, -1, 0) : a;
        SceneFx.play(level, v, l, from, b, 1.6f, strength);
    }

    private record Shot(ServerPlayer player, SceneVerb verb, SceneLook look, Vec3 at, Vec3 fwd, int delay) {}

    private static final List<Shot> PENDING = new ArrayList<>();

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        List<Shot> next = new ArrayList<>();
        for (Shot s : PENDING) {
            if (s.player.isRemoved()) continue;
            if (s.delay > 1) {
                next.add(new Shot(s.player, s.verb, s.look, s.at, s.fwd, s.delay - 1));
                continue;
            }
            play(s.player.serverLevel(), s.verb, s.look, s.at, s.fwd, 0);
            s.player.displayClientMessage(Component.literal(s.verb.id() + " / " + s.look.id()), true);
        }
        PENDING.clear();
        PENDING.addAll(next);
    }
}
