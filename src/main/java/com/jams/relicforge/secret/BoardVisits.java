package com.jams.relicforge.secret;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.backrooms.BackroomsLevels;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Pin holes (rf655): which Backrooms levels each player (by the name the board knows them by) has stood in. Kept across
 * seasons: it's what someone has seen, not what they hold. Saved data {@code relicforge_board_visits}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BoardVisits extends SavedData {
    final Map<String, Set<String>> visits = new HashMap<>();

    public static BoardVisits of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(BoardVisits::load, BoardVisits::new, "relicforge_board_visits");
    }

    /** Whether {@code name} has been to Backrooms level {@code level}. */
    public boolean been(String name, String level) {
        Set<String> s = visits.get(name);
        return s != null && s.contains(level);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 100 != 41) return;
        BoardVisits d = null;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            if (p.isSpectator() || !(p.level() instanceof ServerLevel level)) continue;
            BackroomsLevels.Def def = BackroomsLevels.of(level);
            if (def == null) continue;
            if (d == null) d = of(event.getServer());
            if (d.visits.computeIfAbsent(p.getGameProfile().getName(), k -> new HashSet<>()).add(def.id())) d.setDirty();
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (Map.Entry<String, Set<String>> e : visits.entrySet()) {
            ListTag l = new ListTag();
            for (String s : e.getValue()) l.add(StringTag.valueOf(s));
            tag.put(e.getKey(), l);
        }
        return tag;
    }

    static BoardVisits load(CompoundTag tag) {
        BoardVisits d = new BoardVisits();
        for (String k : tag.getAllKeys()) {
            Set<String> s = new HashSet<>();
            for (Tag t : tag.getList(k, Tag.TAG_STRING)) s.add(t.getAsString());
            d.visits.put(k, s);
        }
        return d;
    }
}
