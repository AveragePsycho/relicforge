package com.jams.relicforge.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.artifact.ArtifactGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModLootModifiers;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * {@code relicforge:roll_artifact}: turns the entry's item into a freshly rolled artifact. For loot
 * tables (the Mutant's, or any pack's chests):
 * <pre>
 * {"function": "relicforge:roll_artifact", "source": "mutant", "rarities": {"uncommon": 3, "rare": 5, "fabled": 2}}
 * </pre>
 * "source" is where it turned up (bearer, facsimile, mutant, forge: what it can be made of);
 * "rarities" are weights (default: common).
 */
public class RollArtifactFunction extends LootItemConditionalFunction {
    private final ArtifactGenerator.Source source;
    private final Map<Rarity, Integer> rarities;

    RollArtifactFunction(LootItemCondition[] conditions, ArtifactGenerator.Source source, Map<Rarity, Integer> rarities) {
        super(conditions);
        this.source = source;
        this.rarities = rarities;
    }

    @Override
    public LootItemFunctionType getType() {
        return ModLootModifiers.ROLL_ARTIFACT.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        int total = 0;
        for (int w : rarities.values()) total += Math.max(0, w);
        Rarity rarity = Rarity.COMMON;
        if (total > 0) {
            int roll = context.getRandom().nextInt(total);
            for (Map.Entry<Rarity, Integer> e : rarities.entrySet()) {
                roll -= Math.max(0, e.getValue());
                if (roll < 0) {
                    rarity = e.getKey();
                    break;
                }
            }
        }
        return RelicContent.artifactGenerator().generate(context.getRandom().nextLong(), ArtifactGenerator.Request.of(rarity, source))
                .map(ArtifactNbt::toStack).orElse(ItemStack.EMPTY);
    }

    public static class Serializer extends LootItemConditionalFunction.Serializer<RollArtifactFunction> {
        @Override
        public void serialize(JsonObject json, RollArtifactFunction f, JsonSerializationContext ctx) {
            super.serialize(json, f, ctx);
            json.addProperty("source", f.source.id());
            JsonObject r = new JsonObject();
            f.rarities.forEach((k, v) -> r.addProperty(k.id(), v));
            json.add("rarities", r);
        }

        @Override
        public RollArtifactFunction deserialize(JsonObject json, JsonDeserializationContext ctx, LootItemCondition[] conditions) {
            ArtifactGenerator.Source source = ArtifactGenerator.Source.valueOf(
                    GsonHelper.getAsString(json, "source", "forge").toUpperCase(Locale.ROOT));
            Map<Rarity, Integer> rarities = new EnumMap<>(Rarity.class);
            if (json.has("rarities")) {
                JsonObject r = GsonHelper.getAsJsonObject(json, "rarities");
                for (String k : r.keySet()) rarities.put(Rarity.byId(k), GsonHelper.getAsInt(r, k));
            }
            return new RollArtifactFunction(conditions, source, rarities);
        }
    }
}
