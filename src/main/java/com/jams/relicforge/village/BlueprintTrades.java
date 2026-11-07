package com.jams.relicforge.village;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactBase;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.workshop.Blueprints;
import com.jams.relicforge.item.BlueprintItem;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Blueprints from the village smiths: a Journeyman armourer, weaponsmith or toolsmith draws up one base of its own
 * trade, picked when the offer is made and good for two. A Journeyman cleric draws up a relic matrix pattern the same way. The other way to a blueprint is a chest
 * ({@code relicforge_chest_loot}: any chest now and then, the smiths' own chests more often).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlueprintTrades {
    private BlueprintTrades() {}

    static final int PRICE = 14, USES = 2, XP = 10;

    @SubscribeEvent
    public static void trades(VillagerTradesEvent event) {
        ArtifactCategory trade = event.getType() == VillagerProfession.ARMORER ? ArtifactCategory.ARMOR
                : event.getType() == VillagerProfession.WEAPONSMITH ? ArtifactCategory.WEAPON
                : event.getType() == VillagerProfession.TOOLSMITH ? ArtifactCategory.TOOL : null;
        if (event.getType() == VillagerProfession.CLERIC) {
            // Relic forging rework (R3): a Journeyman cleric draws up a matrix pattern, one lean picked when offered.
            event.getTrades().get(3).add((trader, random) -> new MerchantOffer(new ItemStack(Items.EMERALD, PRICE),
                    new ItemStack(Items.PAPER), com.jams.relicforge.item.MatrixPatternItem.draw(new SeededRandom(random.nextLong())), USES, XP, 0.05f));
        }
        if (trade == null) return;
        event.getTrades().get(3).add((trader, random) -> {
            ArtifactBase base = Blueprints.draw(RelicContent.artifacts(), trade, new SeededRandom(random.nextLong()));
            return base == null ? null : new MerchantOffer(new ItemStack(Items.EMERALD, PRICE), new ItemStack(Items.PAPER),
                    BlueprintItem.create(base.id()), USES, XP, 0.05f);
        });
    }
}
