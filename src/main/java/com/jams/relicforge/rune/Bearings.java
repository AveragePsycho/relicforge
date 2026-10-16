package com.jams.relicforge.rune;

import com.jams.relicforge.blight.Holds;
import com.jams.relicforge.blight.annex.Breaches;
import com.jams.relicforge.dimension.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Bearings (grand works step 2, rf403): a place fixed for a Lodestar Gate to tear open onto. A blank Bearing used where
 * you stand writes that spot; sneaking, your waymark stake in this dimension. Written, it can be handed to anyone, and
 * used on a Lodestar Gate's keystone the gate keeps it. No bearing is fixed, and no tear opens, in the Annex, on a Hold's
 * floors or in the pocket (fold rooms, Hold floors); the Backrooms are fair (Jams).
 */
public final class Bearings {
    private Bearings() {}

    static final String TAG = "RelicforgeBearing";

    /** Why nowhere in {@code dim} takes a bearing (a message key's last part), or null when it may. */
    public static String closedDimension(ResourceKey<Level> dim) {
        if (dim.equals(Breaches.ANNEX)) return "annex";
        if (dim.equals(ModDimensions.POCKET)) return "pocket";
        if (dim.equals(ModDimensions.DEMESNE)) return "demesne";
        return null;
    }

    /** Why {@code pos} takes no bearing, or null when it may. */
    public static String closed(ServerLevel level, BlockPos pos) {
        String why = closedDimension(level.dimension());
        if (why != null) return why;
        return Holds.within(level, pos) ? "hold" : null;
    }

    /** Where a written Bearing points, or null for a blank. */
    public static Gatehouses.End read(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.contains(TAG)) return null;
        return Gatehouses.End.decode(t.getString(TAG));
    }

    /** A written Bearing used on a Lodestar Gate's keystone: the gate keeps it. False when it wasn't one. */
    public static boolean useOn(net.minecraft.server.level.ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        Gatehouses.End at = read(stack);
        ServerLevel level = player.serverLevel();
        Inscription ins = InscriptionData.get(level).get(pos, face);
        if (at == null || !Lodestars.isLodestar(ins)) return false;
        Lodestars.addBearing(player, level, ins, at);
        return true;
    }

    public static void write(ItemStack stack, ServerLevel level, BlockPos pos) {
        stack.getOrCreateTag().putString(TAG, Gatehouses.End.of(level, pos, Direction.UP).encode());
    }
}
