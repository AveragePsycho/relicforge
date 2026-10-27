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

    /** The Index specimens a Filing shows at a Ledger board (lang {@code ledger.relicforge.specimen.N}), in order. */
    public static final int SPECIMENS = 12;
    /** In persistent data: how many specimens a player has been shown. */
    static final String SHOWN = "relicforge_index_specimens";

    /**
     * A Filing handed in at a Ledger board (step 7, NE13): the Ledger files it and shows one specimen from the Annex's
     * Index, a card each, in order (round again once all are seen). Always takes the Filing.
     */
    public static boolean turnIn(net.minecraft.server.level.ServerPlayer p, ItemStack held) {
        if (!held.is(IntersticeRegistry.LATTICE_FILINGS.get())) return false;
        int n = p.getPersistentData().getInt(SHOWN);
        p.getPersistentData().putInt(SHOWN, n + 1);
        held.shrink(1);
        int k = n % SPECIMENS;
        com.jams.relicforge.juice.Juice.plaque(p, net.minecraft.network.chat.Component.translatable("ledger.relicforge.specimen.title", SPECIMEN_NO[k]),
                net.minecraft.network.chat.Component.translatable("ledger.relicforge.specimen." + k), 0x5C8CD8);
        p.playNotifySound(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.7f);
        p.playNotifySound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 0.5f);
        return true;
    }

    /** Each specimen's catalogue number. */
    private static final String[] SPECIMEN_NO = {"0007", "0019", "0023", "0031", "0046", "0058", "0072", "0088", "0101", "0113", "0130", "0144"};

    /** A key filed (the output taken from the anvil): the Interstice's Filed Down advancement. */
    @SubscribeEvent
    public static void onRepair(net.minecraftforge.event.entity.player.AnvilRepairEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p && event.getLeft().getItem() instanceof BreachKeyItem
                && event.getRight().is(IntersticeRegistry.LATTICE_FILINGS.get())) NetherEndDeeds.award(p, "interstice/filings");
    }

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
