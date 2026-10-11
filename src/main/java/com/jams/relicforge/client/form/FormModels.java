package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The look of a form written as data (rf252, core.conjure.FormSpec "model"). Every model under
 * {@code models/item/conjured_form/} in any namespace is baked as an extra model, and each conjured item's model is
 * wrapped so a stack whose relic has such a form draws that form's model instead of the built-in one it's made like:
 * in the hand, in the inventory, thrown and set on the ground. A form whose model isn't there keeps its look's.
 */
public final class FormModels {
    private FormModels() {}

    private static final String DIR = "models/" + FormSpec.MODEL_DIR;
    /** The baked form models, by model id ({@code relicforge:item/conjured_form/nodachi}). */
    private static final Map<ResourceLocation, BakedModel> OWN = new HashMap<>();

    /** ModelEvent.RegisterAdditional: every model a pack ships under conjured_form/. */
    public static void register(ModelEvent.RegisterAdditional event) {
        var found = Minecraft.getInstance().getResourceManager().listResources(DIR.substring(0, DIR.length() - 1),
                rl -> rl.getPath().endsWith(".json"));
        for (ResourceLocation file : found.keySet()) event.register(modelId(file));
    }

    /** {@code ns:models/item/conjured_form/x.json} to {@code ns:item/conjured_form/x}. */
    static ResourceLocation modelId(ResourceLocation file) {
        String path = file.getPath();
        return new ResourceLocation(file.getNamespace(), path.substring("models/".length(), path.length() - ".json".length()));
    }

    /** ModelEvent.ModifyBakingResult: keeps the baked form models and wraps every conjured item's. */
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        OWN.clear();
        Map<ResourceLocation, BakedModel> models = event.getModels();
        BakedModel missing = models.get(net.minecraft.client.resources.model.ModelBakery.MISSING_MODEL_LOCATION);
        for (Map.Entry<ResourceLocation, BakedModel> e : models.entrySet()) {
            ResourceLocation id = e.getKey();
            if (!(id instanceof ModelResourceLocation) && id.getPath().startsWith(FormSpec.MODEL_DIR) && e.getValue() != missing) {
                OWN.put(id, e.getValue());
            }
        }
        for (var item : ModItems.CONJURED.values()) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item.get());
            if (key == null) continue;
            ModelResourceLocation mrl = new ModelResourceLocation(key, "inventory");
            BakedModel model = models.get(mrl);
            if (model != null) models.put(mrl, new Wrapped(model));
        }
    }

    /** The model a form written as data is drawn with, or null when it has none of its own (or is built in). */
    @Nullable
    public static BakedModel of(String form) {
        String id = FormSpec.modelOf(RelicContent.pool(), form);
        if (id.isEmpty()) return null;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? null : OWN.get(rl);
    }

    /** {@code form}'s own model with the given suffix (a bear trap's "_sprung"), or null. */
    @Nullable
    public static BakedModel of(String form, String suffix) {
        String id = FormSpec.modelOf(RelicContent.pool(), form);
        ResourceLocation rl = id.isEmpty() ? null : ResourceLocation.tryParse(id + suffix);
        return rl == null ? null : OWN.get(rl);
    }

    /** A conjured item's model that hands over to the relic's own form model when it has one. */
    private static final class Wrapped extends BakedModelWrapper<BakedModel> {
        private final ItemOverrides overrides;

        Wrapped(BakedModel original) {
            super(original);
            ItemOverrides inner = original.getOverrides();
            this.overrides = new ItemOverrides() {
                @Nullable
                @Override
                public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                    BakedModel own = ConjuredItem.genome(stack).map(g -> g.hasForm() ? FormModels.of(g.form()) : null).orElse(null);
                    if (own != null) return own.getOverrides().resolve(own, stack, level, entity, seed);
                    return inner.resolve(original, stack, level, entity, seed);
                }
            };
        }

        @Override
        public ItemOverrides getOverrides() {
            return overrides;
        }
    }
}
