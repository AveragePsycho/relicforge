package com.jams.relicforge.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.jams.relicforge.core.assembly.Family;
import com.jams.relicforge.registry.ModLootModifiers;
import com.jams.relicforge.workshop.Components;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * {@code relicforge:scavenged_part} (outbreak thread D, D5 A): turns the entry's item into a rolled scavenged component
 * (rusted iron, one groove: workshop.Components#scavenged), only parts of one family if "family" is given.
 * <pre>
 * {"function": "relicforge:scavenged_part", "family": "lockwork"}
 * </pre>
 */
public class ScavengedPartFunction extends LootItemConditionalFunction {
    @Nullable
    private final Family family;

    ScavengedPartFunction(LootItemCondition[] conditions, @Nullable Family family) {
        super(conditions);
        this.family = family;
    }

    @Override
    public LootItemFunctionType getType() {
        return ModLootModifiers.SCAVENGED_PART.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        return Components.scavenged(context.getRandom().nextLong(), family);
    }

    public static class Serializer extends LootItemConditionalFunction.Serializer<ScavengedPartFunction> {
        @Override
        public void serialize(JsonObject json, ScavengedPartFunction f, JsonSerializationContext ctx) {
            super.serialize(json, f, ctx);
            if (f.family != null) json.addProperty("family", f.family.name().toLowerCase(Locale.ROOT));
        }

        @Override
        public ScavengedPartFunction deserialize(JsonObject json, JsonDeserializationContext ctx, LootItemCondition[] conditions) {
            String fam = GsonHelper.getAsString(json, "family", "");
            return new ScavengedPartFunction(conditions, fam.isEmpty() ? null : Family.valueOf(fam.toUpperCase(Locale.ROOT)));
        }
    }
}
