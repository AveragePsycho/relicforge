package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.rune.works.GrandRules;
import com.jams.relicforge.core.rune.works.ModuleKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Which kinds of ordinary Runeworks module each player has formed (rf401). Once a player has formed half of them,
 * the Smith's Guide writes in its Grand Works pages (Jams: grand works stay out of the book until then), through the
 * code-granted advancement {@code grand_works}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WorksBuilt extends SavedData {
    private static final String NAME = RelicForge.MODID + "_works_built";
    static final String ADVANCEMENT = "grand_works";

    private final Map<UUID, Set<String>> built = new HashMap<>();

    public static WorksBuilt get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WorksBuilt::load, WorksBuilt::new, NAME);
    }

    /** A module of {@code kind} carved by {@code owner} has just formed. */
    static void formed(MinecraftServer server, UUID owner, ModuleKind kind) {
        if (server == null || kind.grand() || Inscription.WILD.equals(owner)) return;
        WorksBuilt data = get(server);
        if (data.built.computeIfAbsent(owner, k -> new TreeSet<>()).add(kind.id)) data.setDirty();
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) check(player, data);
    }

    /** How many kinds of module that count toward the Grand Works pages {@code owner} has formed (P14b: not the Concord). */
    public int kinds(UUID owner) {
        int n = 0;
        for (String id : built.getOrDefault(owner, Set.of())) {
            ModuleKind k = ModuleKind.byId(id);
            if (k != null && ModuleKind.unlocking().contains(k)) n++;
        }
        return n;
    }

    private static void check(ServerPlayer player, WorksBuilt data) {
        if (GrandRules.guideOpens(data.kinds(player.getUUID()), ModuleKind.unlocking().size())) {
            com.jams.relicforge.advancement.CodeAdvancements.award(player, ADVANCEMENT);
        }
    }

    /** A player who formed enough while away (or before the page existed) gets it as they come back. */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) check(p, get(p.server));
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        built.forEach((id, kinds) -> {
            ListTag list = new ListTag();
            for (String k : kinds) list.add(StringTag.valueOf(k));
            all.put(id.toString(), list);
        });
        tag.put("Built", all);
        return tag;
    }

    public static WorksBuilt load(CompoundTag tag) {
        WorksBuilt d = new WorksBuilt();
        CompoundTag all = tag.getCompound("Built");
        for (String key : all.getAllKeys()) {
            try {
                Set<String> kinds = new TreeSet<>();
                for (Tag t : all.getList(key, Tag.TAG_STRING)) kinds.add(t.getAsString());
                d.built.put(UUID.fromString(key), kinds);
            } catch (IllegalArgumentException ignored) {
                // Not a player's id: skip it.
            }
        }
        return d;
    }
}
