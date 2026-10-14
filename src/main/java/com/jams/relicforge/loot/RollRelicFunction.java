package com.jams.relicforge.loot;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.registry.ModLootModifiers;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * {@code relicforge:roll_relic} (rf364): the relic twin of {@code roll_artifact}. Turns the entry's item into a freshly
 * rolled relic, for a mod's or pack's own loot tables:
 * <pre>
 * {"type": "minecraft:item", "name": "relicforge:relic",
 *  "functions": [{"function": "relicforge:roll_relic", "rarities": {"uncommon": 3, "rare": 1}, "affinity": ["element:fire"]}]}
 * </pre>
 * "rarities" are weights (default: common); Mythic is never rolled. "affinity" leans what it rolls, like a mob's.
 */
public class RollRelicFunction extends LootItemConditionalFunction {
    private final Map<Rarity, Integer> rarities;
    private final Set<String> affinity;

    RollRelicFunction(LootItemCondition[] conditions, Map<Rarity, Integer> rarities, Set<String> affinity) {
        super(conditions);
        this.rarities = rarities;
        this.affinity = affinity;
    }

    @Override
    public LootItemFunctionType getType() {
        return ModLootModifiers.ROLL_RELIC.get();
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
        return RelicNbt.toStack(RelicContent.generator().generate(rarity, context.getRandom().nextLong(), affinity));
    }

    public static class Serializer extends LootItemConditionalFunction.Serializer<RollRelicFunction> {
        @Override
        public void serialize(JsonObject json, RollRelicFunction f, JsonSerializationContext ctx) {
            super.serialize(json, f, ctx);
            JsonObject r = new JsonObject();
            f.rarities.forEach((k, v) -> r.addProperty(k.id(), v));
            json.add("rarities", r);
            JsonArray a = new JsonArray();
            f.affinity.forEach(a::add);
            json.add("affinity", a);
        }

        @Override
        public RollRelicFunction deserialize(JsonObject json, JsonDeserializationContext ctx, LootItemCondition[] conditions) {
            Map<Rarity, Integer> rarities = new EnumMap<>(Rarity.class);
            if (json.has("rarities")) {
                JsonObject r = GsonHelper.getAsJsonObject(json, "rarities");
                for (String k : r.keySet()) {
                    Rarity rarity = Rarity.byId(k);
                    if (rarity != Rarity.MYTHIC) rarities.put(rarity, GsonHelper.getAsInt(r, k));
                }
            }
            Set<String> affinity = new TreeSet<>();
            if (json.has("affinity")) {
                for (var e : GsonHelper.getAsJsonArray(json, "affinity")) affinity.add(e.getAsString());
            }
            return new RollRelicFunction(conditions, rarities, affinity);
        }
    }
}
