package com.jams.relicforge.compat.create;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.alchemy.Lab;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.alchemy.BrewState;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Reagent;
import com.jams.relicforge.core.rune.works.WorksRules;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.rune.WorksFluids;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * Mixer brews (Create integration, design C8 A): a Mechanical Mixer over a heated Basin brews from the reagents in it as
 * a Crude Runeworks Cauldron does: no minigames (a plain result), toxicity rolled as the lab rolls it. Water in the
 * Basin is the base when no reagent is one. The brew comes out as brew fluid (250 mB a flask), which Create pipes,
 * Spouts and Couplings carry like any fluid.
 *
 * <p>Worked by {@code mixin/compat/CreateBasinBrewMixin} for the one recipe {@link #RECIPE}
 * ({@code recipes/compat/create/mixing/brew.json}, which has no ingredients and no results of its own: if the mixin
 * ever failed to apply, that recipe would make nothing).
 */
public final class CreateBrews {
    private CreateBrews() {}

    public static final ResourceLocation RECIPE = RelicForge.id("compat/create/mixing/brew");
    private static final RandomSource RNG = RandomSource.create();

    /** Brews from what's in {@code basin}; with {@code test}, only whether it could. */
    public static boolean brew(BasinBlockEntity basin, boolean test) {
        Level level = basin.getLevel();
        if (level == null || level.isClientSide) return false;
        if (!BasinBlockEntity.getHeatLevelOf(level.getBlockState(basin.getBlockPos().below())).isAtLeast(BlazeBurnerBlock.HeatLevel.KINDLED))
            return false;
        IItemHandler items = basin.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        IFluidHandler fluids = basin.getCapability(ForgeCapabilities.FLUID_HANDLER).orElse(null);
        if (items == null || fluids == null) return false;

        List<BrewPlan.Input> inputs = new ArrayList<>();
        boolean base = false;
        for (int slot = 0; slot < items.getSlots(); slot++) {
            ItemStack s = items.getStackInSlot(slot);
            Reagent r = s.isEmpty() ? null : Lab.reagent(s).orElse(null);
            if (r == null) continue;
            base |= r.isBase();
            inputs.add(new BrewPlan.Input(r, s.getCount()));
        }
        if (!base && water(fluids)) {
            Reagent water = RelicContent.reagents().forItem("minecraft:water_bucket");
            if (water != null) inputs.add(new BrewPlan.Input(water, 1));
        }
        WorkshopTier tier = WorkshopTier.values()[0];
        BrewPlan plan = BrewPlan.of(inputs, WorksRules.CAULDRON_FLASKS[0], tier);
        if (!plan.ok()) return false;

        BrewState state = BrewState.of(plan, tier, RNG.nextLong());
        state.skipped = true;
        FluidStack made = WorksFluids.brew(Brewing.finish(state), Brewing.flasks(state) * WorksRules.FLASK_MB);
        List<ItemStack> left = new ArrayList<>();
        for (BrewPlan.Use use : plan.uses()) {
            if (use.reagent().isBase() && !base) continue; // the Basin's water, which stays
            for (int slot = 0; slot < items.getSlots(); slot++) {
                ItemStack s = items.getStackInSlot(slot);
                Reagent r = s.isEmpty() ? null : Lab.reagent(s).orElse(null);
                if (r == null || !r.id().equals(use.reagent().id())) continue;
                ItemStack back = s.copyWithCount(1).getCraftingRemainingItem();
                for (int k = 0; k < Math.min(use.count(), s.getCount()); k++) if (!back.isEmpty()) left.add(back.copy());
                break;
            }
        }
        if (!basin.acceptOutputs(left, List.of(made), true)) return false;
        if (test) return true;
        for (BrewPlan.Use use : plan.uses()) {
            if (use.reagent().isBase() && !base) continue;
            int need = use.count();
            for (int slot = 0; slot < items.getSlots() && need > 0; slot++) {
                ItemStack s = items.getStackInSlot(slot);
                Reagent r = s.isEmpty() ? null : Lab.reagent(s).orElse(null);
                if (r == null || !r.id().equals(use.reagent().id())) continue;
                need -= items.extractItem(slot, need, false).getCount();
            }
        }
        return basin.acceptOutputs(left, List.of(made), false);
    }

    private static boolean water(IFluidHandler fluids) {
        for (int t = 0; t < fluids.getTanks(); t++) {
            FluidStack f = fluids.getFluidInTank(t);
            if (f.getFluid().isSame(Fluids.WATER) && f.getAmount() >= 1000) return true;
        }
        return false;
    }
}
