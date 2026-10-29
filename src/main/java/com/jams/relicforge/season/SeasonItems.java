package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.season.ItemClass;
import com.jams.relicforge.core.season.Ranks;
import com.jams.relicforge.item.EmblemNbt;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Sorts a stack for a season wipe: what kind of Relicforge item it is and its rank tier (Common 0 .. Transcendent 5).
 * Not Relicforge's own, a block (builds stay, Q4 A), the Smith's Guide, the Forge Tongs and a faded keepsake are
 * never taken.
 */
public final class SeasonItems {
    private SeasonItems() {}

    public record Kind(ItemClass cls, int tier) {}

    @Nullable
    public static Kind classify(ItemStack stack) {
        if (stack.isEmpty() || Fading.faded(stack)) return null;
        if (EmblemNbt.isEmblem(stack)) {
            int best = Ranks.NONE;
            var c = EmblemNbt.fromStack(stack).orElse(null);
            if (c != null) for (ItemStack m : c.members()) best = Math.max(best, RelicNbt.fromStack(m).map(Transcendence::tier).orElse(Ranks.NONE));
            return new Kind(ItemClass.EMBLEM, best);
        }
        var relic = RelicNbt.fromStack(stack);
        if (relic.isPresent()) return new Kind(ItemClass.RELIC, Transcendence.tier(relic.get()));
        var artifact = ArtifactNbt.fromStack(stack);
        if (artifact.isPresent()) return new Kind(ItemClass.ARTIFACT, artifact.get().rarity().ordinal());
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !id.getNamespace().equals(RelicForge.MODID)) return null;
        if (stack.getItem() instanceof RelicShardItem)
            return new Kind(ItemClass.SHARD, RelicShardItem.rarity(stack).map(Enum::ordinal).orElse(Ranks.NONE));
        if (stack.getItem() instanceof BlockItem || stack.is(ModItems.SMITHS_GUIDE.get()) || stack.is(ModItems.FORGE_TONGS.get())) return null;
        return new Kind(ItemClass.MATERIAL, Ranks.NONE);
    }

    /** The relic seeds in a stack: its own, or every member's for an emblem. */
    public static java.util.List<Long> seeds(ItemStack stack) {
        java.util.List<Long> out = new java.util.ArrayList<>();
        RelicNbt.fromStack(stack).ifPresent(g -> out.add(g.seed()));
        EmblemNbt.fromStack(stack).ifPresent(c -> {
            for (ItemStack m : c.members()) RelicNbt.fromStack(m).ifPresent(g -> out.add(g.seed()));
        });
        return out;
    }
}
