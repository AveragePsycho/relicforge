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
    public static final DeferredRegister<net.minecraft.sounds.SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RelicForge.MODID);

    /** Step 2's sounds (tools/gen_plenum_sounds.py): the plant drone near Mains, and a Blowdown's burst, whistles and jets. */
    public static final RegistryObject<net.minecraft.sounds.SoundEvent> DRONE = sound("plenum.drone"), BURST = sound("plenum.burst"),
            WHISTLE = sound("plenum.whistle"), JET = sound("plenum.jet");

    private static RegistryObject<net.minecraft.sounds.SoundEvent> sound(String id) {
        return SOUNDS.register(id, () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(RelicForge.id(id)));
    }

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
    // Not occluding (as the hatch): its dial sits a pixel back behind the bezel, and a face inside an opaque block lights
    // black (rf469).
    public static final RegistryObject<MainGaugeBlock> GAUGE = BLOCKS.register("main_gauge", () -> new MainGaugeBlock(steel(MapColor.COLOR_GRAY).noOcclusion()));


    // --- step 2: Valve Halls. The parts that hold the hall's puzzle together can't be broken, like the Backrooms' own. ---

    private static BlockBehaviour.Properties sealed(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noLootTable()
                .isValidSpawn((s, l, p, e) -> false).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
    }

    /** The control room's shell: mainsteel nobody can cut, so the seal is the only way in. */
    public static final RegistryObject<Block> CASING = BLOCKS.register("hall_casing", () -> new Block(sealed(MapColor.COLOR_BLACK)));
    public static final RegistryObject<PressureSealBlock> PRESSURE_SEAL = BLOCKS.register("pressure_seal",
            () -> new PressureSealBlock(sealed(MapColor.COLOR_GRAY).noOcclusion()));
    /** A valve wall's gauge (and the master wheel's): a Main gauge that can't be pried out. */
    public static final RegistryObject<MainGaugeBlock> HALL_GAUGE = BLOCKS.register("hall_gauge", () -> new MainGaugeBlock(sealed(MapColor.COLOR_GRAY).noOcclusion()));
    public static final RegistryObject<PlantCacheBlock> PLANT_CACHE = BLOCKS.register("plant_cache",
            () -> new PlantCacheBlock(sealed(MapColor.COLOR_GRAY).noOcclusion()));
    public static final RegistryObject<DeadConsoleBlock> DEAD_CONSOLE = BLOCKS.register("dead_console",
            () -> new DeadConsoleBlock(sealed(MapColor.COLOR_GRAY).noOcclusion().lightLevel(s -> 3)));

    private static final List<RegistryObject<? extends Block>> ALL = List.of(PLATE, BAND, SEAM, HATCH, GAUGE,
            CASING, PRESSURE_SEAL, HALL_GAUGE, PLANT_CACHE, DEAD_CONSOLE);

    static {
        for (RegistryObject<? extends Block> b : ALL) {
            Supplier<Item> item = () -> new BlockItem(b.get(), new Item.Properties());
            ITEMS.register(b.getId().getPath(), item);
        }
    }

    /** A Blowdown's prize (design 3.2): the heart of a burst valve, a tier-4 material. */
    public static final RegistryObject<Item> PRESSURE_CORE = ITEMS.register("pressure_core", () -> new Item(new Item.Properties().fireResistant()));

    /** Incinerator Ash (step 8, design 4b.3): off the Wither, a tier-4 material. */
    public static final RegistryObject<Item> INCINERATOR_ASH = ITEMS.register("incinerator_ash", () -> new Item(new Item.Properties().fireResistant()));

    public static final RegistryObject<MainsFeature> MAINS = FEATURES.register("mains", MainsFeature::new);

    /** Called from mod construction. */
    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        FEATURES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(PlenumRegistry::tabs);
        com.jams.relicforge.interstice.IntersticeArrivals.MAIN_FINDER = MainsBuild::arrival;
    }

    private static void tabs(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != com.jams.relicforge.registry.ModCreativeTabs.RELICS.getKey()) return;
        for (RegistryObject<? extends Block> b : ALL) event.accept(b.get());
        event.accept(PRESSURE_CORE.get());
        event.accept(INCINERATOR_ASH.get());
    }
}
