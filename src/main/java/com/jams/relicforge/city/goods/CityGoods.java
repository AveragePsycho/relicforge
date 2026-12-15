package com.jams.relicforge.city.goods;

import com.jams.relicforge.city.goods.GoodsFoodItem.Extra;
import com.jams.relicforge.city.goods.GoodsMedicineItem.Kind;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Ground Zero city goods (zombie outbreak thread D, approved by Jams 2026-12-15, D1-D6): ten foods, ten medicines and
 * eight salvage pieces, found in the cities' chests (data/relicforge/loot_tables/chests/city/). Models come from
 * tools/gen_city_goods.py. Rules kept: no words or brands on labels, no electronics, the first aid cross is white on
 * green.
 */
public final class CityGoods {
    private CityGoods() {}

    /** A tin's spoilage: "Bloated" on the stack. The domed lid (model predicate relicforge:bloated) is the only tell. */
    public static final String BLOATED = "Bloated";
    /** The chance a bloated tin brings food poisoning (Hunger II for 30 s, Nausea for 10 s). */
    public static final float BLOATED_SICK = 0.6f;
    /** Tins that can come bloated. */
    public static final List<String> TINS = List.of("tinned_beans", "tinned_peaches", "sardine_tin");

    private static final Map<String, RegistryObject<Item>> ALL = new LinkedHashMap<>();

    /** Registers every good on {@code items}, food, then medicine, then salvage. */
    public static Map<String, RegistryObject<Item>> register(DeferredRegister<Item> items) {
        // Food: nutrition and saturation modifier as vanilla's (bread is 5 / 0.6); 32 ticks is the usual time to eat.
        food(items, "tinned_beans", 16, 4, 0.4f, 32, Extra.NONE);
        food(items, "warmed_beans", 16, 7, 0.7f, 32, Extra.NONE);
        food(items, "tinned_peaches", 16, 5, 0.5f, 16, Extra.NONE);
        food(items, "sardine_tin", 16, 5, 0.8f, 32, Extra.NONE);
        food(items, "ration_bar", 16, 8, 0.9f, 50, Extra.NONE);
        food(items, "cracker_sleeve", 64, 3, 0.3f, 16, Extra.NONE);
        put(items, "preserve_jar", () -> new GoodsFoodItem(new Item.Properties().stacksTo(16), 6, 0.6f, 32, false, true, Extra.NONE));
        put(items, "bottled_water", () -> new GoodsFoodItem(new Item.Properties().stacksTo(16), 1, 0.1f, 32, true, false, Extra.WATER));
        food(items, "chocolate_bar", 16, 3, 0.3f, 32, Extra.CHOCOLATE);
        food(items, "noodle_brick", 16, 4, 0.3f, 32, Extra.NONE);
        // Medicine.
        medicine(items, "rag_strip", 16, Kind.RAG);
        medicine(items, "bandage_roll", 8, Kind.BANDAGE);
        medicine(items, "field_dressing", 4, Kind.FIELD_DRESSING);
        medicine(items, "antiseptic", 1, Kind.ANTISEPTIC);
        medicine(items, "painkillers", 1, Kind.PAINKILLERS);
        medicine(items, "antifungal_capsules", 1, Kind.ANTIFUNGAL);
        medicine(items, "charcoal_tablets", 1, Kind.CHARCOAL);
        medicine(items, "suture_kit", 1, Kind.SUTURE);
        medicine(items, "serum_syringe", 1, Kind.SERUM);
        put(items, "first_aid_tin", () -> new FirstAidTinItem(new Item.Properties().stacksTo(1)));
        // Salvage: what it stands in for lives with the systems that take it (workshop.Kilns, BenchCraft, FittingService).
        plain(items, "cloth_scraps", 64);
        plain(items, "scrap_metal", 64);
        plain(items, "copper_wire", 64);
        plain(items, "clockwork_salvage", 64);
        put(items, "duct_tape", () -> new DuctTapeItem(new Item.Properties().stacksTo(1)));
        plain(items, "rubber_tubing", 64);
        put(items, "lamp_oil", () -> new LampOilItem(new Item.Properties().stacksTo(16)));
        plain(items, "box_of_nails", 16);
        return Collections.unmodifiableMap(ALL);
    }

    private static void food(DeferredRegister<Item> items, String id, int stack, int nutrition, float sat, int ticks, Extra extra) {
        put(items, id, () -> new GoodsFoodItem(new Item.Properties().stacksTo(stack), nutrition, sat, ticks, false, false, extra));
    }

    private static void medicine(DeferredRegister<Item> items, String id, int stack, Kind kind) {
        put(items, id, () -> new GoodsMedicineItem(new Item.Properties().stacksTo(stack), kind));
    }

    private static void plain(DeferredRegister<Item> items, String id, int stack) {
        put(items, id, () -> new Item(new Item.Properties().stacksTo(stack)));
    }

    private static void put(DeferredRegister<Item> items, String id, Supplier<Item> make) {
        ALL.put(id, items.register(id, make));
    }

    /** A registered good by id. */
    public static Item item(String id) {
        return ALL.get(id).get();
    }

    public static boolean is(ItemStack s, String id) {
        RegistryObject<Item> r = ALL.get(id);
        return r != null && !s.isEmpty() && s.getItem() == r.get();
    }

    public static boolean bloated(ItemStack s) {
        return s.hasTag() && s.getTag().getBoolean(BLOATED);
    }
}
