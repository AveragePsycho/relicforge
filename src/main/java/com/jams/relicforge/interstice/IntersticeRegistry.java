package com.jams.relicforge.interstice;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The Interstice's registrations (Nether/End expansion step 4), in their own registers so the expansion's threads
 * don't collide in ModBlocks and ModItems: the Strand's blocks, the Stitch, strand fibre, the worldgen feature, sounds.
 */
public final class IntersticeRegistry {
    private IntersticeRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, RelicForge.MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);
    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, RelicForge.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RelicForge.MODID);

    private static BlockBehaviour.Properties strand() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(6f, 12f).requiresCorrectToolForDrops()
                .sound(SoundType.WOOL).pushReaction(PushReaction.BLOCK).isValidSpawn((s, l, p, t) -> false);
    }

    /** A Strand's bundle. */
    public static final RegistryObject<StrandBlock.Bundle> STRAND_BUNDLE = BLOCKS.register("strand_bundle", () -> new StrandBlock.Bundle(strand()));
    /** The binding wrapped round it every few blocks. */
    public static final RegistryObject<StrandBlock> STRAND_BINDING = BLOCKS.register("strand_binding",
            () -> new StrandBlock(strand().sound(SoundType.CHAIN)));
    /** A Seam's Stitch. */
    public static final RegistryObject<StitchBlock> STITCH = BLOCKS.register("stitch", () -> new StitchBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_BLACK).strength(-1f, 3_600_000f).noLootTable().noOcclusion().sound(SoundType.WOOL)
            .pushReaction(PushReaction.BLOCK).isValidSpawn((s, l, p, t) -> false)
            .lightLevel(s -> s.getValue(StitchBlock.OPEN) ? 13 : 6)));

    /** An End city's Splice Locker (step 5): each player's own share, once. */
    public static final RegistryObject<SpliceLockerBlock> SPLICE_LOCKER = BLOCKS.register("splice_locker", () -> new SpliceLockerBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(-1f, 3_600_000f).noLootTable().noOcclusion()
                    .sound(SoundType.METAL).pushReaction(PushReaction.BLOCK)));

    /** Strand fibre: cut from a Strand's bundle; a Stitch's toll (a tier-4 material, used more from step 7). */
    public static final RegistryObject<Item> STRAND_FIBRE = ITEMS.register("strand_fibre", () -> new Item(new Item.Properties()));
    /** Knot Scale (step 8, design 4b.2): off the Dragon, one for each player who struck it; a tier-5 material. */
    public static final RegistryObject<Item> KNOT_SCALE = ITEMS.register("knot_scale", () -> new Item(new Item.Properties().fireResistant()));
    /** Lattice Filings (step 6): cut from the Blight's plating on the Strands; eight file a Breach Key up a tier. */
    public static final RegistryObject<Item> LATTICE_FILINGS = ITEMS.register("lattice_filings", () -> new Item(new Item.Properties()));
    public static final RegistryObject<BlockItem> STRAND_BUNDLE_ITEM = ITEMS.register("strand_bundle", () -> new BlockItem(STRAND_BUNDLE.get(), new Item.Properties()));
    public static final RegistryObject<BlockItem> STRAND_BINDING_ITEM = ITEMS.register("strand_binding", () -> new BlockItem(STRAND_BINDING.get(), new Item.Properties()));

    public static final RegistryObject<BlockItem> SPLICE_LOCKER_ITEM = ITEMS.register("splice_locker", () -> new BlockItem(SPLICE_LOCKER.get(), new Item.Properties()));

    public static final RegistryObject<IntersticeFeature> FEATURE = FEATURES.register("interstice", IntersticeFeature::new);

    public static final RegistryObject<SoundEvent> THRUM = sound("interstice.thrum");
    public static final RegistryObject<SoundEvent> STITCH_POP = sound("interstice.stitch_pop");
    public static final RegistryObject<SoundEvent> STITCH_OPEN = sound("interstice.stitch_open");
    public static final RegistryObject<SoundEvent> STITCH_CLOSE = sound("interstice.stitch_close");
    public static final RegistryObject<SoundEvent> PULSE = sound("interstice.pulse");

    private static RegistryObject<SoundEvent> sound(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(RelicForge.id(id)));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        FEATURES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(IntersticeRegistry::tabs);
    }

    private static void tabs(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == com.jams.relicforge.registry.ModCreativeTabs.ARTIFACTS.getKey()) {
            event.accept(STRAND_FIBRE.get());
            event.accept(KNOT_SCALE.get());
            event.accept(LATTICE_FILINGS.get());
        }
        if (event.getTabKey() == com.jams.relicforge.registry.ModCreativeTabs.DEMO.getKey() && event.hasPermissions()) {
            event.accept(STRAND_BUNDLE_ITEM.get());
            event.accept(STRAND_BINDING_ITEM.get());
            event.accept(SPLICE_LOCKER_ITEM.get());
        }
    }
}
