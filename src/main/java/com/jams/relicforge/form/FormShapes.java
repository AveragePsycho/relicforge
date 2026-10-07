package com.jams.relicforge.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.form.VeilForm;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The body box of a player in a form (rf86): a gaseous form is a low cloud that fits through a
 * one-block gap. Both sides need the same box (the client moves its own player), so the server
 * keeps its forms by player and the client by entity id. Refreshed with {@link Entity#refreshDimensions()}
 * whenever a form starts or ends.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FormShapes {
    private FormShapes() {}

    private static final Map<Integer, VeilForm> CLIENT = new ConcurrentHashMap<>();

    /** The client's view: entity {@code id} is in {@code form}, or in none when null. */
    public static void setClient(int id, @Nullable VeilForm form) {
        if (form == null) CLIENT.remove(id);
        else CLIENT.put(id, form);
    }

    public static void clearClient() {
        CLIENT.clear();
    }

    @Nullable
    public static VeilForm formOf(Entity e) {
        if (!(e instanceof Player p) || p.level() == null) return null;
        return p.level().isClientSide() ? CLIENT.get(p.getId()) : FormService.formOf(p);
    }

    @SubscribeEvent
    public static void size(EntityEvent.Size event) {
        VeilForm form = formOf(event.getEntity());
        if (form == null || form.height >= 1.79) return;
        event.setNewSize(EntityDimensions.scalable((float) form.width, (float) form.height), false);
        event.setNewEyeHeight((float) form.eyeHeight);
    }
}
