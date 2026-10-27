package com.jams.relicforge.sundry;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.sundry.Chassis;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * A sundry on its stack: the genome under {@code Sundry} (the relic it fires, its chassis, uses when full, quality, set
 * piece, Mainspring and made marks) and the wear that changes as it's used (uses left, when it's next ready, when a use
 * comes back, the day it last woke, whether a fuse is armed).
 */
public final class SundryNbt {
    private SundryNbt() {}

    public static final String ROOT = "Sundry";
    static final String USES = "Uses", READY_AT = "ReadyAt", CHARGE_FROM = "ChargeFrom", DULL_DAY = "DullDay", ARMED = "Armed";

    /** A full stack of {@code g}, as the item for its chassis. */
    public static ItemStack toStack(SundryGenome g) {
        ItemStack stack = new ItemStack(ModItems.SUNDRIES.get(g.chassis()).get());
        CompoundTag t = new CompoundTag();
        t.put("Relic", RelicNbt.write(g.relic()));
        t.putString("Chassis", g.chassis().id());
        t.putInt("Max", g.maxUses());
        t.putString("Quality", g.quality().id());
        if (g.isSetPiece()) t.putString("SetPiece", g.setPiece());
        if (g.wound()) t.putBoolean("Wound", true);
        if (g.made()) t.putBoolean("Made", true);
        t.putInt(USES, g.maxUses());
        stack.getOrCreateTag().put(ROOT, t);
        return stack;
    }

    public static Optional<SundryGenome> fromStack(ItemStack stack) {
        CompoundTag t = tag(stack);
        if (t == null) return Optional.empty();
        Chassis c = Chassis.byId(t.getString("Chassis"));
        if (c == null) return Optional.empty();
        return RelicNbt.read(t.getCompound("Relic")).map(relic -> new SundryGenome(relic, c, t.getInt("Max"),
                Quality.byId(t.getString("Quality")), t.getString("SetPiece"), t.getBoolean("Wound"), t.getBoolean("Made")));
    }

    static CompoundTag tag(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root != null && root.contains(ROOT, net.minecraft.nbt.Tag.TAG_COMPOUND) ? root.getCompound(ROOT) : null;
    }

    public static int uses(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : t.getInt(USES);
    }

    public static int maxUses(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : Math.max(1, t.getInt("Max"));
    }

    static void setUses(ItemStack stack, int uses) {
        CompoundTag t = tag(stack);
        if (t != null) t.putInt(USES, Math.max(0, Math.min(maxUses(stack), uses)));
    }

    public static long readyAt(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : t.getLong(READY_AT);
    }

    /** When it was last used, and when it's ready again: both, so the icon can draw how far through its wait it is. */
    static void setWait(ItemStack stack, long now, int ticks) {
        CompoundTag t = tag(stack);
        if (t == null) return;
        t.putLong("UsedAt", now);
        t.putLong(READY_AT, now + ticks);
    }

    public static long usedAt(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : t.getLong("UsedAt");
    }

    public static boolean armed(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t != null && t.getBoolean(ARMED);
    }

    static void setArmed(ItemStack stack, boolean armed) {
        CompoundTag t = tag(stack);
        if (t == null) return;
        if (armed) t.putBoolean(ARMED, true);
        else t.remove(ARMED);
    }

    public static boolean dull(ItemStack stack) {
        return tag(stack) != null && uses(stack) <= 0;
    }

    static long chargeFrom(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : t.getLong(CHARGE_FROM);
    }

    static void setChargeFrom(ItemStack stack, long at) {
        CompoundTag t = tag(stack);
        if (t == null) return;
        if (at > 0) t.putLong(CHARGE_FROM, at);
        else t.remove(CHARGE_FROM);
    }

    static long dullDay(ItemStack stack) {
        CompoundTag t = tag(stack);
        return t == null ? 0 : t.getLong(DULL_DAY);
    }

    static void setDullDay(ItemStack stack, long day) {
        CompoundTag t = tag(stack);
        if (t != null) t.putLong(DULL_DAY, day);
    }
}
