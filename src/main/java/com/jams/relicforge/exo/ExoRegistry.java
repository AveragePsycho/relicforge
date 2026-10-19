package com.jams.relicforge.exo;

import com.jams.relicforge.RelicForge;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;
import java.util.List;

/** The Exosuit's items, in their own register so the cornerstone threads don't collide in ModItems. */
public final class ExoRegistry {
    private ExoRegistry() {}

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, RelicForge.MODID);

    public static final RegistryObject<ExoModuleItem> MODULE = ITEMS.register("exo_module",
            () -> new ExoModuleItem(new Item.Properties().stacksTo(1)));
    /** Goes into the Hearth with three of a metal: the forging makes a module, the anvil's pattern picks which. */
    public static final RegistryObject<Item> SCHEMATIC = ITEMS.register("exo_schematic", () -> new Item(new Item.Properties().stacksTo(16)) {
        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable("item.relicforge.exo_schematic.tip").withStyle(ChatFormatting.GRAY));
        }
    });

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(ExoRegistry::tabs);
    }

    /** The schematic in the Relics tab; for operators, one Fabled module of each kind too, to try a suit out. */
    private static void tabs(net.minecraftforge.event.BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != com.jams.relicforge.registry.ModCreativeTabs.RELICS.getKey()) return;
        event.accept(SCHEMATIC.get());
        if (!event.hasPermissions()) return;
        for (com.jams.relicforge.core.exo.ExoModule m : com.jams.relicforge.core.exo.ExoModule.values()) {
            event.accept(ExoModuleItem.create(new com.jams.relicforge.core.exo.ModuleStack(m, com.jams.relicforge.core.relic.Rarity.FABLED,
                    com.jams.relicforge.core.artifact.Quality.FINE)));
        }
    }
}
