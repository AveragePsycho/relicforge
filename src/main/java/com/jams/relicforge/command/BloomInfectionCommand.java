package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomPlayers;
import com.jams.relicforge.bloom.BloomTurning;
import com.jams.relicforge.core.infected.BloomInfection;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /relicforge bloom ...} (Bloom infection), for admins and testing. Players never see the value; this does.
 * <pre>
 *   bloom              your Bloom value, level and any antifungal still working
 *   bloom set &lt;value&gt;  set it (0 to 100: Exposed above 0, Taking from 35, Rooting from 70)
 *   bloom turn         the nearest creature within 8 blocks starts turning, city or not
 * </pre>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomInfectionCommand {
    private BloomInfectionCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("bloom").executes(BloomInfectionCommand::status)
                        .then(Commands.literal("set").then(Commands.argument("value", FloatArgumentType.floatArg(0, BloomInfection.MAX)).executes(BloomInfectionCommand::set)))
                        .then(Commands.literal("turn").executes(BloomInfectionCommand::turn))));
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        BloomInfection b = BloomPlayers.of(p);
        long left = b.antifungalUntil - p.level().getGameTime();
        String line = String.format("The Bloom: %.1f (%s)%s", b.value, b.level().name().toLowerCase(java.util.Locale.ROOT),
                left > 0 ? ", antifungal " + left / 20 + " s" : "");
        c.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        BloomPlayers.set(p, FloatArgumentType.getFloat(c, "value"));
        return status(c);
    }

    private static int turn(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        Mob m = level.getNearestEntity(level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(8), BloomTurning::takeable),
                net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().ignoreLineOfSight(), p, p.getX(), p.getY(), p.getZ());
        if (m == null) {
            c.getSource().sendFailure(Component.literal("No creature the Bloom can take within 8 blocks"));
            return 0;
        }
        BloomTurning.force(level, m);
        c.getSource().sendSuccess(() -> Component.literal("Turning " + m.getName().getString()), false);
        return 1;
    }
}
