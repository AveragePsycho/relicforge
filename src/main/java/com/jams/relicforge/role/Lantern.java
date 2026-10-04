package com.jams.relicforge.role;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The lantern boon: a vanilla light block (invisible, no hitbox) kept at your head as you move, and
 * taken away behind you. Only ever placed in air, only ever removes a light block it placed itself,
 * and remembers where that is in the player's own data so a crash or restart still cleans it up the
 * next time the player is seen.
 */
public final class Lantern {
    private Lantern() {}

    private static final String KEY = "relicforge_lantern";

    public static void follow(ServerPlayer player, int level) {
        if (player.isSpectator() || player.tickCount % 2 != 0) return;
        ServerLevel world = player.serverLevel();
        CompoundTag data = player.getPersistentData();
        BlockPos was = null;
        if (data.contains(KEY)) {
            CompoundTag held = data.getCompound(KEY);
            if (held.getString("Dim").equals(world.dimension().location().toString())) {
                was = NbtUtils.readBlockPos(held.getCompound("Pos"));
            }
        }
        BlockPos at = spot(world, player, was);
        if (at != null && at.equals(was)) {
            BlockState there = world.getBlockState(at);
            if (there.is(Blocks.LIGHT) && there.getValue(LightBlock.LEVEL) == level) return;
        }
        clear(player);
        if (at == null) return;
        world.setBlock(at, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, Math.max(1, Math.min(15, level))), 3);
        CompoundTag held = new CompoundTag();
        held.put("Pos", NbtUtils.writeBlockPos(at));
        held.putString("Dim", world.dimension().location().toString());
        data.put(KEY, held);
    }

    /** Head height if it's open air, else the feet. Null if neither is (underwater, inside leaves). */
    private static BlockPos spot(ServerLevel world, ServerPlayer player, BlockPos ours) {
        BlockPos head = BlockPos.containing(player.getEyePosition());
        if (open(world, head, ours)) return head;
        BlockPos feet = player.blockPosition();
        return open(world, feet, ours) ? feet : null;
    }

    /** Air, or the light this lantern already put there (never a light block someone else placed). */
    private static boolean open(ServerLevel world, BlockPos pos, BlockPos ours) {
        BlockState s = world.getBlockState(pos);
        return s.isAir() || (pos.equals(ours) && s.is(Blocks.LIGHT));
    }

    /** Removes the light this player's lantern left, if it's still there and still a light block. */
    public static void clear(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(KEY)) return;
        CompoundTag held = data.getCompound(KEY);
        data.remove(KEY);
        BlockPos pos = NbtUtils.readBlockPos(held.getCompound("Pos"));
        String dim = held.getString("Dim");
        if (player.getServer() == null) return;
        for (ServerLevel world : player.getServer().getAllLevels()) {
            if (!world.dimension().location().toString().equals(dim)) continue;
            // Loads that one chunk if it must (main thread): a light is never left behind.
            if (world.getBlockState(pos).is(Blocks.LIGHT)) {
                world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }
}
