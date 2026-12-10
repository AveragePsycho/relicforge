package com.jams.relicforge.workshop;

import com.jams.relicforge.artifact.ArtifactFrameItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.assembly.Assembly;
import com.jams.relicforge.core.assembly.AssemblyCompiler;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.core.assembly.FrameSize;
import com.jams.relicforge.core.assembly.Profile;
import com.jams.relicforge.core.workshop.Workmanship;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Assemblies step 4: a Lockwork frame's stack. The parts seated on it are kept as one encoded {@link Assembly}, and
 * what they make is compiled once at the bench and cached beside it ({@link Profile}), so firing reads one tag.
 * A frame never put on the bench reads as a bare frame of its forged size, rank, metal and workmanship.
 */
public final class Frames {
    private Frames() {}

    public static final String TAG = "Assembly", GUN = "Gun";

    public static boolean is(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ArtifactFrameItem;
    }

    /** The frame's assembly, or null for a stack that isn't a Lockwork frame (or has no genome). */
    @Nullable
    public static Assembly assembly(ItemStack stack) {
        if (!is(stack)) return null;
        CompoundTag t = stack.getTag();
        if (t != null && t.contains(TAG)) {
            Assembly a = Assembly.decode(t.getString(TAG));
            if (a != null) return a;
        }
        ArtifactProfile p = ArtifactNbt.profile(stack);
        if (p == null) return null;
        Family family = family(p.genome().kind());
        if (family == null) return null;
        String base = p.genome().base();
        FrameSize size = base.startsWith("lockwork_") ? FrameSize.byId(base.substring("lockwork_".length())) : null;
        return Assembly.frame(family, size, p.genome().rarity(), p.genome().material(), quality(stack, p));
    }

    /** The assembly family a frame kind builds (a Lockwork frame a gun, a Bellows frame a sprayer). */
    @Nullable
    public static Family family(com.jams.relicforge.core.artifact.ArtifactKind kind) {
        return kind == null || !kind.frame() ? null : Family.byId(kind.id());
    }

    /** How well the frame was forged, 0..1: its pour and anvil if it was cast, else its rolled quality. */
    static double quality(ItemStack stack, ArtifactProfile p) {
        Workmanship wm = ArtifactNbt.workmanship(stack);
        if (wm != null) return 0.5 * (wm.integrity() + wm.form());
        return switch (p.genome().quality()) {
            case FLAWED -> 0.2;
            case PLAIN -> 0.45;
            case FINE -> 0.65;
            case MASTERWORK -> 0.85;
            case PERFECT -> 1.0;
        };
    }

    /** A stable number for the piece (its genome's seed), so its shots are one relic's to the hit rules. */
    public static long seed(ItemStack stack, net.minecraft.world.entity.Entity holder) {
        ArtifactProfile p = ArtifactNbt.profile(stack);
        return p != null ? p.genome().seed() : holder.getUUID().getMostSignificantBits() ^ 0x10C4_0000L;
    }

    /** Keeps {@code a} on the stack and caches what it compiles to. */
    public static void write(ItemStack stack, Assembly a) {
        CompoundTag t = stack.getOrCreateTag();
        t.putString(TAG, a.encode());
        t.putString(GUN, AssemblyCompiler.compile(a).encode());
    }

    /** What the frame's build does (compiled at the bench); a bare frame compiles to a not-ready profile. */
    @Nullable
    public static Profile profile(ItemStack stack) {
        CompoundTag t = stack.getTag();
        if (t != null && t.contains(GUN)) {
            Profile p = Profile.decode(t.getString(GUN));
            if (p != null) return p;
        }
        Assembly a = assembly(stack);
        return a == null ? null : AssemblyCompiler.compile(a);
    }
}
