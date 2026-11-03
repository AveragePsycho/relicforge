package com.jams.relicforge.pocket;

import com.jams.relicforge.artifact.ArtifactItem;
import com.jams.relicforge.item.AssimilationTonicItem;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.item.BrewVesselItem;
import com.jams.relicforge.item.FlaskItem;
import com.jams.relicforge.item.GuideItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.item.RequisitionItem;
import com.jams.relicforge.item.TongsItem;
import com.jams.relicforge.registry.ModItems;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The Pocket's six drawers, the tabs along its top, and which one a thing goes in. */
public enum Drawer {
    RELICS, ARTIFACTS, SHARDS, MATERIALS, ALCHEMY, KEEPSAKES;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Relics and artifacts are looked at in the rift; everything else is read off the ledger. */
    public boolean rift() {
        return this == RELICS || this == ARTIFACTS;
    }

    /** Auto-stow starts on for shards and materials only, so a fresh relic still lands in your hand (P6 B). */
    public boolean stowsByDefault() {
        return this == SHARDS || this == MATERIALS;
    }

    public static Drawer of(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof RelicItem || item instanceof com.jams.relicforge.item.EmblemItem) return RELICS;
        if (item instanceof RelicShardItem) return SHARDS;
        if (item instanceof ArtifactItem) return ARTIFACTS;
        if (item instanceof FlaskItem || item instanceof AssimilationTonicItem || item instanceof BrewVesselItem) return ALCHEMY;
        if (item instanceof BossKeepsakeItem || item instanceof RequisitionItem || item instanceof GuideItem || item instanceof TongsItem
                || item == ModItems.HEGEMON_KERNEL.get() || item == ModItems.HEGEMON_KERNEL_SHARD.get()
                || item == ModItems.LATTICE_INGOT.get() || item instanceof com.jams.relicforge.sigil.SigilStoneItem
                || item instanceof com.jams.relicforge.blight.annex.BreachKeyItem
                || item instanceof com.jams.relicforge.blight.annex.KeyImprintItem
                || item instanceof com.jams.relicforge.blight.annex.RecallFlareItem
                || item instanceof com.jams.relicforge.item.MutantEffigyItem
                || item instanceof PocketSeamItem || item == ModItems.HEGEMON_MODEL.get() || item == ModItems.WARD_LANTERN.get()
                || item instanceof com.jams.relicforge.item.CasebookItem) return KEEPSAKES;   // Jams 2026-11-03: the Casebook with the Guide
        return MATERIALS;
    }
}
