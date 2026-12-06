package com.jams.relicforge.compat.jei;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.guide.FoundAlloys;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.viewer.ViewerRecipes;
import com.jams.relicforge.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The recipe viewer plugin (create-tier plan 02): JEI's categories for the mod's own crafts, which EMI shows too. A
 * player hovers an item, presses the recipe or uses key, and sees what the mod does with it, drawn in the Forge Kit's
 * walnut and brass (core.viewer.ViewerCard).
 *
 * <p>Categories: the six Works modules (the Sifter takes slurry's byproducts too), the kiln melting things, the named
 * alloys this player has made, casting, reagents and grit in a furnace. It shows only what a player learns by doing a
 * thing once: a reagent's aspects wait until that player has used it, a named alloy until they've made it, and nothing
 * of the Blight, the Annex or the Vaults is named (the item tag relicforge:viewer_hidden).
 *
 * <p>JEI finds this through its {@link JeiPlugin} annotation and loads it only when JEI is installed (on the client);
 * nothing else in the mod names a JEI type, so the mod runs the same without it. The JEI types are compile-only
 * stand-ins offline (src/jeiapi/README.md); Gradle compiles against the real JEI API.
 */
@JeiPlugin
public final class RelicforgeJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = RelicForge.id("jei");

    /** Each Works module: its frame shape's tell (the icon), its name's key. */
    private record Module(String op, ItemLike icon) {}

    private static final List<Module> MODULES = List.of(new Module("crush", Items.STONE_BRICKS), new Module("wash", Items.WATER_BUCKET),
            new Module("sift", Items.OAK_TRAPDOOR), new Module("mill", Items.SMOOTH_STONE_SLAB), new Module("press", Items.PISTON),
            new Module("chill", Items.PACKED_ICE));

    private final Map<String, List<WorksView>> works = new LinkedHashMap<>();
    private final Map<String, RecipeType<WorksView>> worksTypes = new LinkedHashMap<>();
    private List<Views.Melt> melts = List.of();
    private List<Views.Cast> casts = List.of();
    private List<Views.Reagent> reagents = List.of();
    private List<Views.Grit> grit = List.of();
    /** Every named alloy; only the ones this player has made are given to JEI ({@link #showFound}). */
    private List<Views.Alloy> alloys = List.of();
    private final Set<String> shownAlloys = new HashSet<>();
    private IRecipeManager recipes;

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        // Grit and its kin carry their metal; a mold its kind. Iron grit's "uses" lists iron's rows only.
        registration.useNbtForSubtypes(ModItems.GRIT.get(), ModItems.WASHED_GRIT.get(), ModItems.SLURRY.get(), ModItems.DUST.get(),
                ModItems.PURE_DUST.get(), ModItems.MOLD.get());
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        build();
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        for (Module m : MODULES) {
            RecipeType<WorksView> type = WorksCategory.type(m.op);
            worksTypes.put(m.op, type);
            registration.addRecipeCategories(new WorksCategory(gui, type, Component.translatable("works.relicforge.module." + m.op),
                    new ItemStack(m.icon), works.get(m.op)));
        }
        int mostParts = 1;
        for (Views.Alloy a : alloys) mostParts = Math.max(mostParts, a.parts().size());
        registration.addRecipeCategories(
                new MeltCategory(gui, new ItemStack(ModItems.RELIC_FORGE.get()), ViewerRecipes.MAX_HEAT),
                new AlloyCategory(gui, new ItemStack(ModItems.KILN_TANK.get()), mostParts),
                new CastCategory(gui, new ItemStack(ModItems.CASTING_TABLE.get())),
                new ReagentCategory(gui, new ItemStack(ModItems.ATHANOR.get())),
                new GritCategory(gui, new ItemStack(Items.FURNACE)));
    }

    /** Every list, from the data the client has now (the server's, sent at login). */
    private void build() {
        Set<String> hidden = ViewerRows.hidden();
        Map<String, List<String>> metals = ViewerRows.metals();
        works.clear();
        for (Module m : MODULES) works.put(m.op, ViewerRows.works(m.op, metals, hidden));
        melts = ViewerRows.melts(metals, hidden);
        alloys = ViewerRows.alloys(hidden);
        casts = ViewerRows.casts(hidden);
        reagents = ViewerRows.reagents(hidden);
        grit = ViewerRows.grit(metals);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (Module m : MODULES) registration.addRecipes(worksTypes.get(m.op), works.get(m.op));
        registration.addRecipes(MeltCategory.TYPE, melts);
        registration.addRecipes(CastCategory.TYPE, casts);
        registration.addRecipes(ReagentCategory.TYPE, reagents);
        registration.addRecipes(GritCategory.TYPE, grit);
        shownAlloys.clear();
        List<Views.Alloy> found = found();
        registration.addRecipes(AlloyCategory.TYPE, found);
        for (Views.Alloy a : found) shownAlloys.add(a.id());
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        // What makes a module: the shape's tell and the awl that carves its keystone. "Uses" on either lists its work.
        ItemStack awl = new ItemStack(ModItems.artifact(ArtifactKind.AWL));
        for (Module m : MODULES) {
            registration.addRecipeCatalyst(new ItemStack(m.icon), worksTypes.get(m.op));
            registration.addRecipeCatalyst(awl, worksTypes.get(m.op));
        }
        registration.addRecipeCatalyst(new ItemStack(ModItems.RELIC_FORGE.get()), MeltCategory.TYPE, AlloyCategory.TYPE, CastCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.KILN_TANK.get()), MeltCategory.TYPE, AlloyCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.CASTING_TABLE.get()), CastCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.CASTING_BASIN.get()), CastCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.ATHANOR.get()), ReagentCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.MORTAR.get()), ReagentCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(Items.FURNACE), GritCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(Items.BLAST_FURNACE), GritCategory.TYPE);
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        recipes = runtime.getRecipeManager();
        hideGritFurnaceRecipes();
        showFound();
        FoundAlloys.listen(() -> Minecraft.getInstance().execute(this::showFound));
    }

    @Override
    public void onRuntimeUnavailable() {
        FoundAlloys.listen(null);
        recipes = null;
    }

    /** The named alloys made since JEI last looked, added to its list (never removed: a made alloy stays made). */
    private void showFound() {
        if (recipes == null) return;
        List<Views.Alloy> add = new ArrayList<>();
        for (Views.Alloy a : found()) if (shownAlloys.add(a.id())) add.add(a);
        if (add.isEmpty()) return;
        try {
            recipes.addRecipes(AlloyCategory.TYPE, add);
        } catch (RuntimeException | LinkageError e) {
            RelicForge.LOGGER.warn("Recipe viewer: couldn't add newly made alloys ({})", e.toString());
        }
    }

    private List<Views.Alloy> found() {
        Set<String> made = FoundAlloys.all();
        List<Views.Alloy> out = new ArrayList<>();
        for (Views.Alloy a : alloys) if (made.contains(a.id())) out.add(a);
        return out;
    }

    /**
     * The two grit recipes are one recipe each for every metal, so a furnace page would show them as "any grit to an
     * iron ingot". The grit category shows them truly; JEI's furnace pages leave them out.
     */
    private void hideGritFurnaceRecipes() {
        var level = Minecraft.getInstance().level;
        if (level == null || recipes == null) return;
        try {
            level.getRecipeManager().byKey(RelicForge.id("grit_smelting")).ifPresent(r -> {
                if (r instanceof SmeltingRecipe s) recipes.hideRecipes(RecipeTypes.SMELTING, List.of(s));
            });
            level.getRecipeManager().byKey(RelicForge.id("grit_blasting")).ifPresent(r -> {
                if (r instanceof BlastingRecipe b) recipes.hideRecipes(RecipeTypes.BLASTING, List.of(b));
            });
        } catch (RuntimeException | LinkageError e) {
            RelicForge.LOGGER.warn("Recipe viewer: couldn't hide the grit furnace recipes ({})", e.toString());
        }
    }
}
