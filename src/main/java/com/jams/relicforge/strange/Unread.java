package com.jams.relicforge.strange;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.world.item.ItemStack;

/**
 * Strange side step 3 (RM15 Unread): a relic with the unread motif hides its numbers until it has been used. Each cast
 * counts on the relic's own stack ({@value #TAG}); its tooltip's explanation fills in a line at a time as the count
 * climbs to the motif's {@code casts} (cast.CastingService counts, item.RelicItem hides).
 */
public final class Unread {
    private Unread() {}

    public static final String TAG = "RelicforgeReadCasts";
    static final int CASTS = 25;

    /** The casts it takes to read {@code g} in full, or 0 when it has nothing unread about it. */
    public static int casts(RelicGenome g) {
        if (!g.activeMotifs().contains("unread")) return 0;
        return RelicContent.pool().get(AxisType.MOTIF, "unread").map(e -> {
            for (MotifRule r : e.rules()) for (EffectSpec a : r.actions()) if (a.type().equals("unread")) return Math.max(1, a.integer("casts", CASTS));
            return CASTS;
        }).orElse(CASTS);
    }

    public static int read(ItemStack stack) {
        return stack.getTag() == null ? 0 : stack.getTag().getInt(TAG);
    }

    /** One more cast of the relic on {@code stack}; whether the count moved (false once it is read in full). */
    public static boolean cast(ItemStack stack, RelicGenome g) {
        int full = casts(g);
        if (full <= 0 || stack.isEmpty()) return false;
        int now = read(stack);
        if (now >= full) return false;
        stack.getOrCreateTag().putInt(TAG, now + 1);
        return true;
    }
}
