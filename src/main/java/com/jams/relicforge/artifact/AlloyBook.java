package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.network.AlloyBookPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The named alloys a player has made (rf490, Jams 8A): each one writes its page into their Smith's Guide. Kept under
 * {@link Player#PERSISTED_NBT_TAG}, so death and the End don't lose it, and sent to the client on login and on each new
 * one. Nothing is said when one is found: the piece's name is the news.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AlloyBook {
    private static final String KEY = "RelicforgeAlloys";

    private AlloyBook() {}

    /** The player made a piece of this named alloy ("" for none). */
    public static void made(ServerPlayer player, String alloy) {
        if (alloy == null || alloy.isEmpty()) return;
        ListTag list = list(player);
        for (int i = 0; i < list.size(); i++) if (list.getString(i).equals(alloy)) return;
        list.add(StringTag.valueOf(alloy));
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "workshop/alloy");
        sync(player);
    }

    /** Every alloy they've made. */
    public static List<String> found(ServerPlayer player) {
        ListTag list = list(player);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) out.add(list.getString(i));
        return out;
    }

    public static void sync(ServerPlayer player) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new AlloyBookPacket(found(player)));
    }

    private static ListTag list(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        CompoundTag kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!kept.contains(KEY, Tag.TAG_LIST)) kept.put(KEY, new ListTag());
        return kept.getList(KEY, Tag.TAG_STRING);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
}
