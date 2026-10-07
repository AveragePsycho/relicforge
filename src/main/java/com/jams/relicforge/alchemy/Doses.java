package com.jams.relicforge.alchemy;

import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.item.FlaskItem;
import com.jams.relicforge.rune.Inscription;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Array doses (rf114): a flask set in an array as its focus holds a few doses ({@link Brewing#DOSES}, by rank).
 * Each firing that doses something spends one; the last one leaves the socket empty.
 */
public final class Doses {
    private Doses() {}

    public static final String TAG = "RelicforgeDoses";

    public static boolean isFlask(ItemStack stack) {
        return stack.getItem() instanceof FlaskItem && BrewNbt.fromStack(stack).isPresent();
    }

    /** A freshly set flask: full of doses. */
    public static void fill(ItemStack flask) {
        BrewNbt.fromStack(flask).ifPresent(b -> flask.getOrCreateTag().putInt(TAG, Brewing.DOSES[b.rarity().ordinal()]));
    }

    public static int left(ItemStack stack) {
        return stack.hasTag() ? stack.getTag().getInt(TAG) : 0;
    }

    /** The brew an array can still dose with, or null. */
    @Nullable
    public static Brew brew(ItemStack focus) {
        return isFlask(focus) && left(focus) > 0 ? BrewNbt.fromStack(focus).orElse(null) : null;
    }

    /** One dose spent from a face's focus; an emptied flask is gone. True: the face changed. */
    public static boolean spend(ServerLevel level, BlockPos pos, Direction face, Inscription ins) {
        int left = left(ins.focus) - 1;
        if (left > 0) {
            ins.focus.getOrCreateTag().putInt(TAG, left);
            return false;
        }
        ins.focus = ItemStack.EMPTY;
        ins.changed();
        level.playSound(null, pos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 0.8f, 1.2f);
        if (level.getPlayerByUUID(ins.owner) instanceof ServerPlayer p && p.distanceToSqr(pos.getCenter()) < 64 * 64) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.relicforge.dose.empty")
                    .withStyle(net.minecraft.ChatFormatting.GRAY), true);
        }
        return true;
    }
}
