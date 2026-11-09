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
            PonderInspect.register(); // rf795: identify mode names carved runes and glyphs
        } catch (RuntimeException | LinkageError ex) {
            RelicForge.LOGGER.warn("Ponder: no Relicforge scenes ({})", ex.toString()); // a Ponder we don't match
        }
    }

    /** rf788: a Relicforge scene to play on a guide page, or null (no Ponder, no such scene, or a Ponder we don't match). */
    public static com.jams.relicforge.core.guide.Canvas.Scene guideScene(String id) {
        if (!on || broken) return null;
        try {
            return PonderGuide.open(id);
        } catch (RuntimeException | LinkageError ex) {
            broken = true;
            RelicForge.LOGGER.warn("Ponder: can't play scenes in the guide ({})", ex.toString());
            return null;
        }
    }

    /** rf788: draws a guide scene in its box; false (and the page falls back) if it can't. */
    public static boolean drawGuideScene(net.minecraft.client.gui.GuiGraphics g, com.jams.relicforge.core.guide.Canvas.Scene scene,
                                         int x, int y, int w, int h, float pt, float guiScale) {
        if (broken || !(scene instanceof PonderGuide p)) return false;
        try {
            p.draw(g, x, y, w, h, pt, guiScale);
            return true;
        } catch (RuntimeException | LinkageError ex) {
            broken = true;
            RelicForge.LOGGER.warn("Ponder: can't draw scenes in the guide ({})", ex.toString());
            return false;
        }
    }

    /** Set once playing scenes in the guide failed: Ponder's insides moved, and the guide stops trying. */
    private static boolean broken;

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
