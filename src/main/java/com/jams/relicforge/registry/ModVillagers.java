package com.jams.relicforge.registry;

import com.google.common.collect.ImmutableSet;
import com.jams.relicforge.RelicForge;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** The village's Warden (rf228): a villager whose job site is a Ledger board, and who posts its contracts; sneak-use to trade (rf321, village.WardenTrades). */
public final class ModVillagers {
    private ModVillagers() {}

    public static final DeferredRegister<PoiType> POI_TYPES = DeferredRegister.create(ForgeRegistries.POI_TYPES, RelicForge.MODID);
    public static final DeferredRegister<VillagerProfession> PROFESSIONS = DeferredRegister.create(ForgeRegistries.VILLAGER_PROFESSIONS, RelicForge.MODID);

    public static final RegistryObject<PoiType> LEDGER_BOARD = POI_TYPES.register("ledger_board",
            () -> new PoiType(ImmutableSet.copyOf(ModBlocks.LEDGER_BOARD.get().getStateDefinition().getPossibleStates().stream()
                    .filter(st -> st.getValue(com.jams.relicforge.blight.block.LedgerBoardBlock.HALF)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER).toList()), 1, 1));

    public static final RegistryObject<VillagerProfession> LEDGER_WARDEN = PROFESSIONS.register("ledger_warden",
            () -> new VillagerProfession("ledger_warden", h -> h.is(LEDGER_BOARD.getKey()), h -> h.is(LEDGER_BOARD.getKey()),
                    ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER));
}
