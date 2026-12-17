package com.jams.relicforge.client.guide;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * Which of the guide's waiting pages this reader has earned (rf393): the advancements the server has sent this client.
 * The server always sends progress for a finished advancement, so a done one is never missing. ClientAdvancements keeps
 * its progress map private; it's its only map field, so it's found by type, whatever the mappings call it.
 */
final class GuideUnlocks {
    private static Field progress;
    private static boolean looked;

    private GuideUnlocks() {}

    private static final String STATION = "relicforge:workshop/station/", SEEN = "relicforge:workshop/seen/";

    static boolean earned(String id) {
        // Create integration (C9 A): a page for another mod's parts waits on that mod, then on the rest.
        String mod = com.jams.relicforge.core.guide.GuidePage.modOf(id);
        if (mod != null) {
            if (!net.minecraftforge.fml.ModList.get().isLoaded(mod)) return false;
            String then = com.jams.relicforge.core.guide.GuidePage.afterMod(id);
            return then == null || earned(then);
        }
        // rf490: a named alloy's page waits on the reader having made it, not on an advancement.
        if (id.startsWith(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK))
            return FoundAlloys.has(id.substring(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK.length()));
        // Workshop guidance T6/T8: a station's pages are written in once the reader has met it on a Traveller or watched
        // someone work it (workshop/seen/<station>), as well as by working it.
        if (id.startsWith(STATION) && !id.contains("#") && earned(SEEN + id.substring(STATION.length()))) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return false;
        ClientAdvancements adv = mc.player.connection.getAdvancements();
        // Mid-game E1: "advancement#criterion" waits on one criterion of it (a torn page read), not the whole of it.
        int hash = id.indexOf('#');
        String criterion = hash < 0 ? null : id.substring(hash + 1);
        Advancement a = adv.getAdvancements().get(new ResourceLocation(hash < 0 ? id : id.substring(0, hash)));
        if (a == null) return false;
        Map<?, ?> map = progressOf(adv);
        if (map == null || !(map.get(a) instanceof AdvancementProgress p)) return false;
        if (criterion == null) return p.isDone();
        net.minecraft.advancements.CriterionProgress c = p.getCriterion(criterion);
        return c != null && c.isDone();
    }

    private static Map<?, ?> progressOf(ClientAdvancements adv) {
        if (!looked) {
            looked = true;
            for (Field f : ClientAdvancements.class.getDeclaredFields()) {
                if (Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    progress = f;
                    break;
                }
            }
        }
        try {
            return progress == null ? null : (Map<?, ?>) progress.get(adv);
        } catch (IllegalAccessException e) {
            return null;
        }
    }
}
