package com.jams.relicforge.city;

import com.google.common.base.Suppliers;
import com.jams.relicforge.core.city.LootRoutes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.function.Supplier;

/**
 * The loot hook for outbreak cities (zombie outbreak brief C): a city container's table also rolls one of ours, routed
 * by the {@code tables} map in {@code data/relicforge/loot_modifiers/city_loot.json} ({@link LootRoutes}): by default
 * {@code groundzero:chests/<kind>} rolls {@code relicforge:chests/city/<kind>}, one table per chest kind (home, shop,
 * office, penthouse, garage, industrial, hospital, military, metro, sewer). The survival goods thread fills those tables;
 * an empty or missing one adds nothing. Nothing of Ground Zero's own tables is copied or changed: its rolls stand and
 * ours are added to them.
 *
 * <p>Order against Ground Zero's own {@code groundzero:category_loot} (checked in 1.4.0): it only drops the items its
 * own table rolls by default when an admin has customized that chest kind, so our items always survive; if it runs
 * after us, its loot sliders scale our stacks too (food by its food slider, tools by gear, the rest by materials),
 * which is the behaviour a server owner tuning those sliders would expect.
 */
public class CityLootModifier extends LootModifier {
    public static final Supplier<Codec<CityLootModifier>> CODEC = Suppliers.memoize(() -> RecordCodecBuilder.create(inst ->
            codecStart(inst).and(Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("tables").forGetter(m -> m.tables))
                    .apply(inst, CityLootModifier::new)));

    final Map<String, String> tables;

    public CityLootModifier(LootItemCondition[] conditions, Map<String, String> tables) {
        super(conditions);
        this.tables = Map.copyOf(tables);
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        String route = LootRoutes.route(tables, context.getQueriedLootTableId().toString());
        if (route == null) return loot;
        ResourceLocation id = ResourceLocation.tryParse(route);
        if (id == null) return loot;
        LootTable ours = context.getResolver().getLootTable(id);
        if (ours == null || ours == LootTable.EMPTY) return loot;
        LootContext.VisitedEntry<LootTable> visit = LootContext.createVisitedEntry(ours);
        if (!context.pushVisitedElement(visit)) return loot;
        try {
            ours.getRandomItemsRaw(context, loot::add);
        } finally {
            context.popVisitedElement(visit);
        }
        return loot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC.get();
    }
}
