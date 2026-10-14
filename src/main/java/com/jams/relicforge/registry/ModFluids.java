package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;

/**
 * Runeworks' own fluids (step 3): molten metal, which remembers its metal the way grit does (NBT "Source", the
 * smelted item's id), and brew, which carries a whole potion (NBT "Brew"). Neither has a block or a bucket: they
 * live in module tanks, troughs and other mods' tanks, and are tinted from their NBT.
 */
public final class ModFluids {
    private ModFluids() {}

    public static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, RelicForge.MODID);
    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, RelicForge.MODID);

    public static final RegistryObject<FluidType> MOLTEN_METAL_TYPE = TYPES.register("molten_metal", () -> new Tinted(
            FluidType.Properties.create().descriptionId("fluid.relicforge.molten_metal").density(3000).viscosity(6000).temperature(1300).lightLevel(12)));
    public static final RegistryObject<FluidType> BREW_TYPE = TYPES.register("brew", () -> new Tinted(
            FluidType.Properties.create().descriptionId("fluid.relicforge.brew")));

    public static final RegistryObject<ForgeFlowingFluid.Source> MOLTEN_METAL = FLUIDS.register("molten_metal",
            () -> new ForgeFlowingFluid.Source(moltenProps()));
    public static final RegistryObject<ForgeFlowingFluid.Flowing> MOLTEN_METAL_FLOWING = FLUIDS.register("flowing_molten_metal",
            () -> new ForgeFlowingFluid.Flowing(moltenProps()));
    public static final RegistryObject<ForgeFlowingFluid.Source> BREW = FLUIDS.register("brew",
            () -> new ForgeFlowingFluid.Source(brewProps()));
    public static final RegistryObject<ForgeFlowingFluid.Flowing> BREW_FLOWING = FLUIDS.register("flowing_brew",
            () -> new ForgeFlowingFluid.Flowing(brewProps()));

    private static ForgeFlowingFluid.Properties moltenProps() {
        return new ForgeFlowingFluid.Properties(MOLTEN_METAL_TYPE, MOLTEN_METAL, MOLTEN_METAL_FLOWING);
    }

    private static ForgeFlowingFluid.Properties brewProps() {
        return new ForgeFlowingFluid.Properties(BREW_TYPE, BREW, BREW_FLOWING);
    }

    /** A fluid type named and tinted from its stack's NBT (WorksFluids). */
    static final class Tinted extends FluidType {
        Tinted(Properties props) {
            super(props);
        }

        @Override
        public net.minecraft.network.chat.Component getDescription(FluidStack stack) {
            return com.jams.relicforge.rune.WorksFluids.name(stack);
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new IClientFluidTypeExtensions() {
                // Water's grey texture takes any tint; molten metal is the metal's colour run hot (WorksColours).
                private final ResourceLocation still = new ResourceLocation("minecraft:block/water_still");
                private final ResourceLocation flow = new ResourceLocation("minecraft:block/water_flow");

                @Override
                public ResourceLocation getStillTexture() {
                    return still;
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return flow;
                }

                @Override
                public int getTintColor(FluidStack stack) {
                    return 0xFF000000 | com.jams.relicforge.client.WorksColours.of(stack);
                }
            });
        }
    }
}
