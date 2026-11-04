package com.jams.relicforge.secret.lab;

import com.jams.relicforge.RelicForge;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Supplier;

/**
 * The Research Floor's alien lab (Jams 2026-11-02, step 1): the House's dark alloy (wall panel, floor plate, lit trim, a
 * pool lamp) and its twelve pieces of lab equipment, all decoration and none of it breakable, like the rest of the
 * floor. Models and textures from tools/gen_lab_blocks.py. Own registers, so threads don't collide.
 */
public final class LabRegistry {
    private LabRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);

    private static BlockBehaviour.Properties sealed(MapColor colour, int light) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noLootTable()
                .isValidSpawn((s, l, p, e) -> false).pushReaction(PushReaction.BLOCK).lightLevel(s -> light);
    }

    private static BlockBehaviour.Properties kit(int light) {
        return sealed(MapColor.COLOR_BLACK, light).noOcclusion();
    }

    // --- the palette ---
    public static final RegistryObject<Block> ALLOY = BLOCKS.register("house_alloy", () -> new Block(sealed(MapColor.COLOR_BLACK, 0)));
    public static final RegistryObject<Block> ALLOY_FLOOR = BLOCKS.register("house_alloy_floor", () -> new Block(sealed(MapColor.COLOR_BLACK, 0)));
    public static final RegistryObject<Block> ALLOY_TRIM = BLOCKS.register("house_alloy_trim", () -> new Block(sealed(MapColor.COLOR_CYAN, 3)));
    public static final RegistryObject<Block> LAMP = BLOCKS.register("house_lamp", () -> new Block(sealed(MapColor.COLOR_CYAN, 13).sound(SoundType.GLASS)));

    // --- the equipment (shapes facing north, in pixels) ---
    public static final RegistryObject<VatBlock> VAT = BLOCKS.register("specimen_vat",
            () -> new VatBlock(kit(6).sound(SoundType.GLASS)));
    public static final RegistryObject<LabBlock> LATHE = BLOCKS.register("rune_lathe",
            () -> new LabBlock(kit(4), 1, 0, 3, 15, 12, 13));
    public static final RegistryObject<LabBlock> LOOM = BLOCKS.register("glyph_loom",
            () -> new LabBlock(kit(7), 0, 0, 5, 16, 16, 11));
    public static final RegistryObject<LabBlock> CRADLE = BLOCKS.register("assembly_cradle",
            () -> new LabBlock(kit(3), 2, 0, 2, 14, 14, 14));
    public static final RegistryObject<LabBlock> JUNCTION = BLOCKS.register("conduit_junction",
            () -> new LabBlock(kit(7), 3, 3, 3, 13, 13, 13));
    public static final RegistryObject<LabBlock> LENS = BLOCKS.register("lens_array",
            () -> new LabBlock(kit(9), 2, 0, 2, 14, 16, 14));
    public static final RegistryObject<LabBlock> RACK = BLOCKS.register("sample_rack",
            () -> new LabBlock(kit(0), 1, 0, 8, 15, 16, 16));
    public static final RegistryObject<LabBlock> CONSOLE = BLOCKS.register("lab_console",
            () -> new LabBlock(kit(6), 1, 0, 2, 15, 10, 16, 2, 10, 12, 14, 16, 15));
    public static final RegistryObject<LabBlock> TANK = BLOCKS.register("pressure_tank",
            () -> new LabBlock(kit(0), 2, 0, 1, 14, 16, 14));
    public static final RegistryObject<LabBlock> GRINDER = BLOCKS.register("grinder",
            () -> new LabBlock(kit(5), 0, 0, 1, 16, 13, 15));
    public static final RegistryObject<LabBlock> CHUTE = BLOCKS.register("hopper_chute",
            () -> new LabBlock(kit(5), 2, 2, 2, 14, 16, 14));
    public static final RegistryObject<LabBlock> BELT = BLOCKS.register("conveyor_belt",
            () -> new LabBlock(kit(0), 0, 0, 0, 16, 7, 16));

    /** Step 4: a production line's power valve (secret.ProductionLines). */
    public static final RegistryObject<LineValveBlock> LINE_VALVE = BLOCKS.register("line_valve",
            () -> new LineValveBlock(kit(5)));
    /** "A working lab" step 1: a wing's mains valve in the plant storey (secret.FloorMains). */
    public static final RegistryObject<MainValveBlock> MAIN_VALVE = BLOCKS.register("main_valve",
            () -> new MainValveBlock(kit(5)));

    /** "A working lab" step 2: the House's boiler fuel, left in the boilers' hoppers each shift (1200 Mana in a Kiln). */
    public static final RegistryObject<Item> ICHOR_CAKE = ITEMS.register("ichor_cake", () -> new Item(new Item.Properties().stacksTo(16)));
    /** "A working lab" step 4: a slip off the Linguistics loom press, one House word printed on it (secret.FloorWorks). */
    /** Step 5: what an amethyst shard comes out of an overloaded lens array as; burns one lamp of a seal (secret.Seals.burn). */
    public static final RegistryObject<Item> SEARED_LENS = ITEMS.register("seared_lens", () -> new SearedLensItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> HOUSE_SLIP = ITEMS.register("house_slip", () -> new HouseSlipItem(new Item.Properties().stacksTo(16)));

    public static final List<RegistryObject<? extends Block>> ALL = List.of(ALLOY, ALLOY_FLOOR, ALLOY_TRIM, LAMP,
            VAT, LATHE, LOOM, CRADLE, JUNCTION, LENS, RACK, CONSOLE, TANK, GRINDER, CHUTE, BELT, LINE_VALVE, MAIN_VALVE);

    static {
        for (RegistryObject<? extends Block> b : ALL) {
            Supplier<Item> item = () -> new BlockItem(b.get(), new Item.Properties());
            ITEMS.register(b.getId().getPath(), item);
        }
    }

    /** Called from mod construction. */
    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(LabRegistry::tabs);
    }

    private static void tabs(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != com.jams.relicforge.registry.ModCreativeTabs.RELICS.getKey()) return;
        for (RegistryObject<? extends Block> b : ALL) event.accept(b.get());
    }
}
