package com.jams.relicforge.season;

import com.jams.relicforge.core.season.Profile;
import com.jams.relicforge.core.season.Ranks;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.pocket.Pocket;
import com.jams.relicforge.pvp.PvpKills;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatService;
import com.mojang.authlib.GameProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.util.UUID;

/**
 * How far a player got, for season filters (core.season.Profile): read live from an online player, from what the
 * server last knew of an offline one (SeasonData.Known), or for one it has never seen since seasons came in, read
 * (never written) from their saved player file.
 */
final class SeasonProfiles {
    private SeasonProfiles() {}

    static Profile of(ServerPlayer p) {
        SpatialCore core = SpatialCore.get(p).orElse(null);
        int pages = core == null ? 0 : core.stats().leaf().leaves();
        int peak = core == null ? 1 : core.stats().peak();
        double hours = p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 72000.0;
        return new Profile(StatService.level(p), PvpKills.standing(p).total(), pages, peak, bestTier(p), hours, 0);
    }

    static SeasonData.Known known(ServerPlayer p) {
        Profile pr = of(p);
        return new SeasonData.Known(p.getGameProfile().getName(), System.currentTimeMillis(), pr.hoursPlayed(), pr.level(), pr.power(),
                pr.pages(), pr.peak(), pr.bestTier());
    }

    static Profile of(SeasonData.Known k) {
        return new Profile(k.level(), k.power(), k.pages(), k.peak(), k.bestTier(), k.hours(), days(k.seenAt()));
    }

    private static double days(long at) {
        return Math.max(0, System.currentTimeMillis() - at) / 86_400_000.0;
    }

    /** An offline player: what the server knew, else their player file, else a level 1 nobody. */
    static Profile of(MinecraftServer server, GameProfile who) {
        SeasonData.Known k = SeasonData.of(server).known.get(who.getId());
        if (k != null) return of(k);
        File f = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(who.getId() + ".dat").toFile();
        if (!f.isFile()) return new Profile(1, 1, 0, 1, Ranks.NONE, 0, 0);
        try {
            CompoundTag all = NbtIo.readCompressed(f);
            CompoundTag st = all.getCompound("ForgeCaps").getCompound("relicforge:spatial_core").getCompound("Stats");
            int level = Assimilation.levelFor(st.getLong("Xp"));
            int pages = st.getCompound("Leaf").getList("Pages", Tag.TAG_COMPOUND).size();
            return new Profile(level, level, pages, Math.max(level, st.getInt("Peak")), Ranks.NONE, 0, days(f.lastModified()));
        } catch (Exception e) {
            return new Profile(1, 1, 0, 1, Ranks.NONE, 0, days(f.lastModified()));
        }
    }

    /** Every player the server has a file for. */
    static java.util.List<UUID> everyone(MinecraftServer server) {
        java.util.List<UUID> out = new java.util.ArrayList<>();
        File[] files = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).toFile().listFiles();
        if (files != null) for (File f : files) {
            String n = f.getName();
            if (!n.endsWith(".dat")) continue;
            try {
                out.add(UUID.fromString(n.substring(0, n.length() - 4)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return out;
    }

    /** The best rank a player holds anywhere in reach (Ranks.NONE for none). */
    private static int bestTier(ServerPlayer p) {
        int[] best = {Ranks.NONE};
        java.util.function.Consumer<ItemStack> see = s -> {
            SeasonItems.Kind k = SeasonItems.classify(s);
            if (k != null && k.cls() != com.jams.relicforge.core.season.ItemClass.MATERIAL) best[0] = Math.max(best[0], k.tier());
        };
        SpatialCore.get(p).ifPresent(core -> {
            for (int i = 0; i < SpatialCore.SLOTS; i++) see.accept(core.getSlot(i));
            for (int i = 0; i < SpatialCore.TRINKETS; i++) see.accept(core.getTrinket(i));
        });
        for (Container c : new Container[] {p.getInventory(), p.getEnderChestInventory()})
            for (int i = 0; i < c.getContainerSize(); i++) see.accept(c.getItem(i));
        Pocket.get(p).ifPresent(pk -> pk.piles().piles().forEach(pile -> see.accept(pile.key.view())));
        return best[0];
    }
}
