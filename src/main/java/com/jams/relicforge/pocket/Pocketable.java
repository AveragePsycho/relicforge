package com.jams.relicforge.pocket;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.blight.annex.Haul;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.WorkpieceItem;
import java.util.Optional;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraftforge.registries.ForgeRegistries;

/** What the Sub-space Pocket takes, and what starts Kept. */
public final class Pocketable {
    private Pocketable() {}

    /** Anything else a pack wants the Pocket to take (blocks included). */
    public static final TagKey<Item> POCKETABLE = ItemTags.create(RelicForge.id("pocketable"));
    /** Relicforge items the Pocket must turn away. */
    public static final TagKey<Item> REFUSED = ItemTags.create(RelicForge.id("pocket_refused"));

    /**
     * Relicforge's own items, but not its blocks, spawn eggs, conjured things (they unmake themselves), a
     * workpiece in the middle of its forging, or Annex haul (so haul can't skip crumbling when you leave).
     */
    public static boolean accepts(ItemStack stack) {
        if (stack.isEmpty() || Haul.is(stack) || stack.is(REFUSED)) return false;
        if (stack.is(POCKETABLE)) return true;
        Item item = stack.getItem();
        var key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null || !key.getNamespace().equals(RelicForge.MODID)) return false;
        return !(item instanceof BlockItem) && !(item instanceof SpawnEggItem) && !(item instanceof ConjuredItem)
                && !(item instanceof WorkpieceItem);
    }

    /** The rarity of a relic or artifact, if it is one. */
    public static Optional<Rarity> pieceRarity(ItemStack stack) {
        var relic = RelicNbt.fromStack(stack);
        if (relic.isPresent()) return Optional.of(relic.get().rarity());
        return ArtifactNbt.fromStack(stack).map(g -> g.rarity());
    }

    /** Fabled and Mythic pieces start Kept: the costly mistakes are the rare ones (P11 B). */
    public static boolean keptByDefault(ItemStack stack) {
        return pieceRarity(stack).filter(r -> r.atLeast(Rarity.FABLED)).isPresent();
    }
}
