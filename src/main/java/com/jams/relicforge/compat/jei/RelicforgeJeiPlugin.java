package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * The recipe viewer plugin (create-tier plan 02): JEI's categories for the mod's own crafts, which EMI shows too. A
 * player hovers an item, presses the recipe or uses key, and sees what the mod does with it, drawn in the Forge Kit's
 * walnut and brass ({@link WorksCategory}).
 *
 * <p>JEI finds this through its {@link JeiPlugin} annotation and loads it only when JEI is installed (on the client);
 * nothing else in the mod names a JEI type, so the mod runs the same without it. The JEI types are compile-only
 * stand-ins offline (src/jeiapi/README.md); Gradle compiles against the real JEI API.
 *
 * <p>Phase A: the Crushing Wheel. The other Works, the kiln, casting and the lab follow (plan 02, phase B).
 */
@JeiPlugin
public final class RelicforgeJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = RelicForge.id("jei");

    /** The Crushing Wheel's rows, built once per registration (the data and the furnace recipes are the client's). */
    private List<WorksView> crush = List.of();

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        crush = ViewerRows.works("crush");
        registration.addRecipeCategories(new WorksCategory(registration.getJeiHelpers().getGuiHelper(), WorksCategory.CRUSH,
                "jei.relicforge.works_crush", new ItemStack(Items.STONE_BRICKS), crush));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(WorksCategory.CRUSH, crush);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        // What makes a Crushing Wheel: frame blocks (the Crude grade's stone bricks stand for them) and the awl that
        // carves its keystone. "Uses" on either lists what it crushes.
        registration.addRecipeCatalyst(new ItemStack(Items.STONE_BRICKS), WorksCategory.CRUSH);
        registration.addRecipeCatalyst(new ItemStack(ModItems.artifact(ArtifactKind.AWL)), WorksCategory.CRUSH);
    }
}
