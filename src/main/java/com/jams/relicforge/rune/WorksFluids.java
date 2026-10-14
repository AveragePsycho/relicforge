package com.jams.relicforge.rune;

import com.jams.relicforge.alchemy.BrewNbt;
import com.jams.relicforge.alchemy.BrewText;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.registry.ModFluids;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Optional;

/**
 * Runeworks' fluids as stacks (step 3): molten metal knows its metal (the smelted item's id, as grit does), a brew
 * fluid carries its potion. Any other fluid (water, lava, other mods') goes through troughs and tanks as it is.
 */
public final class WorksFluids {
    private WorksFluids() {}

    public static final String SOURCE = "Source";

    public static FluidStack molten(String source, int mb) {
        FluidStack s = new FluidStack(ModFluids.MOLTEN_METAL.get(), mb);
        s.getOrCreateTag().putString(SOURCE, source);
        return s;
    }

    public static FluidStack brew(Brew brew, int mb) {
        FluidStack s = new FluidStack(ModFluids.BREW.get(), mb);
        s.getOrCreateTag().put(BrewNbt.KEY, BrewNbt.write(brew));
        return s;
    }

    /** How many times a brew has been through a Still (rf353: a stilled brew's flask steers an Etcher harder). */
    public static int stilled(FluidStack s) {
        return s.getTag() == null ? 0 : s.getTag().getInt(WorksGear.STILLED);
    }

    public static FluidStack stilled(FluidStack s, int times) {
        if (times > 0) s.getOrCreateTag().putInt(WorksGear.STILLED, times);
        return s;
    }

    /** A flask cast from {@code from}, marked with how many times its brew was stilled. */
    public static net.minecraft.world.item.ItemStack stilledFlask(net.minecraft.world.item.ItemStack flask, FluidStack from) {
        int times = stilled(from);
        if (times > 0) flask.getOrCreateTag().putInt(WorksGear.STILLED, times);
        return flask;
    }

    public static boolean isMolten(FluidStack s) {
        return !s.isEmpty() && s.getFluid().isSame(ModFluids.MOLTEN_METAL.get());
    }

    public static boolean isBrew(FluidStack s) {
        return !s.isEmpty() && s.getFluid().isSame(ModFluids.BREW.get());
    }

    /** A molten metal's metal (the smelted item's id), or null. */
    public static String source(FluidStack s) {
        if (!isMolten(s) || s.getTag() == null) return null;
        String id = s.getTag().getString(SOURCE);
        return id.isEmpty() ? null : id;
    }

    public static Item sourceItem(FluidStack s) {
        String id = source(s);
        ResourceLocation rl = id == null ? null : ResourceLocation.tryParse(id);
        Item item = rl == null ? null : ForgeRegistries.ITEMS.getValue(rl);
        return item == null || item == Items.AIR ? null : item;
    }

    public static Optional<Brew> brewOf(FluidStack s) {
        if (!isBrew(s) || s.getTag() == null) return Optional.empty();
        CompoundTag t = s.getTag().getCompound(BrewNbt.KEY);
        return BrewNbt.read(t);
    }

    /** "Molten Iron Ingot", the brew's own name, or the fluid's. */
    public static Component name(FluidStack s) {
        if (isMolten(s)) {
            Item item = sourceItem(s);
            return Component.translatable("fluid.relicforge.molten_metal", item == null ? Component.literal("?") : item.getDescription());
        }
        if (isBrew(s)) return brewOf(s).map(BrewText::name).orElse(Component.translatable("fluid.relicforge.brew"));
        return Component.translatable(s.getFluid().getFluidType().getDescriptionId(s));
    }

    /** The lang key and argument a slate shows for a fluid (the client translates). */
    static java.util.Map<String, Object> panelName(FluidStack s) {
        if (isMolten(s)) {
            Item item = sourceItem(s);
            return com.jams.relicforge.core.ui.panel.Txt.of("fluid.relicforge.molten_metal",
                    item == null ? com.jams.relicforge.core.ui.panel.Txt.lit("?") : com.jams.relicforge.core.ui.panel.Txt.of(item.getDescriptionId()));
        }
        if (isBrew(s)) {
            return brewOf(s).map(b -> com.jams.relicforge.core.ui.panel.Txt.lit(BrewText.name(b).getString()))
                    .orElse(com.jams.relicforge.core.ui.panel.Txt.of("fluid.relicforge.brew"));
        }
        return com.jams.relicforge.core.ui.panel.Txt.of(s.getFluid().getFluidType().getDescriptionId(s));
    }

    /** Whether two stacks are the same fluid (NBT and all), so one can be added to the other. */
    public static boolean same(FluidStack a, FluidStack b) {
        return a.isEmpty() || b.isEmpty() || a.isFluidEqual(b);
    }
}
