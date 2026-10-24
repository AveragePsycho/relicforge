package com.jams.relicforge.juice;

import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.sigil.SigilNbt;
import com.jams.relicforge.sigil.SigilStoneItem;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** rf442: the rank of anything ranked a player can find (a relic, an artifact, a shard, a sigil stone), on either side. */
public final class JuiceItems {
    private JuiceItems() {}

    /** The stack's rank, or null for anything unranked. */
    @Nullable
    public static Rarity rarity(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var item = stack.getItem();
        if (item instanceof RelicItem) return RelicNbt.fromStack(stack).map(g -> g.rarity()).orElse(null);
        if (item instanceof ArtifactItem) return ArtifactNbt.fromStack(stack).map(g -> g.rarity()).orElse(null);
        if (item instanceof RelicShardItem) return RelicShardItem.rarity(stack).orElse(null);
        if (item instanceof SigilStoneItem) {
            var sp = SigilNbt.profile(stack);
            return sp == null ? null : sp.genome().rarity();
        }
        return null;
    }

    /** The rank's colour (as names and the item bar show it), opaque RGB. */
    /** Whether the stack is a Transcendent relic (core.rank.Transcendence). */
    public static boolean transcendent(ItemStack stack) {
        return stack.getItem() instanceof RelicItem && RelicNbt.fromStack(stack).map(com.jams.relicforge.core.rank.Transcendence::is).orElse(false);
    }

    public static int color(Rarity rarity) {
        Integer c = RelicItem.color(rarity).getColor();
        return c == null ? 0xFFFFFF : c;
    }
}
