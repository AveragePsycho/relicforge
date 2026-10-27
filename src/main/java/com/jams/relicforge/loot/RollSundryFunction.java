package com.jams.relicforge.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModLootModifiers;
import com.jams.relicforge.sundry.SundryNbt;
import com.jams.relicforge.sundry.Sundries;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * {@code relicforge:roll_sundry} (design v2.1): turns the entry's item into a freshly rolled sundry.
 * <pre>
 * {"function": "relicforge:roll_sundry", "rarities": {"rare": 3, "fabled": 1}, "where": "hotel"}
 * </pre>
 * "rarities" are weights (default: common); "where" (a Backrooms level: "hotel") lets that level's set pieces turn up among the rolls ("" or
 * left out: the level the loot is rolled in).
 */
public class RollSundryFunction extends LootItemConditionalFunction {
    private final Map<Rarity, Integer> rarities;
    private final String where;

    RollSundryFunction(LootItemCondition[] conditions, Map<Rarity, Integer> rarities, String where) {
        super(conditions);
        this.rarities = rarities;
        this.where = where;
    }

    @Override
    public LootItemFunctionType getType() {
        return ModLootModifiers.ROLL_SUNDRY.get();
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
        String at = where.isEmpty() ? com.jams.relicforge.sundry.Sundries.where(context.getLevel()) : where;
        return SundryNbt.toStack(Sundries.found(rarity, context.getRandom().nextLong(), Set.of(), Quality.PLAIN, at));
    }

    public static class Serializer extends LootItemConditionalFunction.Serializer<RollSundryFunction> {
        @Override
        public void serialize(JsonObject json, RollSundryFunction f, JsonSerializationContext ctx) {
            super.serialize(json, f, ctx);
            JsonObject r = new JsonObject();
            f.rarities.forEach((k, v) -> r.addProperty(k.id(), v));
            json.add("rarities", r);
            if (!f.where.isEmpty()) json.addProperty("where", f.where);
        }

        @Override
        public RollSundryFunction deserialize(JsonObject json, JsonDeserializationContext ctx, LootItemCondition[] conditions) {
            Map<Rarity, Integer> rarities = new EnumMap<>(Rarity.class);
            if (json.has("rarities")) {
                JsonObject r = GsonHelper.getAsJsonObject(json, "rarities");
                for (String k : r.keySet()) rarities.put(Rarity.byId(k), GsonHelper.getAsInt(r, k));
            }
            return new RollSundryFunction(conditions, rarities, GsonHelper.getAsString(json, "where", ""));
        }
    }
}
