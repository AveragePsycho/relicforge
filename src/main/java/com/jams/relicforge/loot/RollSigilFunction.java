package com.jams.relicforge.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.registry.ModLootModifiers;
import com.jams.relicforge.sigil.SigilDrops;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.EnumMap;
import java.util.Map;

/**
 * {@code relicforge:roll_sigil} (rf269): turns the entry's item into a freshly rolled sigil stone.
 * <pre>
 * {"function": "relicforge:roll_sigil", "rarities": {"fabled": 3, "mythic": 1}, "blighted": true, "kind": "boots"}
 * </pre>
 * "rarities" are weights (default: rare); "blighted" rolls only Blighted stones (Fabled and up; the Annex's); "kind"
 * only sigils that set into that artifact kind.
 */
public class RollSigilFunction extends LootItemConditionalFunction {
    private final Map<Rarity, Integer> rarities;
    private final boolean blighted;
    private final ArtifactKind kind;

    RollSigilFunction(LootItemCondition[] conditions, Map<Rarity, Integer> rarities, boolean blighted, ArtifactKind kind) {
        super(conditions);
        this.rarities = rarities;
        this.blighted = blighted;
        this.kind = kind;
    }

    @Override
    public LootItemFunctionType getType() {
        return ModLootModifiers.ROLL_SIGIL.get();
    }

    @Override
    protected ItemStack run(ItemStack stack, LootContext context) {
        int total = 0;
        for (int w : rarities.values()) total += Math.max(0, w);
        Rarity rarity = Rarity.RARE;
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
        Sigils.Request req = blighted ? Sigils.Request.blighted(rarity) : Sigils.Request.of(rarity);
        if (kind != null) req = req.kind(kind);
        return SigilDrops.roll(context.getRandom().nextLong(), req);
    }

    public static class Serializer extends LootItemConditionalFunction.Serializer<RollSigilFunction> {
        @Override
        public void serialize(JsonObject json, RollSigilFunction f, JsonSerializationContext ctx) {
            super.serialize(json, f, ctx);
            JsonObject r = new JsonObject();
            f.rarities.forEach((k, v) -> r.addProperty(k.id(), v));
            json.add("rarities", r);
            if (f.blighted) json.addProperty("blighted", true);
            if (f.kind != null) json.addProperty("kind", f.kind.id());
        }

        @Override
        public RollSigilFunction deserialize(JsonObject json, JsonDeserializationContext ctx, LootItemCondition[] conditions) {
            Map<Rarity, Integer> rarities = new EnumMap<>(Rarity.class);
            if (json.has("rarities")) {
                JsonObject r = GsonHelper.getAsJsonObject(json, "rarities");
                for (String k : r.keySet()) rarities.put(Rarity.byId(k), GsonHelper.getAsInt(r, k));
            }
            ArtifactKind kind = json.has("kind") ? ArtifactKind.byId(GsonHelper.getAsString(json, "kind")) : null;
            return new RollSigilFunction(conditions, rarities, GsonHelper.getAsBoolean(json, "blighted", false), kind);
        }
    }
}
