package com.jams.relicforge.recipe;

import com.google.gson.JsonObject;
import com.jams.relicforge.item.GritItem;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.registry.ModRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;

/**
 * Grit, washed grit, dust and purified dust smelt to whatever they came from (Runeworks): the result is read off the stack's NBT
 * ({@link GritItem#SOURCE}), so one recipe serves every metal, modded ones too. A furnace calls {@code assemble}
 * for each item it smelts, and so does a Kiln.
 */
public class GritSmeltingRecipe extends SmeltingRecipe {
    public GritSmeltingRecipe(ResourceLocation id, float experience, int cookingTime) {
        super(id, "", CookingBookCategory.MISC, Ingredient.of(ModItems.GRIT.get(), ModItems.WASHED_GRIT.get(), ModItems.DUST.get(), ModItems.PURE_DUST.get()),
                new ItemStack(Items.IRON_INGOT), experience, cookingTime);
    }

    @Override
    public boolean matches(Container c, Level level) {
        return ingredient.test(c.getItem(0)) && GritItem.sourceItem(c.getItem(0)) != null;
    }

    @Override
    public ItemStack assemble(Container c, RegistryAccess access) {
        Item source = GritItem.sourceItem(c.getItem(0));
        return source == null ? ItemStack.EMPTY : new ItemStack(source);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.GRIT_SMELTING.get();
    }

    public static final class Serializer implements RecipeSerializer<GritSmeltingRecipe> {
        @Override
        public GritSmeltingRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new GritSmeltingRecipe(id, GsonHelper.getAsFloat(json, "experience", 0.7f), GsonHelper.getAsInt(json, "cookingtime", 200));
        }

        @Override
        public GritSmeltingRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new GritSmeltingRecipe(id, buf.readFloat(), buf.readVarInt());
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, GritSmeltingRecipe r) {
            buf.writeFloat(r.getExperience());
            buf.writeVarInt(r.getCookingTime());
        }
    }
}
