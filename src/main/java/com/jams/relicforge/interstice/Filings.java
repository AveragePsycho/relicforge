package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.annex.BreachKeyItem;
import com.jams.relicforge.blight.annex.Breaches;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.AnvilUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Lattice Filings on a Breach Key (Nether/End expansion 5.2, NE13, step 6): at an anvil, a key with eight Filings comes out
 * a tier higher, at most twice per key. Never an ingot or a material.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Filings {
    private Filings() {}

    /** Levels a filing costs. */
    static final int COST = 6;

    @SubscribeEvent
    public static void onAnvil(AnvilUpdateEvent event) {
        ItemStack key = event.getLeft(), filings = event.getRight();
        if (!(key.getItem() instanceof BreachKeyItem) || !filings.is(IntersticeRegistry.LATTICE_FILINGS.get())) return;
        if (key.getCount() != 1 || filings.getCount() < BreachKeyItem.FILINGS_PER_TIER) return;
        int filed = BreachKeyItem.filed(key), tier = BreachKeyItem.tier(key);
        if (filed >= BreachKeyItem.MOST_FILED || tier >= Breaches.MAX_TIER) return;
        ItemStack out = key.copy();
        out.getOrCreateTag().putInt(BreachKeyItem.TIER, tier + 1);
        out.getOrCreateTag().putInt(BreachKeyItem.FILED, filed + 1);
        event.setOutput(out);
        event.setCost(COST);
        event.setMaterialCost(BreachKeyItem.FILINGS_PER_TIER);
    }
}
