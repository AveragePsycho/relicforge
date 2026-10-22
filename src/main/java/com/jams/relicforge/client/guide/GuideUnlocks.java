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

    static boolean earned(String id) {
        // rf490: a named alloy's page waits on the reader having made it, not on an advancement.
        if (id.startsWith(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK))
            return FoundAlloys.has(id.substring(com.jams.relicforge.core.guide.GuidePage.ALLOY_UNLOCK.length()));
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return false;
        ClientAdvancements adv = mc.player.connection.getAdvancements();
        Advancement a = adv.getAdvancements().get(new ResourceLocation(id));
        if (a == null) return false;
        Map<?, ?> map = progressOf(adv);
        return map != null && map.get(a) instanceof AdvancementProgress p && p.isDone();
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
