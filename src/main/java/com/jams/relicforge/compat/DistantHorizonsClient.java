package com.jams.relicforge.compat;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.blight.AnnexFx;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Distant Horizons inside the Annex (rf349). DH turns vanilla fog off so its far terrain can carry on past your view
 * distance, and that took the Annex's own close fog with it: the Collapse's smother and the Lightless key risk lean on
 * the fog to hide everything past a few blocks, so with DH on the far terrain showed plainly behind them. While that
 * fog is drawn in ({@link AnnexFx#fogClose()}), DH's terrain isn't drawn and vanilla fog is left on, as DH itself does
 * for a dimension on its ignore list. Out of that fog, DH draws as usual.
 *
 * <p>Bound when you join a world rather than at mod setup, so it fires after DH's own ignore-list handler, which puts
 * vanilla fog back to DH's setting every frame. Reached only when DH is installed.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class DistantHorizonsClient {
    private DistantHorizonsClient() {}

    private static boolean bound, tried;
    /** DH's "enable vanilla fog" setting, as its API hands it out. */
    private static Object vanillaFog;
    private static java.lang.reflect.Method setFog, clearFog;
    private static boolean fogOn;

    @SubscribeEvent
    public static void onJoin(ClientPlayerNetworkEvent.LoggingIn event) {
        if (tried || !ModList.get().isLoaded("distanthorizons")) return;
        tried = true;
        try {
            Class<?> api = Class.forName("com.seibel.distanthorizons.api.DhApi");
            Object events = api.getField("events").get(null);
            java.lang.reflect.Method bind = null;
            for (java.lang.reflect.Method m : events.getClass().getMethods()) {
                if (m.getName().equals("bind") && m.getParameterCount() == 2) bind = m;
            }
            if (bind == null) throw new NoSuchMethodException("DhApi.events.bind");
            Sight sight = new Sight();
            bind.invoke(events, DhApiBeforeRenderEvent.class, sight);
            bind.invoke(events, DhApiBeforeDeferredRenderEvent.class, sight);
            bound = true;
            RelicForge.LOGGER.info("Relicforge: Distant Horizons steps aside in the Annex's close fog");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            RelicForge.LOGGER.warn("Relicforge: couldn't hook Distant Horizons' rendering; its far terrain may show through the Annex's fog", e);
        }
    }

    /** Turns DH's "enable vanilla fog" override on, or hands it back to the player's setting. */
    private static void vanillaFog(boolean on) {
        if (!on && !fogOn) return; // on is set every frame: DH's own handler puts it back each frame first
        try {
            if (vanillaFog == null) {
                Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
                Object configs = delayed.getField("configs").get(null);
                if (configs == null) return;
                Object graphics = call(configs, "graphics");
                Object fog = call(graphics, "fog");
                vanillaFog = call(fog, "enableVanillaFog");
                setFog = vanillaFog.getClass().getMethod("setValue", Object.class, String.class);
                setFog.setAccessible(true);
                clearFog = vanillaFog.getClass().getMethod("clearValue");
                clearFog.setAccessible(true);
            }
            if (on) setFog.invoke(vanillaFog, Boolean.TRUE, "Relicforge");
            else clearFog.invoke(vanillaFog);
            fogOn = on;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fogOn = on;
        }
    }

    private static Object call(Object on, String name) throws ReflectiveOperationException {
        java.lang.reflect.Method m = on.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(on);
    }

    static final class Sight extends DhApiBeforeDeferredRenderEvent {
        @Override
        public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
            if (!bound) return;
            // The Abyss (Abyss step 1): always close fog, and DH would draw the whole loop out past it.
            boolean close = AnnexFx.fogClose() || com.jams.relicforge.client.backrooms.AbyssClient.here();
            if (close) event.cancelEvent();
            vanillaFog(close);
        }
    }
}
