package com.jams.relicforge.client.bloom;

import com.jams.relicforge.RelicForge;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Path;

/**
 * The "simple" detail setting for Bloom growth (outbreak thread G, G7 A): a built-in resource pack, off by default, that
 * swaps every growth model for one of two to six plain boxes (tools/gen_bloom_blocks.py writes it). Turned on in the
 * Resource Packs screen like any other pack.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BloomSimplePack {
    private BloomSimplePack() {}

    @SubscribeEvent
    public static void onAddPacks(AddPackFindersEvent e) {
        if (e.getPackType() != PackType.CLIENT_RESOURCES) return;
        var file = ModList.get().getModFileById(RelicForge.MODID);
        if (file == null) return;
        Path root = file.getFile().findResource("resourcepacks/bloom_simple");
        Pack pack = Pack.readMetaAndCreate("builtin/relicforge_bloom_simple", Component.translatable("pack.relicforge.bloom_simple"),
                false, id -> new PathPackResources(id, root, true), PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
        if (pack != null) e.addRepositorySource(add -> add.accept(pack));
    }
}
