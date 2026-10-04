package com.jams.relicforge.loot;

import com.google.common.base.Suppliers;
import com.jams.relicforge.role.Loadouts;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * The smelting touch boon: blocks you break drop what a furnace would make of them (raw iron gives
 * iron ingots, sand gives glass), with the furnace's experience. Only drops in the item tag
 * {@code relicforge:smelting_touch} are smelted (raw metals, ores, sand, cobblestone and the like by
 * default), so logs don't turn to charcoal and crops stay plantable. Packs can add to the tag.
 */
public class SmeltingTouchModifier extends LootModifier {
    public static final Supplier<Codec<SmeltingTouchModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst).apply(inst, SmeltingTouchModifier::new)));

    public static final TagKey<Item> SMELTABLE = TagKey.create(Registries.ITEM, RelicForge.id("smelting_touch"));

    public SmeltingTouchModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (!context.hasParam(LootContextParams.BLOCK_STATE)) return loot;
        if (!(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof Player player)) return loot;
        if (!Loadouts.of(player).has("smelting_touch")) return loot;
        ServerLevel level = context.getLevel();
        ObjectArrayList<ItemStack> out = new ObjectArrayList<>(loot.size());
        float xp = 0;
        for (ItemStack stack : loot) {
            if (!stack.is(SMELTABLE)) {
                out.add(stack);
                continue;
            }
            Optional<SmeltingRecipe> recipe = level.getRecipeManager()
                    .getRecipeFor(RecipeType.SMELTING, new SimpleContainer(stack), level);
            if (recipe.isEmpty()) {
                out.add(stack);
                continue;
            }
            ItemStack result = recipe.get().getResultItem(level.registryAccess());
            if (result.isEmpty()) {
                out.add(stack);
                continue;
            }
            ItemStack smelted = result.copy();
            smelted.setCount(Math.min(smelted.getMaxStackSize(), result.getCount() * stack.getCount()));
            out.add(smelted);
            xp += recipe.get().getExperience() * stack.getCount();
        }
        Vec3 origin = context.getParamOrNull(LootContextParams.ORIGIN);
        int whole = (int) xp;
        if (level.getRandom().nextFloat() < xp - whole) whole++; // the furnace's way with fractions
        if (whole > 0 && origin != null) ExperienceOrb.award(level, origin, whole);
        return out;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
