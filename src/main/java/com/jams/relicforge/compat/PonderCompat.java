package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * UI/UX design (2026-11-07, U1: depend on Create's Ponder library): Relicforge's Ponder scenes. Ponder and Flywheel
 * ship inside Relicforge's jar (jarJar in build.gradle), so they're always there; the guard is a safety net for a
 * stripped or mismatched install, where nothing here touches a Ponder class. Every workshop station, its
 * body and parts show "Hold [W] to Ponder" in their tooltips, and the Ponder key opens the scenes of the Relicforge
 * block you're looking at. The scenes themselves are {@link PonderScenes}; the Ponder types are compile-only stand-ins
 * (src/ponderapi/README.md).
 */
public final class PonderCompat {
    private PonderCompat() {}

    private static boolean on;

    /** Called once at client setup. */
    public static void setup() {
        if (!ModList.get().isLoaded("ponder")) return;
        try {
            PonderScenes.register();
            on = true;
        } catch (RuntimeException | LinkageError ex) {
            RelicForge.LOGGER.warn("Ponder: no Relicforge scenes ({})", ex.toString()); // a Ponder we don't match
        }
    }

    /** The Ponder key: the looked-at Relicforge block's scenes, if it has any. */
    public static void lookAt(Minecraft mc) {
        if (!on || mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        Item item = mc.level.getBlockState(hit.getBlockPos()).getBlock().asItem();
        if (item == Items.AIR) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null || !id.getNamespace().equals(RelicForge.MODID)) return;
        try {
            PonderScenes.open(id, new ItemStack(item));
        } catch (RuntimeException | LinkageError ex) {
            RelicForge.LOGGER.warn("Ponder: couldn't open {} ({})", id, ex.toString());
        }
    }
}
