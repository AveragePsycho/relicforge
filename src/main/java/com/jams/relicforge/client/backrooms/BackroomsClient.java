package com.jams.relicforge.client.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The Backrooms' look: no sky, no stars, and a close yellow-grey haze. */
public final class BackroomsClient {
    private BackroomsClient() {}

    /** Hazy, flat, sunless: the fog colour comes from the biome, unchanged. */
    static final class Effects extends DimensionSpecialEffects {
        Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color;
        }

        @Override
        public boolean isFoggyAt(int x, int y) {
            return false;
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void effects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(RelicForge.id("backrooms"), new Effects());
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        /** Pulls the fog in so the halls fade out a few rooms away, whatever the render distance. */
        @SubscribeEvent
        public static void fog(ViewportEvent.RenderFog event) {
            Minecraft mc = Minecraft.getInstance();
            BackroomsLevels.Def level = mc.level == null ? null : BackroomsLevels.of(mc.level);
            if (level == null) return;
            event.setNearPlaneDistance(2.0f);
            // rf473: closer in as a player's Overtime runs on (OvertimeClient).
            event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), level.fogAt(event.getCamera().getPosition().y) * OvertimeClient.fog()));
            event.setCanceled(true);
        }
    }
}
