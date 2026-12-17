package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.workshop.Grading;
import com.jams.relicforge.core.workshop.Stage;
import com.jams.relicforge.core.workshop.WorkState;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Workshop guidance T4 (Jams 2026-12-17): the short first route. A cast piece is finished once it's quenched (and given its
 * finishing pass), and comes out a working artifact; it keeps how it was made under {@link #TAG}. Brought back to a Soul
 * Font with a sacrifice laid on it, or to an Inlay Bench, it opens up into its workpiece again for the second loop: bind a
 * sacrifice to raise its rank, then cut runes into its slots, and it is finished afresh with what it carried (its fittings,
 * wear, enchantments, name). Only once: a piece that has been round the loop keeps no record.
 */
public final class SecondLoop {
    private SecondLoop() {}

    /** The finished artifact's record of its work: the workpiece's own tag. */
    public static final String TAG = "RelicforgeWork";
    /** What the artifact carried into the loop, given back to it at the end. */
    static final String CARRY = "Carry";
    /** The artifact tags carried through the loop. */
    static final List<String> CARRIED = List.of(ArtifactNbt.WORKMANSHIP, RigStacks.TAG, "Damage", "Enchantments", "display");

    /** At a first finish: the result keeps the work it came from, for the loop. */
    static void keep(ItemStack result, ItemStack workpiece, WorkState w) {
        if (!w.cast() || w.loop || w.skipped) return;
        CompoundTag root = workpiece.getTagElement(WorkpieceNbt.ROOT);
        if (root == null) return;
        CompoundTag copy = root.copy();
        copy.remove(CARRY);
        copy.remove("HeatedAt");
        result.getOrCreateTag().put(TAG, copy);
    }

    /** At the loop's finish: what the artifact carried in goes back on. */
    static void restore(ItemStack result, ItemStack workpiece) {
        CompoundTag root = workpiece.getTagElement(WorkpieceNbt.ROOT);
        if (root == null || !root.contains(CARRY)) return;
        CompoundTag carry = root.getCompound(CARRY);
        for (String k : carry.getAllKeys()) result.getOrCreateTag().put(k, carry.get(k).copy());
    }

    /**
     * A finished piece brought back in the main hand: opened into its workpiece for the loop. At the Soul Font only when a
     * sacrifice waits on it (otherwise the piece is laid as one, as before); at the Inlay Bench straight to its runes, its
     * binding passed over at the quality it had.
     */
    static boolean reopen(ServerPlayer player, BlockPos pos, Station station) {
        if (station != Station.SOUL_FONT && station != Station.INLAY_BENCH) return false;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || held.getTag() == null || !held.getTag().contains(TAG)) return false;
        if (station == Station.SOUL_FONT && SoulFont.laid(player.serverLevel(), pos).isEmpty()) return false;
        ItemStack piece = new ItemStack(ModItems.WORKPIECE.get());
        piece.getOrCreateTag().put(WorkpieceNbt.ROOT, held.getTag().getCompound(TAG).copy());
        WorkState w = WorkpieceNbt.read(piece);
        if (!w.cast()) return false;
        Grading.Outcome before = Grading.grade(w);
        w.paid = Grading.xp(before.rarity(), before.quality());
        if (station == Station.INLAY_BENCH && !w.done(Stage.SOUL)) w.scores.put(Stage.SOUL, Grading.castScore(w));
        w.loop = true;
        WorkpieceNbt.write(piece, w);
        WorkpieceNbt.cold(piece);
        CompoundTag carry = new CompoundTag();
        for (String k : CARRIED) if (held.getTag().contains(k)) carry.put(k, held.getTag().get(k).copy());
        piece.getOrCreateTagElement(WorkpieceNbt.ROOT).put(CARRY, carry);
        player.setItemInHand(InteractionHand.MAIN_HAND, piece);
        player.serverLevel().playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7f, 0.8f);
        return true;
    }
}
