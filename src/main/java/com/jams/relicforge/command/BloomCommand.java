package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.registry.ModEntities;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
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
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.Locale;

/**
 * Op only, for looking at the Bloomed: {@code /relicforge bloomed <strain> <stage> [overgrown|ashen]} makes one in
 * front of you; {@code /relicforge bloomed risen} raises a held-still risen copy of you; {@code /relicforge bloomed lineup [overgrown|ashen]} stands every strain at every stage in rows before
 * you, held still (no AI) so they can be walked round.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomCommand {
    private BloomCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        var biome = Commands.argument("biome", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(BloomKind.BIOMES, b));
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("bloomed")
                        .then(Commands.literal("risen").executes(BloomCommand::risen))
                        .then(Commands.literal("lineup")
                                .executes(c -> lineup(c, 0))
                                .then(biome.executes(c -> lineup(c, biomeOf(c)))))
                        .then(Commands.argument("strain", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(BloomStrain.values()).map(s -> s.name().toLowerCase(Locale.ROOT)), b))
                                .then(Commands.argument("stage", IntegerArgumentType.integer(1, 3))
                                        .executes(c -> one(c, 0))
                                        .then(Commands.argument("biome", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(BloomKind.BIOMES, b))
                                                .executes(c -> one(c, biomeOf(c))))))));
    }

    /** A risen copy of yourself where you stand, grown as this spot grows them. */
    private static int risen(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        var copy = com.jams.relicforge.bloom.RisenCopies.rise(p, p.blockPosition().relative(p.getDirection(), 3));
        if (copy == null) {
            c.getSource().sendFailure(Component.literal("No room for a risen copy here."));
            return 0;
        }
        copy.setNoAi(true);
        c.getSource().sendSuccess(() -> Component.literal("Raised a risen copy of you (" + copy.kind().key() + ", held still)."), false);
        return 1;
    }

    private static int biomeOf(CommandContext<CommandSourceStack> c) {
        return Arrays.asList(BloomKind.BIOMES).indexOf(StringArgumentType.getString(c, "biome")) == 1 ? 1 : 0;
    }

    private static int one(CommandContext<CommandSourceStack> c, int biome) throws CommandSyntaxException {
        BloomStrain strain;
        try {
            strain = BloomStrain.valueOf(StringArgumentType.getString(c, "strain").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("No such strain."));
            return 0;
        }
        ServerPlayer p = c.getSource().getPlayerOrException();
        Vec3 at = p.position().add(p.getLookAngle().multiply(3, 0, 3));
        BloomKind kind = new BloomKind(strain, IntegerArgumentType.getInteger(c, "stage"), biome);
        return make(p.serverLevel(), kind, at, p.getYRot() + 180, false) ? 1 : 0;
    }

    private static int lineup(CommandContext<CommandSourceStack> c, int biome) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Vec3 fwd = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
        int n = 0;
        BloomStrain[] all = BloomStrain.values();
        for (int s = 0; s < all.length; s++)
            for (int st = 1; st <= 3; st++) {
                Vec3 at = p.position().add(fwd.scale(4 + (st - 1) * 3)).add(side.scale((s - (all.length - 1) / 2.0) * 2.5));
                if (make(p.serverLevel(), new BloomKind(all[s], st, biome), at, p.getYRot() + 180, true)) n++;
            }
        int made = n;
        c.getSource().sendSuccess(() -> Component.literal("Stood " + made + " Bloomed in rows (Turned nearest)."), false);
        return n;
    }

    private static boolean make(ServerLevel level, BloomKind kind, Vec3 at, float yaw, boolean still) {
        BloomedFacsimile b = ModEntities.BLOOMED.get().create(level);
        if (b == null) return false;
        b.moveTo(at.x, at.y, at.z, yaw, 0);
        b.setYHeadRot(yaw);
        b.setYBodyRot(yaw);
        b.bloom(kind.stamp(level.getRandom().nextLong()));
        b.addTag(com.jams.relicforge.horde.HordeService.KEEP);   // W4 R9: a running horde leaves test bodies as they are
        if (still) {
            b.setNoAi(true);
            b.setPersistenceRequired();
        }
        return level.addFreshEntity(b);
    }
}
