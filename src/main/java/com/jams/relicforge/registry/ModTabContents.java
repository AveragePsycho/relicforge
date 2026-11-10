package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Puts the mod's spawn eggs in vanilla's Spawn Eggs tab too (polish package 18), where players look for them, and the
 * House's dungeon blocks in the Operator Utilities tab.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModTabContents {
    private ModTabContents() {}

    @SubscribeEvent
    public static void build(BuildCreativeModeTabContentsEvent event) {
        // Vault dungeons step 2: the House's blocks, for whoever builds dungeon rooms (never in survival).
        if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
            event.accept(ModItems.HOUSE_CONSERVATOR.get());
            event.accept(ModItems.HOUSE_FONT.get());
            event.accept(ModItems.HOUSE_CONDUIT.get());
            event.accept(ModItems.STACKS_GATE.get());
            event.accept(ModItems.SANDBAG.get());
            event.accept(ModItems.PIN_RAIL.get());
            event.accept(ModItems.ARBOR.get());
            event.accept(ModItems.FLY_DOOR.get());
            event.accept(ModItems.FLY_DECK.get());
            event.accept(ModItems.HAND_LINE.get());
            event.accept(ModItems.SHEETING.get());
            event.accept(ModItems.PIPE_GRATE.get());
            event.accept(ModItems.WOVEN_SCREEN.get());
            event.accept(ModItems.FILING_SHUTTER.get());
            event.accept(ModItems.SIGNOFF_SHEET.get());
            event.accept(ModItems.VALVE.get());
            event.accept(ModItems.STRAND_PEG.get());
            event.accept(ModItems.BALLAST_COCK.get());
            event.accept(ModItems.CONVEYOR.get());
            event.accept(ModItems.PRESS.get());
            event.accept(ModItems.PRESS_HEAD.get());
            event.accept(ModItems.CELL_PLATE.get());
            event.accept(ModItems.DRAWER.get());
            event.accept(ModItems.DRAWER_HANDLE.get());
            event.accept(ModItems.HOUSE_LAMP.get());
            event.accept(ModItems.HOUSE_TILE.get());
            event.accept(ModItems.FALSE_TILE.get());
            event.accept(ModItems.DART_SLOT.get());
            event.accept(ModItems.MUSTER_PLATE.get());
            event.accept(ModItems.STAFF_KETTLE.get());
            event.accept(ModItems.DUST_SHEET.get());
        }
        if (event.getTabKey() != CreativeModeTabs.SPAWN_EGGS) return;
        for (var egg : ModCreativeTabs.SPAWN_EGGS) event.accept(egg);
    }
}
