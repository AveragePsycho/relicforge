package com.jams.relicforge.plenum;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Supplier;

/** The Plenum's blocks, items and worldgen (Nether expansion, step 1), in their own registers so threads don't collide. */
public final class PlenumRegistry {
    private PlenumRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);
    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, RelicForge.MODID);

    private static BlockBehaviour.Properties steel(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(6f, 12f).sound(SoundType.NETHERITE_BLOCK).requiresCorrectToolForDrops();
    }

    /** A Main's shell. */
    public static final RegistryObject<Block> PLATE = BLOCKS.register("mainsteel_plate", () -> new Block(steel(MapColor.COLOR_GRAY)));
    /** The brass band round the shell every 8 blocks, and a junction's edges. */
    public static final RegistryObject<Block> BAND = BLOCKS.register("mainsteel_band", () -> new Block(steel(MapColor.GOLD)));
    /** The lit seam down a Main's floor. */
    public static final RegistryObject<Block> SEAM = BLOCKS.register("heat_seam", () -> new Block(steel(MapColor.COLOR_ORANGE).lightLevel(s -> 11)));
    public static final RegistryObject<MainHatchBlock> HATCH = BLOCKS.register("main_hatch",
            () -> new MainHatchBlock(steel(MapColor.COLOR_GRAY).noOcclusion().isValidSpawn((s, l, p, e) -> false)));
    public static final RegistryObject<MainGaugeBlock> GAUGE = BLOCKS.register("main_gauge", () -> new MainGaugeBlock(steel(MapColor.COLOR_GRAY)));

    private static final List<RegistryObject<? extends Block>> ALL = List.of(PLATE, BAND, SEAM, HATCH, GAUGE);

    static {
        for (RegistryObject<? extends Block> b : ALL) {
            Supplier<Item> item = () -> new BlockItem(b.get(), new Item.Properties());
            ITEMS.register(b.getId().getPath(), item);
        }
    }

    public static final RegistryObject<MainsFeature> MAINS = FEATURES.register("mains", MainsFeature::new);

    /** Called from mod construction. */
    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        FEATURES.register(modBus);
        modBus.addListener(PlenumRegistry::tabs);
        com.jams.relicforge.interstice.IntersticeArrivals.MAIN_FINDER = MainsBuild::arrival;
    }

    private static void tabs(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != com.jams.relicforge.registry.ModCreativeTabs.RELICS.getKey()) return;
        for (RegistryObject<? extends Block> b : ALL) event.accept(b.get());
    }
}
