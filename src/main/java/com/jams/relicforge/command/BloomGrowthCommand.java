package com.jams.relicforge.command;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.dress.BloomBlocks;
import com.jams.relicforge.bloom.dress.BloomDressing;
import com.jams.relicforge.bloom.dress.DistrictAlert;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Op only, for looking at the Bloom's growth (outbreak thread G): {@code /relicforge bloomgrowth dress [chunks]} grows the
 * chunks round you now, as a city would (players or no); {@code clear [chunks]} takes all growth out of them;
 * {@code alert} says how alerted your district is.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomGrowthCommand {
    private BloomGrowthCommand() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("relicforge").requires(s -> s.hasPermission(2))
                .then(Commands.literal("bloomgrowth")
                        .then(Commands.literal("dress").executes(c -> dress(c, 0))
                                .then(Commands.argument("chunks", IntegerArgumentType.integer(0, 4)).executes(c -> dress(c, IntegerArgumentType.getInteger(c, "chunks")))))
                        .then(Commands.literal("clear").executes(c -> clear(c, 0))
                                .then(Commands.argument("chunks", IntegerArgumentType.integer(0, 4)).executes(c -> clear(c, IntegerArgumentType.getInteger(c, "chunks")))))
                        .then(Commands.literal("alert").executes(BloomGrowthCommand::alert))));
    }

    private static int dress(CommandContext<CommandSourceStack> c, int r) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        ChunkPos at = p.chunkPosition();
        int n = 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            LevelChunk ch = level.getChunkSource().getChunkNow(at.x + dx, at.z + dz);
            if (ch != null) n += BloomDressing.dressNow(level, ch);
        }
        int placed = n;
        c.getSource().sendSuccess(() -> Component.literal("Grew " + placed + " Bloom growth blocks."), false);
        return placed;
    }

    private static int clear(CommandContext<CommandSourceStack> c, int r) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        ChunkPos at = p.chunkPosition();
        int n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            ChunkPos cp = new ChunkPos(at.x + dx, at.z + dz);
            LevelChunk ch = level.getChunkSource().getChunkNow(cp.x, cp.z);
            if (ch == null) continue;
            for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++)
                for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++)
                    for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++) {
                        BlockState s = ch.getBlockState(m.set(x, y, z));
                        if (s.isAir() || !BloomBlocks.isGrowth(s)) continue;
                        level.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        n++;
                    }
            BloomDressing.forget(level, cp);
        }
        int cleared = n;
        c.getSource().sendSuccess(() -> Component.literal("Cleared " + cleared + " Bloom growth blocks."), false);
        return cleared;
    }

    private static int alert(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int l = DistrictAlert.level(p.serverLevel(), p.blockPosition());
        String[] names = {"calm", "stirred", "roused", "horde"};
        c.getSource().sendSuccess(() -> Component.literal("District alert: " + names[l] + " (" + String.format("%.2f", DistrictAlert.value(p.serverLevel(), p.blockPosition())) + ")."), false);
        return l;
    }
}
