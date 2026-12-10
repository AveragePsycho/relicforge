package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.core.assembly.Rigs;
import com.jams.relicforge.core.workshop.Workmanship;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Assemblies step 6: a forged piece's rig on its stack. The parts seated on it (a drive, a reservoir, an Enchant Seat)
 * are kept as one encoded {@link Assembly} beside its workmanship, what they make is compiled once at the bench, and a
 * Tool frame's seat writes its enchantment onto the piece where every vanilla rule already reads it.
 */
public final class RigStacks {
    private RigStacks() {}

    public static final String TAG = Frames.TAG, RIG = "Rig", CHARGE = "RigCharge", SEATED = "RigEnchants", DRY = "RigDry";

    /** The rig family a stack's piece takes, or null (not forged, or not a melee weapon or tool). */
    @Nullable
    public static Family family(ItemStack stack) {
        if (stack.isEmpty() || Frames.is(stack) || ArtifactNbt.workmanship(stack) == null) return null;
        ArtifactProfile p = ArtifactNbt.profile(stack);
        return p == null ? null : Rigs.family(p.genome().kind());
    }

    /** The piece's rig: as seated, or bare (its own head only); null when the piece takes none. */
    @Nullable
    public static Assembly assembly(ItemStack stack) {
        Family f = family(stack);
        if (f == null) return null;
        CompoundTag t = stack.getTag();
        if (t != null && t.contains(TAG)) {
            Assembly a = Assembly.decode(t.getString(TAG));
            if (a != null && a.family() == f) return a;
        }
        ArtifactProfile p = ArtifactNbt.profile(stack);
        Workmanship wm = ArtifactNbt.workmanship(stack);
        double q = wm == null ? 0.5 : 0.5 * (wm.integrity() + wm.form());
        return Rigs.bare(f, p.genome().rarity(), p.genome().material(), q);
    }

    /** What the rig does, or null for a piece with no rig parts seated. */
    @Nullable
    public static Profile profile(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t == null || !t.contains(RIG)) return null;
        return Profile.decode(t.getString(RIG));
    }

    /** Keeps {@code a} on the stack, caches what it compiles to, and lays its seat's enchantment on the piece. */
    public static void write(ItemStack stack, Assembly a) {
        CompoundTag t = stack.getOrCreateTag();
        boolean bare = a.parts().size() <= 1;
        if (bare) {
            t.remove(TAG);
            t.remove(RIG);
            t.remove(CHARGE);
        } else {
            t.putString(TAG, a.encode());
            t.putString(RIG, AssemblyCompiler.compile(a).encode());
        }
        Profile p = bare ? null : AssemblyCompiler.compile(a);
        enchant(stack, p, false);
        int cap = p == null ? 0 : Rigs.capacity(p);
        if (p != null) t.putInt(CHARGE, Math.min(cap, t.getInt(CHARGE)));
    }

    /** Whether two stacks are the same forged piece (its genome), whatever its charge, wear or rig say now. */
    public static boolean samePiece(ItemStack a, ItemStack b) {
        CompoundTag x = a.getTag(), y = b.getTag();
        if (x == null || y == null) return x == y;
        return java.util.Objects.equals(x.get(ArtifactNbt.ROOT), y.get(ArtifactNbt.ROOT));
    }

    public static int charge(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t == null ? 0 : t.getInt(CHARGE);
    }

    public static void charge(ItemStack stack, int v) {
        stack.getOrCreateTag().putInt(CHARGE, Math.max(0, v));
    }

    /**
     * Lays the seat's enchantment on the piece (and Sift's Fortune, a Mend seat's Mending), taking off whatever an
     * earlier seat laid. {@code dry}: the reservoir is empty, so a past-cap level falls back to its cap.
     */
    public static void enchant(ItemStack stack, @Nullable Profile p, boolean dry) {
        Map<Enchantment, Integer> now = new LinkedHashMap<>(EnchantmentHelper.getEnchantments(stack));
        CompoundTag t = stack.getOrCreateTag();
        // take off what the rig laid before (the piece's own enchantments, if any, stay)
        if (t.contains(SEATED)) {
            ListTag old = t.getList(SEATED, 8);
            for (int i = 0; i < old.size(); i++) {
                Enchantment e = ForgeRegistries.ENCHANTMENTS.getValue(ResourceLocation.tryParse(old.getString(i)));
                if (e != null) now.remove(e);
            }
        }
        ListTag laid = new ListTag();
        if (p != null) {
            Map<String, Integer> want = new LinkedHashMap<>();
            if (!p.enchant.isEmpty()) want.put(p.enchant, dry ? Rigs.dryLevel(p) : Rigs.level(p));
            int extra = Rigs.extraFortune(p);
            if (extra > 0) want.merge("minecraft:fortune", extra, Math::max);
            if (p.is("mending")) want.putIfAbsent("minecraft:mending", 1);
            for (Map.Entry<String, Integer> w : want.entrySet()) {
                Enchantment e = ForgeRegistries.ENCHANTMENTS.getValue(ResourceLocation.tryParse(w.getKey()));
                if (e == null || now.containsKey(e)) continue; // the piece's own enchantment wins
                now.put(e, w.getValue());
                laid.add(net.minecraft.nbt.StringTag.valueOf(w.getKey()));
            }
        }
        EnchantmentHelper.setEnchantments(now, stack);
        if (laid.isEmpty()) t.remove(SEATED);
        else t.put(SEATED, laid);
        if (dry) t.putBoolean(DRY, true);
        else t.remove(DRY);
    }

    public static boolean dry(ItemStack stack) {
        CompoundTag t = stack.getTag();
        return t != null && t.getBoolean(DRY);
    }
}
