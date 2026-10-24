package com.jams.relicforge.core.flash;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.FlashMarksRite;
import com.jams.relicforge.core.rite.Rites;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Flash Marks' entries (cornerstone idea 30, core.rite.FlashMarksRite):
 * <ul>
 *   <li>delivery {@code flash_marks} (Rare): cast throws a marked blade; sneak-cast flashes to a mark.</li>
 *   <li>payload {@code flash_mark} (any relic): you flash to just behind what it hits (now and then), and a Flash
 *       Marks relic you wear marks it.</li>
 *   <li>motif {@code flash_image} (any relic, Rare): a cast now and then leaves an afterimage where you stood (where
 *       you flashed from) that strikes what's round it a moment later.</li>
 *   <li>modifier {@code many_marks} (Flash Marks relics only): more marks and inks, and marks last twice as long.</li>
 * </ul>
 */
public final class FlashEntries {
    private FlashEntries() {}

    /** Every Flash Marks relic provides this; many_marks needs it. */
    public static final String TAG = "flash_marks";

    public static void add(AxisPool pool) {
        pool.add(new AxisEntry(FlashMarksRite.DELIVERY, AxisType.DELIVERY, 3, Rarity.RARE,
                Set.of("rite_cast", "self_only", TAG, Rites.TAG + FlashMarksRite.ID), Set.of(), Set.of(),
                List.of("Mark", "Flash", "Kunai", "Seal")));
        pool.add(new AxisEntry(FlashMarksRite.FLASH_MARK, AxisType.PAYLOAD, 3, Rarity.UNCOMMON, Set.of("exotic"), Set.of(),
                Set.of("self_only"), List.of(), List.of(EffectSpec.of("flash_mark", "every", FlashSpec.BLINK_EVERY)), List.of(), ""));
        pool.add(new AxisEntry(FlashMarksRite.AFTERIMAGE, AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(),
                Set.of("self_only", "channel", "toggle"),
                List.of("of the Flash Image", "of the Yellow Flash", "of Two Places"), List.of(),
                List.of(MotifRule.of("cast", Map.of("chance", 0.35), EffectSpec.of("flash_image", "power", 0.5))), ""));
        pool.add(new AxisEntry(FlashMarksRite.MANY_MARKS, AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
