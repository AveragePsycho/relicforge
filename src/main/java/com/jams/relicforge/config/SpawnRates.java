package com.jams.relicforge.config;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.entity.Facsimile;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Thins natural Facsimile spawns by {@link ServerConfig#facsimileSpawnRate}. Only natural and
 * chunk-generation spawns: Facsimiles placed by Backrooms levels, bosses, commands and eggs are the
 * world's own and always arrive. The bearer multiplier is read where bearers roll ({@code BearerEvents}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SpawnRates {
    private SpawnRates() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        if (!(event.getEntity() instanceof Facsimile)) return;
        MobSpawnType type = event.getSpawnType();
        if (type != MobSpawnType.NATURAL && type != MobSpawnType.CHUNK_GENERATION) return;
        double rate = ServerConfig.facsimileSpawnRate();
        if (rate >= 1) return;
        if (rate <= 0 || event.getEntity().getRandom().nextDouble() >= rate) event.setSpawnCancelled(true);
    }
}
