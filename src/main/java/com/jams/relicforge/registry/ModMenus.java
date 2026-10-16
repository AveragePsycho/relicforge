package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.menu.CoreMenu;
import com.jams.relicforge.menu.RelicForgeMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModMenus {
    private ModMenus() {}

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, RelicForge.MODID);

    public static final RegistryObject<MenuType<RelicForgeMenu>> RELIC_FORGE = MENUS.register("relic_forge",
            () -> IForgeMenuType.create(RelicForgeMenu::new));

    public static final RegistryObject<MenuType<CoreMenu>> CORE = MENUS.register("spatial_core",
            () -> IForgeMenuType.create(CoreMenu::new));

    public static final RegistryObject<MenuType<com.jams.relicforge.menu.PocketMenu>> POCKET = MENUS.register("pocket",
            () -> IForgeMenuType.create(com.jams.relicforge.menu.PocketMenu::new));

    public static final RegistryObject<MenuType<com.jams.relicforge.menu.AthanorMenu>> ATHANOR = MENUS.register("athanor",
            () -> IForgeMenuType.create(com.jams.relicforge.menu.AthanorMenu::new));
}
